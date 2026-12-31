package com.betterloka.assistantserver;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The leaderboards' numbers in the database: what every player did in each month, added up as battles
 * are read.
 *
 * <ul>
 *   <li>{@code loka_kills}: fights, kills and deaths per player and month, Conquest and RIVI apart;</li>
 *   <li>{@code loka_charges}: charges taken, and the fights they were in, per player and month;</li>
 *   <li>{@code loka_players}: the names that go with the ids;</li>
 *   <li>{@code loka_counted}: every battle already added up, so none is ever added twice;</li>
 *   <li>{@code loka_progress}: how far the reading has got, so a restart carries on;</li>
 *   <li>{@code loka_ranked}: every known player's rank, wins and losses on the potion ladder.</li>
 * </ul>
 *
 * <p>A battle is marked counted in the same transaction that adds it up: a server stopped half-way
 * has either both or neither. Plain SQL that MySQL, MariaDB and H2 (in MySQL mode, for the tests) take.
 */
final class LeaderboardStore {
    /** Where a counted battle came from; the two sites number theirs apart. */
    static final String BATTLES = "battle";
    static final String CHARGES = "charges";

    static final String CONQUEST = "conquest";
    static final String RIVI = "rivi";

    /** One player's part in one battle. */
    record Part(String player, int kills, int deaths) {
    }

    /** One finished battle: {@code format} is {@link #CONQUEST} or {@link #RIVI}. */
    record Battle(String id, String format, String month, List<Part> players) {
    }

    /** One player's charges in one fight. */
    record Taken(String player, String name, int charges) {
    }

    /** A line of a board. {@code name} is {@code null} until it is known. */
    record Line(String player, String name, int value, int fights, int deaths) {
    }

    private static final String[] TABLES = {"""
            CREATE TABLE IF NOT EXISTS loka_kills (
              format VARCHAR(8) NOT NULL,
              month_key CHAR(7) NOT NULL,
              player CHAR(36) NOT NULL,
              fights INT NOT NULL,
              kills INT NOT NULL,
              deaths INT NOT NULL,
              PRIMARY KEY (format, month_key, player)
            )""", """
            CREATE TABLE IF NOT EXISTS loka_charges (
              month_key CHAR(7) NOT NULL,
              player CHAR(36) NOT NULL,
              fights INT NOT NULL,
              charges INT NOT NULL,
              PRIMARY KEY (month_key, player)
            )""", """
            CREATE TABLE IF NOT EXISTS loka_players (
              player CHAR(36) NOT NULL,
              name VARCHAR(32) NOT NULL,
              checked_at BIGINT NOT NULL,
              PRIMARY KEY (player)
            )""", """
            CREATE TABLE IF NOT EXISTS loka_counted (
              source VARCHAR(8) NOT NULL,
              id VARCHAR(64) NOT NULL,
              month_key CHAR(7) NOT NULL,
              PRIMARY KEY (source, id)
            )""", """
            CREATE TABLE IF NOT EXISTS loka_progress (
              name VARCHAR(32) NOT NULL,
              amount BIGINT NOT NULL,
              PRIMARY KEY (name)
            )""", """
            CREATE TABLE IF NOT EXISTS loka_ranked (
              player CHAR(36) NOT NULL,
              ladder_rank VARCHAR(24) NULL,
              wins INT NOT NULL,
              losses INT NOT NULL,
              checked_at BIGINT NOT NULL,
              PRIMARY KEY (player)
            )"""};

    private final DuelStore.Connections connections;

    LeaderboardStore(DuelStore.Connections connections) {
        this.connections = connections;
    }

    /** Makes the tables that are not there yet. */
    void createTables() throws SQLException {
        try (Connection connection = connections.open(); Statement statement = connection.createStatement()) {
            for (String table : TABLES) {
                statement.execute(table);
            }
        }
    }

    // ---- adding up ----

    /**
     * Adds up the battles not counted yet, all of them or, if the database fails, none.
     *
     * @return how many were new
     */
    int addBattles(Collection<Battle> battles) throws SQLException {
        return inOneGo(connection -> {
            Map<String, Battle> fresh = new HashMap<>();
            battles.forEach(battle -> fresh.putIfAbsent(battle.id(), battle));
            fresh.keySet().removeAll(counted(connection, BATTLES, fresh.keySet()));
            if (fresh.isEmpty()) {
                return 0;
            }
            // Summed first: the same players are in most of a page's battles, and a row each is enough.
            Map<List<String>, int[]> sums = new HashMap<>();
            for (Battle battle : fresh.values()) {
                markCounted(connection, BATTLES, battle.id(), battle.month());
                for (Part part : battle.players()) {
                    int[] sum = sums.computeIfAbsent(List.of(battle.format(), battle.month(), part.player()), key -> new int[3]);
                    sum[0]++;
                    sum[1] += part.kills();
                    sum[2] += part.deaths();
                }
            }
            try (PreparedStatement add = connection.prepareStatement(
                    "INSERT INTO loka_kills (format, month_key, player, fights, kills, deaths) VALUES (?, ?, ?, ?, ?, ?)"
                            + " ON DUPLICATE KEY UPDATE fights = fights + VALUES(fights), kills = kills + VALUES(kills),"
                            + " deaths = deaths + VALUES(deaths)")) {
                for (Map.Entry<List<String>, int[]> entry : sums.entrySet()) {
                    add.setString(1, entry.getKey().get(0));
                    add.setString(2, entry.getKey().get(1));
                    add.setString(3, entry.getKey().get(2));
                    add.setInt(4, entry.getValue()[0]);
                    add.setInt(5, entry.getValue()[1]);
                    add.setInt(6, entry.getValue()[2]);
                    add.addBatch();
                }
                if (!sums.isEmpty()) {
                    add.executeBatch();
                }
            }
            return fresh.size();
        });
    }

