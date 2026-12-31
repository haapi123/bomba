package com.betterloka.stats;

import com.betterloka.BetterLoka;
import com.betterloka.api.model.ArenaRank;
import com.betterloka.api.model.Json;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The leaderboards as the BetterLoka server has them in its database: all of them in one small
 * answer, where working them out here takes hundreds of requests.
 *
 * <p>Only a shortcut. A board the server cannot give, has let go stale or has for another month is
 * not {@link #usable}, and {@link Leaderboards} reads it from Loka and EldritchBot itself.
 */
public final class ServerBoards {
    static final String KILLS = "kills";
    static final String CHARGES = "charges";
    static final String RIVI = "rivi";
    static final String RIVI_MONTH = "riviMonth";
    /** The potion ladder, as the server put it together from Loka's public player records. */
    static final String RANKED = "ranked";

    private static final long REFRESH_MILLIS = 60_000L;
    /** While the server is still counting, or did not answer. */
    private static final long SOON_MILLIS = 15_000L;
    /** How long an answer is waited for before the board is read from its source meanwhile. */
    static final long PATIENCE_MILLIS = 2_500L;
    /** The server looks every few minutes; numbers older than this mean it has lost its source. */
    private static final long STALE_SECONDS = 3 * 60 * 60L;

    /** A line: {@code name} may be {@code null}; {@code rank} is only on the ladder, whose fights are wins and deaths losses. */
    record Line(UUID uuid, String name, int value, int fights, int deaths, ArenaRank rank) {
    }

    /** One board: how much of what it rests on has been read, and how old it was when it was sent. */
    record Served(int percent, long ageSeconds, List<Line> lines) {
    }

    private final Supplier<CompletableFuture<JsonObject>> server;
    private final Supplier<LocalDate> today;
    private final LongSupplier clock;

    private volatile Map<String, Served> boards = Map.of();
    private volatile String month = "";
    private volatile long servedAt;
    private long askedAt;
    private long nextAt;
    private boolean asking;
    /** Whether the first question has had its answer, or none: only that one is waited for. */
    private boolean settled;

    public ServerBoards(Supplier<CompletableFuture<JsonObject>> server) {
        this(server, BattleIndex::today, System::currentTimeMillis);
    }

    ServerBoards(Supplier<CompletableFuture<JsonObject>> server, Supplier<LocalDate> today, LongSupplier clock) {
        this.server = server;
        this.today = today;
        this.clock = clock;
    }

    /** Asks the server if it has been a while; returns at once. */
    public void refreshIfDue() {
        synchronized (this) {
            if (asking || clock.getAsLong() < nextAt) {
                return;
            }
            asking = true;
            askedAt = clock.getAsLong();
        }
        CompletableFuture<JsonObject> answer;
        try {
            answer = server.get();
        } catch (RuntimeException e) {
            answer = CompletableFuture.failedFuture(e);
        }
        answer.handle((body, error) -> {
            boolean whole = false;
            try {
                if (error == null && body != null) {
                    whole = take(body);
                } else {
                    BetterLoka.LOGGER.debug("No leaderboards from the server: {}", String.valueOf(error));
                }
            } catch (RuntimeException e) {
                BetterLoka.LOGGER.debug("Could not read the server's leaderboards", e);
            }
            synchronized (this) {
                asking = false;
                settled = true;
                nextAt = clock.getAsLong() + (whole ? REFRESH_MILLIS : SOON_MILLIS);
            }
            return null;
        });
    }

    /** Asks again at the next look, for a retry button. */
    public synchronized void retry() {
        nextAt = 0;
    }

    /** Whether the first answer is still worth waiting for, rather than reading the board from its source. */
    public synchronized boolean waiting() {
        return !settled && (askedAt == 0 || clock.getAsLong() - askedAt < PATIENCE_MILLIS);
    }

    /** A board to show as it is, or {@code null} when it has to be read from its source. */
    Served usable(String name) {
        Served served = boards.get(name);
        if (served == null || served.ageSeconds() < 0
                || served.ageSeconds() + (clock.getAsLong() - servedAt) / 1000 > STALE_SECONDS) {
            return null;
        }
        // The month can turn over on either side of the answer.
        return RIVI.equals(name) || RANKED.equals(name) || month.equals(BattleIndex.monthKey(today.get())) ? served : null;
    }

    /** @return whether every board was there and whole */
    private boolean take(JsonObject body) {
        JsonObject all = Json.object(body, "boards");
        if (all == null) {
            return false;
        }
        boolean whole = true;
        Map<String, Served> read = new HashMap<>();
        for (String name : List.of(KILLS, CHARGES, RIVI, RIVI_MONTH, RANKED)) {
            JsonObject board = Json.object(all, name);
            if (board == null) {
                // A server from before 0.70 has no ladder, and will not have one a moment later either.
                whole &= RANKED.equals(name);
                continue;
            }
            List<Line> lines = new ArrayList<>();
            JsonElement rows = board.get("rows");
            if (rows != null && rows.isJsonArray()) {
                for (JsonElement element : rows.getAsJsonArray()) {
                    JsonObject row = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
                    UUID uuid = Json.uuid(row, "uuid");
                    if (uuid != null && lines.size() < Leaderboards.SIZE) {
                        String player = Json.string(row, "name");
                        lines.add(new Line(uuid, player != null && player.matches("\\w{1,16}") ? player : null,
                                Json.integer(row, "value", 0), Json.integer(row, "fights", 0), Json.integer(row, "deaths", 0),
                                ArenaRank.parse(Json.string(row, "rank"))));
                    }
                }
            }
            int percent = Math.max(0, Math.min(100, Json.integer(board, "percent", 0)));
            whole &= percent == 100;
            read.put(name, new Served(percent, Json.integer(board, "age", -1), List.copyOf(lines)));
        }
        month = String.valueOf(Json.string(body, "month"));
        servedAt = Math.max(1, clock.getAsLong());
        boards = Map.copyOf(read);
        return whole;
    }
}
