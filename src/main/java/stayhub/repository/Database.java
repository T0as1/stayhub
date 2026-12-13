package stayhub.repository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Access to the SQLite database. Every write transaction starts with BEGIN IMMEDIATE, which takes the
 * database write lock at once. Two booking transactions therefore never interleave, which is how the
 * system guarantees that only one of two simultaneous requests for the last room succeeds (CON-1, CON-2).
 */
public class Database {
    private final String url;

    public Database(String url) { this.url = url; }

    public static Database file(Path path) { return new Database("jdbc:sqlite:" + path.toAbsolutePath()); }

    /** Opens a connection with foreign keys on and a 10-second wait for the write lock. */
    public Connection open() {
        try {
            Connection c = DriverManager.getConnection(url);
            try (Statement s = c.createStatement()) {
                s.execute("PRAGMA foreign_keys = ON");
                s.execute("PRAGMA busy_timeout = 10000");
            }
            return c;
        } catch (SQLException e) { throw new DataAccessException("Cannot open the database " + url, e); }
    }

    /** Runs a read-only action on a fresh connection. */
    public <T> T query(SqlFunction<Connection, T> work) {
        try (Connection c = open()) {
            return work.apply(c);
        } catch (SQLException e) { throw new DataAccessException("Query failed", e); }
    }

    /** Runs an action as one atomic write transaction (BEGIN IMMEDIATE ... COMMIT, ROLLBACK on any failure). */
    public <T> T inTransaction(SqlFunction<Connection, T> work) {
        try (Connection c = open(); Statement s = c.createStatement()) {
            s.execute("BEGIN IMMEDIATE");
            try {
                T result = work.apply(c);
                s.execute("COMMIT");
                return result;
            } catch (SQLException | RuntimeException e) {
                try { s.execute("ROLLBACK"); } catch (SQLException ignored) { /* nothing to roll back */ }
                throw e;
            }
        } catch (SQLException e) { throw new DataAccessException("Transaction failed", e); }
    }

    /** Executes a SQL script stored on the class path, for example schema.sql. */
    public void runScript(String resource) {
        try (InputStream in = Database.class.getResourceAsStream("/" + resource)) {
            if (in == null) throw new IOException("Resource not found: " + resource);
            String script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection c = open(); Statement s = c.createStatement()) {
                for (String statement : script.split(";\\s*(\\r?\\n|$)")) {
                    String sql = statement.replaceAll("(?m)^\\s*--.*$", "").trim();
                    if (!sql.isEmpty()) s.execute(sql);
                }
            }
        } catch (IOException | SQLException e) { throw new DataAccessException("Cannot run " + resource, e); }
    }

    /** Creates the tables (and optionally the demo data) when they do not exist yet. */
    public void initialize(boolean withDemoData) {
        try (Connection c = open(); Statement s = c.createStatement()) { s.execute("PRAGMA journal_mode = WAL"); }
        catch (SQLException e) { /* WAL is an optimisation only */ }
        runScript("schema.sql");
        if (withDemoData) runScript("seed.sql");
    }
}