    /**
     * Adds up one fight's charges, unless it has been already; the names that come with them are kept.
     *
     * @return whether it was new
     */
    boolean addCharges(String fight, String month, List<Taken> players) throws SQLException {
        return inOneGo(connection -> {
            if (!counted(connection, CHARGES, Set.of(fight)).isEmpty()) {
                return false;
            }
            markCounted(connection, CHARGES, fight, month);
            if (players.isEmpty()) {
                return true;
            }
            try (PreparedStatement add = connection.prepareStatement(
                    "INSERT INTO loka_charges (month_key, player, fights, charges) VALUES (?, ?, 1, ?)"
                            + " ON DUPLICATE KEY UPDATE fights = fights + 1, charges = charges + VALUES(charges)")) {
                for (Taken player : players) {
                    add.setString(1, month);
                    add.setString(2, player.player());
                    add.setInt(3, player.charges());
                    add.addBatch();
                }
                add.executeBatch();
            }
            // Only where there is none, and to be checked: Loka's own answer, once asked for, is the newer one.
            try (PreparedStatement name = connection.prepareStatement(
                    "INSERT INTO loka_players (player, name, checked_at) VALUES (?, ?, 0) ON DUPLICATE KEY UPDATE player = player")) {
                boolean any = false;
                for (Taken player : players) {
                    if (player.name() != null && !player.name().isBlank() && player.name().length() <= 32) {
                        name.setString(1, player.player());
                        name.setString(2, player.name());
                        name.addBatch();
                        any = true;
                    }
                }
                if (any) {
                    name.executeBatch();
                }
            }
            return true;
        });
    }

    /** Which of these have been counted already. */
    Set<String> counted(String source, Collection<String> ids) throws SQLException {
        try (Connection connection = connections.open()) {
            return counted(connection, source, ids);
        }
    }

