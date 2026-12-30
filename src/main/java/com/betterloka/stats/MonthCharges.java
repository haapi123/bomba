package com.betterloka.stats;

import com.betterloka.BetterLoka;
import com.betterloka.api.ApiException;
import com.betterloka.api.EldritchApi;
import com.betterloka.api.EldritchApi.Charges;
import com.betterloka.api.EldritchApi.FightRow;
import com.betterloka.api.model.Json;
import com.betterloka.data.JsonStore;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Who has taken the most charges this month.
 *
 * <p>Charges are only on EldritchBot's fight pages, one page a fight, so this reads the month's list
 * of fights and then each fight once. It is a few hundred pages the first time, which is why it runs
 * only once somebody opens the board, a few at a time, and keeps every fight it has read: a finished
 * fight does not change, and after that only new ones are asked for.
 */
public final class MonthCharges {
    private static final long REFRESH_MILLIS = 5 * 60 * 1000L;
    /** A month is a few hundred fights at eight a page; this is only a guard. */
    private static final int MAX_PAGES = 250;
    private static final int WORKERS = 3;
    /** Failures in a row after which a pass gives up, to be tried again later. */
    private static final int GIVE_UP = 6;
    /** How many fights are read between saves. */
    private static final int SAVE_EVERY = 40;

    /** One player's month: charges, and the fights they were in. */
    public record Taken(UUID uuid, String name, int charges, int fights) {
    }

    /** How far the month has been read. */
    public record Progress(boolean running, int read, int total, boolean listed, boolean failed) {
        public boolean complete() {
            return listed && read >= total;
        }
    }

    /** What is kept: the month, and per fight who took how many. */
    record Saved(String month, Map<String, List<Charges>> fights) {
    }

    private final EldritchApi api;
    private final JsonStore<Saved> disk;
    private final ExecutorService workers = Executors.newFixedThreadPool(WORKERS, runnable -> {
        Thread thread = new Thread(runnable, "BetterLoka-Charges");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();

    /** Fight id → its players, newest fight first; guarded by itself. */
    private final Map<String, List<Charges>> fights = new LinkedHashMap<>();
    private volatile String month = "";
    private volatile int total;
    private volatile boolean listed;
    private volatile boolean failed;
    private volatile long refreshedAt;

    public MonthCharges(EldritchApi api, Path file) {
        this.api = api;
        this.disk = new JsonStore<>(file, JsonStore.envelopeOf(Saved.class), 40L * 24 * 60 * 60 * 1000);
    }

    public Progress progress() {
        int read;
        synchronized (fights) {
            read = fights.size();
        }
        return new Progress(running.get(), read, Math.max(total, read), listed, failed);
    }

    /** The month's top, from what has been read so far. */
    public List<Taken> top(int count) {
        synchronized (fights) {
            return top(fights.values(), count);
        }
    }

    static List<Taken> top(Iterable<List<Charges>> fights, int count) {
        Map<String, int[]> sums = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (List<Charges> fight : fights) {
            for (Charges player : fight) {
                int[] sum = sums.computeIfAbsent(player.uuid(), key -> new int[2]);
                sum[0] += player.taken();
                sum[1]++;
                names.putIfAbsent(player.uuid(), player.name());
            }
        }
        List<Taken> out = new ArrayList<>();
        sums.forEach((uuid, sum) -> {
            if (sum[0] > 0) {
                out.add(new Taken(dashed(uuid), names.get(uuid), sum[0], sum[1]));
            }
        });
        // A tie goes to whoever took as many in fewer fights.
        out.sort(Comparator.comparingInt((Taken t) -> -t.charges()).thenComparingInt(Taken::fights)
                .thenComparing(t -> String.valueOf(t.name())));
        return List.copyOf(out.subList(0, Math.min(count, out.size())));
    }

    /** The site writes UUIDs without their dashes. */
    static UUID dashed(String uuid) {
        return Json.parseUuid(uuid != null && uuid.length() == 32 ? uuid.replaceFirst(
                "(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5") : uuid);
    }

    /** Reads what is new, if it has been a while; returns at once. */
    public void refreshIfDue() {
        if (System.currentTimeMillis() - refreshedAt < REFRESH_MILLIS || !running.compareAndSet(false, true)) {
            return;
        }
        // Its own thread: the workers are what it waits on.
        Thread reader = new Thread(() -> {
            try {
                read();
            } catch (RuntimeException e) {
                failed = true;
                BetterLoka.LOGGER.debug("Could not read the month's charges", e);
            } finally {
                refreshedAt = System.currentTimeMillis();
                running.set(false);
            }
        }, "BetterLoka-Charges-List");
        reader.setDaemon(true);
        reader.start();
    }

    /** Asks again now, for a retry button. */
    public void retry() {
        refreshedAt = 0;
        refreshIfDue();
    }

    private void read() {
        LocalDate today = BattleIndex.today();
        String now = BattleIndex.monthKey(today);
        if (!now.equals(month)) {
            Saved saved = disk.read();
            synchronized (fights) {
                fights.clear();
                if (saved != null && now.equals(saved.month()) && saved.fights() != null) {
                    fights.putAll(saved.fights());
                }
            }
            month = now;
            total = 0;
            listed = false;
        }
        failed = false;

        List<String> ids = list(today.getMonthValue());
        if (ids == null) {
            failed = true;
            return;
        }
        total = ids.size();
        listed = true;

        List<String> missing = new ArrayList<>();
        synchronized (fights) {
            for (String id : ids) {
                if (!fights.containsKey(id)) {
                    missing.add(id);
                }
            }
        }
        AtomicInteger next = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < WORKERS; i++) {
            tasks.add(CompletableFuture.runAsync(() -> {
                int at;
                while ((at = next.getAndIncrement()) < missing.size() && failures.get() < GIVE_UP) {
                    readFight(missing.get(at), failures);
                }
            }, workers));
        }
        tasks.forEach(CompletableFuture::join);
        failed = failures.get() >= GIVE_UP;
        if (!missing.isEmpty()) {
            save();
        }
    }

    private void readFight(String id, AtomicInteger failures) {
        try {
            List<Charges> players = api.fetchCharges(id);
            failures.set(0);
            int held;
            synchronized (fights) {
                fights.put(id, players);
                held = fights.size();
            }
            if (held % SAVE_EVERY == 0) {
                save();
            }
        } catch (ApiException | RuntimeException e) {
            failures.incrementAndGet();
            BetterLoka.LOGGER.debug("Could not read the charges of fight {}", id, e);
        }
    }

    /** Every fight of the month, newest first; {@code null} if the list could not be read to its end. */
    private List<String> list(int wanted) {
        List<String> ids = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            List<FightRow> rows;
            try {
                rows = api.fetchFightList(page);
            } catch (ApiException | RuntimeException e) {
                BetterLoka.LOGGER.debug("Could not read the fight list, page {}", page, e);
                return null;
            }
            int before = ids.size();
            for (FightRow row : rows) {
                if (row.month() == wanted) {
                    if (!ids.contains(row.id())) {
                        ids.add(row.id());
                    }
                } else if (!ids.isEmpty() || row.month() == (wanted + 10) % 12 + 1) {
                    // Last month's: everything after it is older still.
                    return ids;
                }
            }
            if (rows.isEmpty() || before == ids.size() && page > 1) {
                return ids;
            }
            if (!listed) {
                total = ids.size();
            }
        }
        return ids;
    }

    private synchronized void save() {
        Map<String, List<Charges>> copy;
        synchronized (fights) {
            copy = new LinkedHashMap<>(fights);
        }
        disk.write(new Saved(month, copy));
    }
}
