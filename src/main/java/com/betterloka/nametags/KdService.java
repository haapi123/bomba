package com.betterloka.nametags;

import com.betterloka.BetterLoka;
import com.betterloka.api.ApiException;
import com.betterloka.api.EldritchApi;
import com.betterloka.api.HttpTransport;
import com.betterloka.data.LruCache;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Supplies K/D ratios for the nameplates drawn above players in the world.
 *
 * <p>Rendering happens every frame, so lookups here never block: a miss returns empty and schedules
 * a fetch in the background, and the number appears a moment later. Each name is fetched at most
 * once per cache window however many times it is drawn, and players EldritchBot has never seen are
 * remembered as misses so a lobby full of newcomers cannot turn into a request loop.
 */
public final class KdService {
    private static final long HIT_TTL_MILLIS = 15 * 60 * 1000L;
    private static final long MISS_TTL_MILLIS = 5 * 60 * 1000L;

    /** Above this many pending fetches, new ones wait — a big fight should trickle, not flood. */
    private static final int MAX_IN_FLIGHT = 6;

    private record Entry(Double killDeath, long fetchedAt) {
        boolean expired() {
            long ttl = killDeath == null ? MISS_TTL_MILLIS : HIT_TTL_MILLIS;
            return System.currentTimeMillis() - fetchedAt > ttl;
        }
    }

    /**
     * How many players' K/D to keep.
     *
     * <p>One entry per distinct name seen on a nameplate, so the ceiling is however many players
     * walk past over a session. Comfortably more than a full server, and no longer unbounded.
     */
    private static final int MAX_CACHED_PLAYERS = 2000;

    private final HttpTransport transport;
    /**
     * No expiry here on purpose: {@link Entry} carries its own, and a stale value is deliberately
     * still shown while its refresh runs so the nameplate does not flicker back to blank. The cache
     * bounds how many are kept; the entry decides when one is out of date.
     */
    private final LruCache<String, Entry> cache = new LruCache<>(MAX_CACHED_PLAYERS, 0);
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public KdService(HttpTransport transport) {
        this.transport = transport;
    }

    /**
     * @return the player's K/D if it is already cached, otherwise empty — and a fetch is queued so a
     * later frame has it.
     */
    public OptionalDouble killDeathOf(String playerName) {
        if (playerName == null || playerName.isEmpty()) {
            return OptionalDouble.empty();
        }
        String key = EldritchApi.cacheKey(playerName);
        Entry entry = cache.get(key);
        if (entry != null && !entry.expired()) {
            return entry.killDeath() == null ? OptionalDouble.empty() : OptionalDouble.of(entry.killDeath());
        }
        queueFetch(key, playerName);
        // Keep showing the stale value while the refresh runs, rather than flickering back to blank.
        return entry != null && entry.killDeath() != null ? OptionalDouble.of(entry.killDeath()) : OptionalDouble.empty();
    }

    private void queueFetch(String key, String playerName) {
        if (inFlight.size() >= MAX_IN_FLIGHT || !inFlight.add(key)) {
            return;
        }
        transport.backgroundExecutor().execute(() -> {
            Double value = null;
            try {
                // Kills and deaths alone; the endpoint answers {} for a name it does not know.
                value = ratio(transport.get(EldritchApi.BASE_URL + "/api/player/"
                        + URLEncoder.encode(playerName, StandardCharsets.UTF_8).replace("+", "%20"), true));
            } catch (ApiException e) {
                if (!e.notFound()) {
                    BetterLoka.LOGGER.debug("Could not fetch K/D for {}", playerName, e);
                }
            } finally {
                cache.put(key, new Entry(value, System.currentTimeMillis()));
                inFlight.remove(key);
            }
        });
    }

    /** The K/D in one player's record, or {@code null} for one with no fights or no record. */
    static Double ratio(String body) {
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            int kills = json.has("kills") ? json.get("kills").getAsInt() : 0;
            int deaths = json.has("deaths") ? json.get("deaths").getAsInt() : 0;
            return kills <= 0 && deaths <= 0 ? null : Double.valueOf(kills / (double) Math.max(1, deaths));
        } catch (JsonParseException | IllegalStateException | NumberFormatException | UnsupportedOperationException e) {
            return null;
        }
    }
}
