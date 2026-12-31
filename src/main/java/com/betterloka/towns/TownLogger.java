package com.betterloka.towns;

import com.betterloka.BetterLoka;
import com.betterloka.api.ApiException;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.LokaAlliance;
import com.betterloka.api.model.LokaTown;
import com.betterloka.api.model.Territory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Watches for towns falling, and says which ground they stood on.
 *
 * <p>Always on, and cheap: twice a minute it asks Loka how many towns it has deleted, which is one
 * kilobyte. Only when that number moves is everything read again — who holds every territory, the
 * living towns and the deleted ones — and the town that is on the old list and not on the new one is
 * the one that fell. Loka publishes no deletion date, so a fall is dated to when it was seen, which is
 * to within half a minute while the game runs.
 *
 * <p>The claims a dead town leaves are a second, undated source: Loka does not clear them straight
 * away, so its id sits on them until it does. On a fresh install they are the whole of the history.
 */
public final class TownLogger {
    /** How often Loka is asked whether a town has fallen, in seconds. */
    public static final int CHECK_SECONDS = 30;

    /**
     * How long before everything is read again though the number has not moved: a sweep is most of a
     * megabyte. The alliances and who holds what ride along with it.
     */
    private static final long SWEEP_MILLIS = 60 * 60 * 1000L;

    /** How long the list of deleted towns, forty-odd requests, is good for while its number stands still. */
    private static final long DELETED_LIST_MILLIS = 12 * 60 * 60 * 1000L;

    /**
     * How long after the game starts before a sweep nothing asked for. Launching the game already
     * saturates a connection, and a sweep on top of that makes the first screen anybody opens look
     * broken.
     */
    private static final long GRACE_MILLIS = 5 * 60 * 1000L;

    /** How long a sweep that failed is left alone, so an outage is not met with one every half minute. */
    private static final long RETRY_MILLIS = 5 * 60 * 1000L;

    /** Where a poll has got to, for the screen to show. */
    public enum State {
        IDLE, POLLING, FAILED
    }

