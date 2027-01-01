package net.xlebupaksa.backutils.data;

import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.AbstractMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the {@code tab_hidden} table, in {@code tab_hidden.db}: the players whose names are kept out
 * of the player lists, across restarts.
 *
 * <p>Rows are kept in the order the names were hidden ({@code position}), so a listing after a
 * restart reads the way it did before one. The player's name is stored beside the id because the
 * listing names people, and a name is what the operator typed in {@code /tabhide <player>}.
 */
public class TabHiddenData extends DataManager {

    public TabHiddenData(Path worldPath) {
        super(worldPath, "tab_hidden.db");
    }

    @Override
    public void initDb() {
        try (Statement stmt = connection().createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS tab_hidden (" +
                    "player_uuid TEXT PRIMARY KEY, " +
                    "player_name TEXT NOT NULL, " +
                    "position INTEGER NOT NULL" +
                    ");");
        } catch (SQLException e) {
            throw new RuntimeException("Epic SQL connection fail at tab hidden", e);
        }
    }

    /** {@return the hidden players, id to name, in the order they were hidden} */
    public Map<UUID, String> load() {
        Map<UUID, String> out = new LinkedHashMap<>();
        for (Map.Entry<UUID, String> row : query(
                "SELECT player_uuid, player_name FROM tab_hidden ORDER BY position ASC",
                rs -> new AbstractMap.SimpleImmutableEntry<>(
                        UUID.fromString(rs.getString("player_uuid")),
                        rs.getString("player_name")))) {
            out.put(row.getKey(), row.getValue());
        }
        return out;
    }

    /** Records a hidden player, after everything already hidden. */
    public void add(UUID player, String name) {
        long position = query(
                "SELECT COALESCE(MAX(position), 0) + 1 AS next FROM tab_hidden",
                rs -> rs.getLong("next")).stream().findFirst().orElse(1L);
        update(
                "INSERT INTO tab_hidden (player_uuid, player_name, position) VALUES (?, ?, ?) " +
                        "ON CONFLICT(player_uuid) DO UPDATE SET player_name = excluded.player_name",
                player.toString(), name, position);
    }

    /** Keeps a hidden player's name current when the account is renamed. */
    public void rename(UUID player, String name) {
        update("UPDATE tab_hidden SET player_name = ? WHERE player_uuid = ?", name, player.toString());
    }

    /** Takes a player out of the hidden set. */
    public void remove(UUID player) {
        update("DELETE FROM tab_hidden WHERE player_uuid = ?", player.toString());
    }
}