    /** Whether anything of a month has been counted from a source. */
    boolean begun(String source, String month) throws SQLException {
        try (Connection connection = connections.open(); PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM loka_counted WHERE source = ? AND month_key = ? LIMIT 1")) {
            query.setString(1, source);
            query.setString(2, month);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    private static Set<String> counted(Connection connection, String source, Collection<String> ids) throws SQLException {
        Set<String> found = new HashSet<>();
        if (ids.isEmpty()) {
            return found;
        }
        String marks = String.join(", ", java.util.Collections.nCopies(ids.size(), "?"));
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT id FROM loka_counted WHERE source = ? AND id IN (" + marks + ")")) {
            query.setString(1, source);
            int at = 2;
            for (String id : ids) {
                query.setString(at++, id);
            }
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    found.add(rows.getString(1));
                }
            }
        }
        return found;
    }

    private static void markCounted(Connection connection, String source, String id, String month) throws SQLException {
        try (PreparedStatement mark = connection.prepareStatement(
                "INSERT INTO loka_counted (source, id, month_key) VALUES (?, ?, ?)")) {
            mark.setString(1, source);
            mark.setString(2, id);
            mark.setString(3, month);
            mark.executeUpdate();
        }
    }

    // ---- the boards ----

    /** Most kills first, then fewest deaths, as the mod orders them. {@code month} {@code null} for all time. */
    List<Line> topKills(String format, String month, int count) throws SQLException {
        String sql = "SELECT k.player, n.name, SUM(k.kills) AS total, SUM(k.fights) AS fought, SUM(k.deaths) AS died"
                + " FROM loka_kills k LEFT JOIN loka_players n ON n.player = k.player WHERE k.format = ?"
                + (month == null ? "" : " AND k.month_key = ?")
                + " GROUP BY k.player, n.name HAVING SUM(k.kills) > 0 ORDER BY total DESC, died ASC, k.player ASC LIMIT " + count;
        try (Connection connection = connections.open(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setString(1, format);
            if (month != null) {
                query.setString(2, month);
            }
            return lines(query);
        }
    }

    /** Most charges taken first; a tie goes to whoever took as many in fewer fights. */
    List<Line> topCharges(String month, int count) throws SQLException {
        String sql = "SELECT c.player, n.name, c.charges, c.fights, 0"
                + " FROM loka_charges c LEFT JOIN loka_players n ON n.player = c.player"
                + " WHERE c.month_key = ? AND c.charges > 0 ORDER BY c.charges DESC, c.fights ASC, n.name ASC LIMIT " + count;
        try (Connection connection = connections.open(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setString(1, month);
            return lines(query);
        }
    }

    private static List<Line> lines(PreparedStatement query) throws SQLException {
        List<Line> out = new ArrayList<>();
        try (ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                out.add(new Line(rows.getString(1), rows.getString(2), rows.getInt(3), rows.getInt(4), rows.getInt(5)));
            }
        }
        return out;
    }

    // ---- names ----

    /** Which of these players have a name that was checked since {@code since}. */
    Set<String> namedSince(Collection<String> players, long since) throws SQLException {
        Set<String> found = new HashSet<>();
        if (players.isEmpty()) {
            return found;
        }
        String marks = String.join(", ", java.util.Collections.nCopies(players.size(), "?"));
        try (Connection connection = connections.open(); PreparedStatement query = connection.prepareStatement(
                "SELECT player FROM loka_players WHERE checked_at >= ? AND player IN (" + marks + ")")) {
            query.setLong(1, since);
            int at = 2;
            for (String player : players) {
                query.setString(at++, player);
            }
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    found.add(rows.getString(1));
                }
            }
        }
        return found;
    }

    void name(String player, String name, long now) throws SQLException {
        try (Connection connection = connections.open(); PreparedStatement put = connection.prepareStatement(
                "INSERT INTO loka_players (player, name, checked_at) VALUES (?, ?, ?)"
                        + " ON DUPLICATE KEY UPDATE name = VALUES(name), checked_at = VALUES(checked_at)")) {
            put.setString(1, player);
            put.setString(2, name);
            put.setLong(3, now);
            put.executeUpdate();
        }
    }

    // ---- the ranked ladder ----

    /** Everybody who has fought since a month, with their ladder record as last read. */
    List<RankedCollector.Known> rankedPlayers(String sinceMonth) throws SQLException {
        String sql = "SELECT f.player, n.name, f.last_month, r.ladder_rank, r.wins, r.losses, r.checked_at"
                + " FROM (SELECT player, MAX(month_key) AS last_month FROM loka_kills WHERE month_key >= ? GROUP BY player) f"
                + " LEFT JOIN loka_players n ON n.player = f.player LEFT JOIN loka_ranked r ON r.player = f.player";
        List<RankedCollector.Known> out = new ArrayList<>();
        try (Connection connection = connections.open(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setString(1, sinceMonth);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    out.add(new RankedCollector.Known(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                            rows.getInt(5), rows.getInt(6), rows.getLong(7)));
                }
            }
        }
        return out;
    }

    /** Keeps a player's ladder record, and their name with it; {@code null} for one Loka does not know. */
    void ranked(String player, RankedCollector.Record record, long now) throws SQLException {
        try (Connection connection = connections.open(); PreparedStatement put = connection.prepareStatement(
                "INSERT INTO loka_ranked (player, ladder_rank, wins, losses, checked_at) VALUES (?, ?, ?, ?, ?)"
                        + " ON DUPLICATE KEY UPDATE ladder_rank = VALUES(ladder_rank), wins = VALUES(wins),"
                        + " losses = VALUES(losses), checked_at = VALUES(checked_at)")) {
            String rank = record == null || record.rank() == null || record.rank().length() > 24 ? null : record.rank();
            put.setString(1, player);
            put.setString(2, rank);
            put.setInt(3, record == null ? 0 : record.wins());
            put.setInt(4, record == null ? 0 : record.losses());
            put.setLong(5, now);
            put.executeUpdate();
        }
        if (record != null && record.name() != null && !record.name().isBlank() && record.name().length() <= 32) {
            name(player, record.name(), now);
        }
    }

    // ---- progress ----

    Map<String, Long> progress() throws SQLException {
        Map<String, Long> out = new HashMap<>();
        try (Connection connection = connections.open(); Statement query = connection.createStatement();
             ResultSet rows = query.executeQuery("SELECT name, amount FROM loka_progress")) {
            while (rows.next()) {
                out.put(rows.getString(1), rows.getLong(2));
            }
        }
        return out;
    }

    void progress(Map<String, Long> values) throws SQLException {
        try (Connection connection = connections.open(); PreparedStatement put = connection.prepareStatement(
                "INSERT INTO loka_progress (name, amount) VALUES (?, ?) ON DUPLICATE KEY UPDATE amount = VALUES(amount)")) {
            for (Map.Entry<String, Long> entry : values.entrySet()) {
                put.setString(1, entry.getKey());
                put.setLong(2, entry.getValue());
                put.addBatch();
            }
            put.executeBatch();
        }
    }

    // ---- plumbing ----

    private interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private <T> T inOneGo(Work<T> work) throws SQLException {
        try (Connection connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }
}
