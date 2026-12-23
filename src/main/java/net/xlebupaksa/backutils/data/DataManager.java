package net.xlebupaksa.backutils.data;

import net.xlebupaksa.backutils.BackUtils;

import java.nio.file.Path;
import java.sql.*;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Base class for the mod's SQLite databases: one file each, with the table that file holds.
 *
 * <p>Every statement runs on the thread that asks for it — the server thread, in every caller this
 * has — and every statement shares <b>one connection per database file</b>. That connection is
 * opened on first use, kept for the life of the session and closed when the server stops.
 *
 * <p>It used to be one connection per statement, opened and closed around each row the game
 * touched: a file open, two PRAGMAs and a file close paid on the tick that asked for it. Nothing
 * about that was wrong so much as expensive, and the cost fell on the tick thread. One connection
 * per file takes the open and the close out of the hot path; what is left per query is the
 * statement alone.
 *
 * <p>Every method that touches the connection is {@code synchronized}. There is only one thread to
 * hold the lock today, so it costs nothing while uncontended, and it is what keeps a second caller —
 * a save from another thread, a test — from sharing the connection mid-statement.
 *
 * <p>A statement that fails drops the connection rather than keeping a broken one: the next call
 * opens a fresh connection, so one {@code SQLITE_BUSY} does not poison every query after it. The
 * exception is still thrown from here; a caller that must survive one — a ticker does — catches it
 * at the call that runs in the tick.
 */
public abstract class DataManager {

    static {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(
                    "SQLite JDBC driver not found on classpath. Add org.xerial:sqlite-jdbc as a jarJar dependency.",
                    e);
        }
    }

    private final String jdbcUrl;

    /** The one connection this manager keeps, or null before the first statement and after close. */
    private Connection connection;

    protected DataManager(Path worldPath, String fileName) {
        Path dbPath = worldPath.resolve("serverconfig").resolve("backutils");
        this.jdbcUrl = "jdbc:sqlite:" + dbPath.resolve(fileName);
    }

    public abstract void initDb();

    /**
     * {@return the connection this manager keeps}, opened on first use and reused after that.
     *
     * <p>The PRAGMAs belong here rather than beside every statement: {@code journal_mode} is stored
     * in the database file itself, and {@code busy_timeout} is a property of the connection — which
     * is now one connection instead of a new one per query. Without the timeout a statement that
     * meets another connection using the same file fails with {@code SQLITE_BUSY} instead of waiting
     * its turn.
     */
    protected synchronized Connection connection() throws SQLException {
        if (connection != null) {
            try {
                if (!connection.isClosed()) return connection;
            } catch (SQLException e) {
                // Cannot even say whether it is open: treated as closed and replaced below.
            }
            discardConnection();
        }

        Connection opened = DriverManager.getConnection(jdbcUrl);
        try (Statement pragma = opened.createStatement()) {
            pragma.execute("PRAGMA journal_mode = WAL");
            pragma.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException e) {
            // Not fatal: the connection still works, just without the concurrency guards.
            BackUtils.LOGGER.warn("Could not apply SQLite pragmas to {}", jdbcUrl, e);
        }
        connection = opened;
        return opened;
    }

    /** Drops the kept connection, if there is one, so that the next call opens a fresh one. */
    private synchronized void discardConnection() {
        if (connection == null) return;
        try {
            connection.close();
        } catch (SQLException e) {
            // Already unusable; a failed close leaves nothing left to repair.
        }
        connection = null;
    }

    /**
     * Closes the kept connection. Called when the server stops, after which the next statement
     * opens one again.
     */
    public synchronized void close() {
        discardConnection();
    }

    protected synchronized <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        try (PreparedStatement ps = connection().prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) out.add(mapper.map(rs));
                return out;
            }
        } catch (SQLException e) {
            discardConnection();
            throw new RuntimeException("Query failed: " + sql, e);
        }
    }

    protected synchronized int update(String sql, Object... params) {
        try (PreparedStatement ps = connection().prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            discardConnection();
            throw new RuntimeException("Update failed: " + sql, e);
        }
    }

    protected synchronized long insertAndGetId(String sql, Object... params) {
        try (PreparedStatement ps = connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1L;
            }
        } catch (SQLException e) {
            discardConnection();
            throw new RuntimeException("Insert failed: " + sql, e);
        }
    }

    /**
     * {@return a count per player, from a query selecting {@code player_name} and {@code total}}
     *
     * <p>Shared by the two profile tables: one row per player rather than one query per player. A row per
     * player <i>name</i>, strictly — one account name stored in two spellings is two rows here — so
     * whoever reads these counts has to add the spellings together rather than take one of them.
     */
    protected Map<String, Integer> counts(String sql) {
        List<Map.Entry<String, Integer>> rows = query(sql, rs ->
                new AbstractMap.SimpleEntry<>(rs.getString("player_name"), rs.getInt("total")));
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> row : rows) totals.put(row.getKey(), row.getValue());
        return totals;
    }

    private void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
    }

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }
}