    private final LokaApi loka;
    private final TownLogStore store;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "betterloka-town-logger");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean polling = new AtomicBoolean();

    /** Territory key to its last seen state, so a poll can tell what changed. */
    private volatile Map<String, Territory> snapshot = Map.of();
    /** Deleted town id to name — the only way a fallen town can be named. */
    private volatile Map<String, LokaTown> deletedTowns = Map.of();
    /** Who is allied with whom right now; the history behind it lives in the store. */
    private volatile List<LokaAlliance> alliances = List.of();
    private volatile long deletedTownsLoadedAt;
    /** The number of deleted towns Loka gave when they were last read: a change in it is the signal to re-read. */
    private volatile int deletedTownCount;
    /** The number it gave last. Kept apart from how many were read, which paging can leave one off. */
    private volatile int deletedTownCountNow = -1;
    /** The towns on the map at the last poll. A town missing from the next one has fallen. */
    private volatile Map<String, LokaTown> livingTowns = Map.of();

    private volatile State state = State.IDLE;
    private volatile long lastPollAt;
    /** When Loka was last asked anything about it, a count included. */
    private volatile long lastCheckAt;
    private volatile long startedAt;
    /** Fallen towns asked for one at a time, by id, ahead of the whole list. */
    private volatile Map<String, LokaTown> lookedUp = Map.of();
    /** Whether a player is waiting for the sweep under way. */
    private volatile boolean watched;
    private volatile String lastError;

    public TownLogger(LokaApi loka, TownLogStore store) {
        this.loka = loka;
        this.store = store;
    }

    /** Loads the saved log and starts the poll timer. Safe to call once, at client start. */
    public void start() {
        store.load();
        snapshot = store.territories();
        deletedTowns = store.deletedTowns();
        deletedTownsLoadedAt = store.deletedTownsLoadedAt();
        deletedTownCount = deletedTowns.size();
        livingTowns = store.livingTowns();
        startedAt = System.currentTimeMillis();
        scheduler.scheduleWithFixedDelay(this::tick, CHECK_SECONDS, CHECK_SECONDS, TimeUnit.SECONDS);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        long rested = lastPollAt == 0 ? now - startedAt - GRACE_MILLIS : now - lastPollAt - SWEEP_MILLIS;
        if (rested >= 0 || townFell()) {
            poll();
        }
    }

    /**
     * Whether the number of deleted towns has moved since they were last read.
     *
     * <p>A town falling changes nothing in the territories, whose claims keep the same id, so this
     * number is the signal that one has. A log with nothing in it yet has nothing to compare against
     * and waits for the first sweep.
     */
    private boolean townFell() {
        if (deletedTowns.isEmpty()) {
            return false;
        }
        try {
            int count = loka.countDeletedTowns();
            lastCheckAt = System.currentTimeMillis();
            boolean resting = state == State.FAILED && lastCheckAt - lastPollAt < RETRY_MILLIS;
            return count >= 0 && count != deletedTownCount && !resting;
        } catch (ApiException e) {
            BetterLoka.LOGGER.debug("Could not count the deleted towns", e);
            return false;
        }
    }

    /** How long after a look the button that asks for another rests, so it cannot be held down on Loka. */
    private static final long CHECK_REST_MILLIS = 10_000;

    /** Whether a look can be asked for: none is under way, and the last one is a few seconds old. */
    public boolean canCheck() {
        return !polling.get() && System.currentTimeMillis() - lastPollAt >= CHECK_REST_MILLIS;
    }

    /** Looks at everything because the player asked, ahead of whatever else the mod reads in the background. */
    public void checkNow() {
        if (canCheck()) {
            watched = true;
            poll();
        }
    }

    /** Runs a sweep now, off the render thread. Does nothing if one is already running. */
    private void poll() {
        if (!polling.compareAndSet(false, true)) {
            return;
        }
        scheduler.execute(() -> {
            try {
                state = State.POLLING;
                sweep();
                lastError = null;
                state = State.IDLE;
            } catch (ApiException e) {
                lastError = e.getMessage();
                state = State.FAILED;
                BetterLoka.LOGGER.warn("[betterloka] territory sweep failed", e);
            } catch (RuntimeException e) {
                lastError = e.toString();
                state = State.FAILED;
                BetterLoka.LOGGER.warn("[betterloka] territory sweep failed", e);
            } finally {
                lastPollAt = System.currentTimeMillis();
                lastCheckAt = lastPollAt;
                watched = false;
                polling.set(false);
            }
        });
    }

    /** Something asked of Loka, ahead of the queue or in it. */
    private interface Question<T> {
        T ask(boolean background) throws ApiException;
    }

    /**
     * Asks ahead of the queue while a player is waiting. Once Loka refuses that, which is its way of
     * saying it was asked too much, the rest of the sweep waits its turn with everything else.
     */
    private <T> T ask(Question<T> question) throws ApiException {
        if (watched) {
            try {
                return question.ask(false);
            } catch (ApiException e) {
                watched = false;
            }
        }
        return question.ask(true);
    }

    private void sweep() throws ApiException {
        // The fall first, with the land the town held at the last look: once it is gone that is the only
        // record of all of it. Written down before anything else can fail, because the roster has moved
        // on and it would not be seen again.
        List<TownLogEvent> fell = vanishedFromTheMap();
        store.record(snapshot, fell, deletedTowns, deletedTownsLoadedAt);

        Map<String, Territory> now = new LinkedHashMap<>();
        for (String world : LokaApi.CONQUEST_WORLDS) {
            for (Territory territory : ask(background -> loka.fetchTerritories(world, background))) {
                now.put(territory.key(), territory);
            }
        }
        if (now.isEmpty()) {
            throw new ApiException("The territory sweep came back empty", false);
        }
        snapshot = now;
        lookUpTheUnknown(now);
        store.record(now, fallenTowns(now), deletedTowns, deletedTownsLoadedAt);
        refreshAlliances();

        // Last, because it is long and in no hurry: every town on show already has its ground.
        state = State.IDLE;
        List<TownLogEvent> late = refreshDeletedTowns();
        late.addAll(fallenTowns(now));
        store.record(now, late, deletedTowns, deletedTownsLoadedAt);
        BetterLoka.LOGGER.info("[betterloka] town sweep: {} territories, {} deleted towns on record,"
                        + " {} just fallen, newest {}",
                now.size(), deletedTowns.size(), fell.size(), newestFallenText());
    }

    /** At most this many towns are asked for by name in one sweep; the list of deleted towns has the rest. */
    private static final int LOOK_UPS = 15;

    /**
     * Asks for the fallen towns whose ground is not known yet, one request each: those in the log, then
     * those a territory still names. On a fresh install the list of deleted towns is forty-odd pages
     * behind everything else, and this is what puts a place on the cards before it.
     */
    private void lookUpTheUnknown(Map<String, Territory> now) {
        java.util.Set<String> unknown = new java.util.LinkedHashSet<>();
        store.events().forEach(event -> unknown.add(event.townId()));
        if (!livingTowns.isEmpty()) {
            now.values().forEach(territory -> unknown.add(territory.townId()));
        }
        unknown.removeIf(id -> id == null || id.isBlank() || livingTowns.containsKey(id)
                || known().containsKey(id) && known().get(id).territoryNum() != null);
        Map<String, LokaTown> found = new HashMap<>(lookedUp);
        try {
            for (String id : unknown.stream().limit(LOOK_UPS).toList()) {
                LokaTown town = ask(background -> loka.fetchTown(id, background));
                if (town != null && town.deleted()) {
                    found.put(id, town);
                }
            }
        } catch (ApiException e) {
            BetterLoka.LOGGER.debug("Could not look up a fallen town", e);
        }
        lookedUp = Map.copyOf(found);
    }

    /** Every deleted town known: Loka's list, and the ones asked for before it was read. */
    private Map<String, LokaTown> known() {
        if (lookedUp.isEmpty()) {
            return deletedTowns;
        }
        Map<String, LokaTown> all = new HashMap<>(deletedTowns);
        all.putAll(lookedUp);
        return all;
    }

    /** The newest fallen town and its date, for the diagnostic line. */
    private String newestFallenText() {
        List<FallenTown> fallen = fallen();
        if (fallen.isEmpty()) {
            return "none";
        }
        FallenTown newest = fallen.get(0);
        return newest.name() + " @ " + java.time.Instant.ofEpochMilli(newest.at());
    }

    /**
     * Territories still recorded to a town Loka no longer has.
     *
     * <p>Reported whether or not the mod was running when it happened — the dangling id is a standing
     * fact about the territory, not an event that has to be caught.
     */
    private List<TownLogEvent> fallenTowns(Map<String, Territory> now) {
        List<TownLogEvent> events = new ArrayList<>();
        for (FallenTowns.Fallen fallen : FallenTowns.detect(now.values(), known())) {
            for (Territory territory : fallen.territories()) {
                events.add(TownLogEvent.of(territory, fallen.town().id(), fallen.town().name()));
            }
        }
        return events;
    }

    /**
     * Takes a reading of who is allied with whom.
     *
     * <p>One request. Loka publishes the alliances that exist right now and keeps no history, so
     * "who do they usually ally with" can only be built by looking regularly and remembering — which
     * is why this rides along with the territory sweep rather than being asked for on demand.
     */
    private void refreshAlliances() {
        try {
            List<LokaAlliance> found = loka.fetchAlliances();
            if (found.isEmpty()) {
                return;
            }
            alliances = List.copyOf(found);

            Map<String, String> names = new HashMap<>();
            for (LokaAlliance alliance : found) {
                for (String townId : alliance.townIds()) {
                    // From the roster this same sweep read: asking for sixty names one by one, ahead of
                    // the queue, spent all Loka allows and left the rest of the sweep refused.
                    LokaTown town = livingTowns.get(townId);
                    if (town != null && town.name() != null) {
                        names.put(townId, town.name());
                    }
                }
            }
            store.recordAlliances(found, names);
        } catch (ApiException e) {
            BetterLoka.LOGGER.debug("Could not refresh the alliance list", e);
        }
    }

    /** Every alliance as of the last sweep. */
    public List<LokaAlliance> alliances() {
        return alliances;
    }

    /** The alliance a town is currently in, or {@code null} if it is in none. */
    public LokaAlliance allianceOf(String townId) {
        for (LokaAlliance alliance : alliances) {
            if (alliance.contains(townId)) {
                return alliance;
            }
        }
        return null;
    }

    /** Who this town has been allied with while the mod has been watching, longest first. */
    public List<TownLogStore.TownPartner> partnersOf(String townId) {
        return store.partnersOf(townId);
    }

    /**
     * The towns that were on the map last poll and are not on it now.
     *
     * <p>This is the question the module is actually asking — is this town still there — and the
     * living roster is where it is answered. It was being asked of the deleted listing instead,
     * which is forty-two pages and so only re-read when its count moved or an hour had passed; a
     * town could fall and go unnoticed for the better part of an hour. The living roster is seventy-
     * five towns over four pages, cheap enough to diff on every sweep, so a fall is seen within one
     * poll and dated to it.
     *
     * <p>The first sweep seeds the roster and reports nothing, for the same reason the deleted
     * listing does: everything already gone was already gone.
     */
    private List<TownLogEvent> vanishedFromTheMap() {
        Map<String, LokaTown> now;
        try {
            now = ask(loka::fetchLivingTowns);
        } catch (ApiException e) {
            lastError = e.getMessage();
            BetterLoka.LOGGER.warn("[betterloka] could not read the living town roster", e);
            return List.of();
        }
        if (now.isEmpty()) {
            BetterLoka.LOGGER.warn("[betterloka] the living town roster came back empty; ignoring it");
            return List.of();
        }

        Map<String, LokaTown> before = livingTowns;
        livingTowns = Map.copyOf(now);
        store.recordLivingTowns(livingTowns);
        if (before.isEmpty()) {
            BetterLoka.LOGGER.info("[betterloka] first living-town roster: {} towns taken as the "
                    + "baseline, none reported as having just fallen", now.size());
            return List.of();
        }

        List<TownLogEvent> gone = new ArrayList<>();
        Map<String, LokaTown> dead = new HashMap<>(deletedTowns);
        for (Map.Entry<String, LokaTown> entry : before.entrySet()) {
            if (!now.containsKey(entry.getKey())) {
                dead.put(entry.getKey(), entry.getValue());
                gone.addAll(FallenTown.eventsFor(entry.getValue(), snapshot.values()));
            }
        }
        if (!gone.isEmpty()) {
            if (!deletedTowns.isEmpty()) {
                // The roster names the ground each stood on, so nothing has to wait for Loka's own list.
                deletedTowns = Map.copyOf(dead);
            }
            BetterLoka.LOGGER.info("[betterloka] left the map since the last poll: {}",
                    gone.stream().map(TownLogEvent::townName).distinct().toList());
        }
        return gone;
    }

    /** Reads the deleted towns again, and reports the ones that were not among them last time. */
    private List<TownLogEvent> refreshDeletedTowns() {
        if (!deletedListChanged()) {
            return new ArrayList<>();
        }
        try {
            Map<String, LokaTown> deleted = new HashMap<>();
            LokaApi.TownPage first = loka.fetchDeletedTownPage(0);
            collect(first, deleted);
            for (int page = 1; page < first.totalPages(); page++) {
                collect(loka.fetchDeletedTownPage(page), deleted);
            }
            if (deleted.isEmpty()) {
                BetterLoka.LOGGER.warn(
                        "[betterloka] the deleted-town listing came back empty; keeping the {} we had",
                        deletedTowns.size());
                return new ArrayList<>();
            }

            List<TownLogEvent> fell = newlyDeleted(deleted);
            deletedTowns = Map.copyOf(deleted);
            deletedTownsLoadedAt = System.currentTimeMillis();
            deletedTownCount = deletedTownCountNow >= 0 ? deletedTownCountNow : deleted.size();
            BetterLoka.LOGGER.info(
                    "[betterloka] deleted towns refreshed: {} on record, {} fell since the last poll",
                    deleted.size(), fell.size());
            return fell;
        } catch (ApiException e) {
            // Loudly: a listing that silently stops refreshing is exactly how this went unnoticed.
            BetterLoka.LOGGER.warn("[betterloka] could not refresh the deleted town list", e);
            return new ArrayList<>();
        }
    }

    /**
     * Whether the listing is worth re-reading.
     *
     * <p>A town falling changes nothing in the territory data, so the count is the only cheap signal
     * that one has: one request against the forty a full listing costs. The hourly age is a backstop
     * for the case where a town falls and another is created between two polls, leaving the count
     * unchanged.
     */
    private boolean deletedListChanged() {
        try {
            int count = ask(loka::countDeletedTowns);
            deletedTownCountNow = count;
            if (deletedTowns.isEmpty()) {
                return true;
            }
            if (count >= 0 && count != deletedTownCount) {
                return true;
            }
        } catch (ApiException e) {
            BetterLoka.LOGGER.debug("Could not count deleted towns", e);
        }
        return deletedTowns.isEmpty() || System.currentTimeMillis() - deletedTownsLoadedAt > DELETED_LIST_MILLIS;
    }

    /**
     * The towns in {@code deleted} that were not there last time.
     *
     * <p>This is the fix for the thing that made the list wrong. A fallen town used to be found by
     * the claims it left behind, so one whose land Loka had already reclaimed — Drovath, on the day
     * this was reported — could never appear at all, while one whose claims still dangle stayed on
     * the list for ever wearing the date the mod first noticed it rather than the date it fell.
     *
     * <p>The first run seeds the baseline and reports nothing: 826 towns have been deleted over the
     * server's life, and none of them fell today.
     */
    private List<TownLogEvent> newlyDeleted(Map<String, LokaTown> deleted) {
        if (deletedTowns.isEmpty()) {
            BetterLoka.LOGGER.info("[betterloka] first deleted-town listing: {} towns taken as the "
                    + "baseline, none reported as having just fallen", deleted.size());
            return new ArrayList<>();
        }
        List<TownLogEvent> fell = new ArrayList<>();
        for (Map.Entry<String, LokaTown> entry : deleted.entrySet()) {
            if (!deletedTowns.containsKey(entry.getKey())) {
                fell.addAll(FallenTown.eventsFor(entry.getValue(), snapshot.values()));
            }
        }
        return fell;
    }

    private static void collect(LokaApi.TownPage page, Map<String, LokaTown> into) {
        for (LokaTown town : page.towns()) {
            if (town.id() != null) {
                into.put(town.id(), town);
            }
        }
    }

    /** The towns that have fallen, newest first, each with the ground it stood on. */
    public List<FallenTown> fallen() {
        return FallenTown.of(store.events(), known(), snapshot);
    }

    /**
     * A town Loka has deleted, by name.
     *
     * <p>The living-town lookup 404s on these, so a name that finds nothing there is usually a town
     * that is gone rather than one that never existed.
     */
    public LokaTown deletedByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (LokaTown town : deletedTowns.values()) {
            if (name.equalsIgnoreCase(town.name())) {
                return town;
            }
        }
        return null;
    }

    /** The territories one town currently holds. */
    public List<Territory> heldBy(String townId) {
        List<Territory> held = new ArrayList<>();
        if (townId == null) {
            return held;
        }
        for (Territory territory : snapshot.values()) {
            if (townId.equals(territory.townId())) {
                held.add(territory);
            }
        }
        held.sort(Comparator.comparing(Territory::world).thenComparing(t -> numberOf(t.num())));
        return held;
    }

    private static int numberOf(String num) {
        try {
            return Integer.parseInt(num);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    public State state() {
        return state;
    }

    /** When Loka was last asked, or 0 if it has not been yet this session. */
    public long lastCheckAt() {
        return lastCheckAt;
    }

    /** Whether Loka's list of deleted towns, and so the ground each stood on, has been read. */
    public boolean seatsKnown() {
        return deletedTownsLoadedAt != 0;
    }

    /** Whether everything has been read since the game started. */
    public boolean swept() {
        return lastPollAt != 0;
    }

    public String lastError() {
        return lastError;
    }

    public void stop() {
        scheduler.shutdownNow();
    }
}
