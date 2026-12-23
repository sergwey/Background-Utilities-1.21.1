package net.xlebupaksa.backutils.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The base class every database in the mod is built on, exercised against a real SQLite file.
 *
 * <p>What is pinned here is the change that made the database work cheap enough for a tick: one
 * connection per database file, kept between statements, closed on {@link DataManager#close()}, and
 * dropped rather than kept when a statement fails so that one error does not poison every query
 * after it.
 */
class DataManagerTest {

    /** A manager over one column, enough to see the connection being kept. */
    private static final class Tiny extends DataManager {

        Tiny(Path worldPath) {
            super(worldPath, "tiny.db");
        }

        @Override
        public void initDb() {
            update("CREATE TABLE IF NOT EXISTS note (text TEXT NOT NULL)");
        }

        void add(String text) {
            update("INSERT INTO note (text) VALUES (?)", text);
        }

        List<String> all() {
            return query("SELECT text FROM note ORDER BY rowid", rs -> rs.getString("text"));
        }

        int wrongColumnType() {
            return update("INSERT INTO no_such_table VALUES (1)");
        }
    }

    private static Tiny manager(Path world) throws IOException {
        Files.createDirectories(world.resolve("serverconfig").resolve("backutils"));
        Tiny tiny = new Tiny(world);
        tiny.initDb();
        return tiny;
    }

    @Test
    void oneConnectionIsKeptBetweenStatements(@TempDir Path world) throws Exception {
        Tiny tiny = manager(world);
        tiny.add("one");
        tiny.add("two");

        assertEquals(List.of("one", "two"), tiny.all());
        Connection first = tiny.connection();
        Connection second = tiny.connection();
        assertSame(first, second, "the same connection is handed out for the life of the session");
        assertTrue(Files.isRegularFile(
                        world.resolve("serverconfig").resolve("backutils").resolve("tiny.db")),
                "the database lives under serverconfig/backutils in the world directory");
        tiny.close();
    }

    @Test
    void closingDropsTheConnectionAndTheNextStatementOpensANewOne(@TempDir Path world) throws Exception {
        Tiny tiny = manager(world);
        tiny.add("one");
        Connection before = tiny.connection();

        tiny.close();
        tiny.add("two");

        assertNotSame(before, tiny.connection(), "a closed connection is replaced, not reused");
        assertEquals(List.of("one", "two"), tiny.all());
        tiny.close();
    }

    @Test
    void aFailedStatementDropsTheConnectionAndTheNextOneStillWorks(@TempDir Path world) throws Exception {
        Tiny tiny = manager(world);
        tiny.add("one");

        assertThrows(RuntimeException.class, tiny::wrongColumnType);

        // The failure left the manager working rather than keeping a connection it could not use.
        assertEquals(List.of("one"), tiny.all());
        tiny.add("two");
        assertEquals(List.of("one", "two"), tiny.all());
        tiny.close();
    }
}
