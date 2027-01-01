package net.xlebupaksa.backutils.moderation;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.xlebupaksa.backutils.BackUtils;
import net.xlebupaksa.backutils.data.BackUtilsData;
import net.xlebupaksa.backutils.data.TabHiddenData;
import net.xlebupaksa.backutils.network.TabHiddenNetwork;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * The players whose name is kept out of the player lists.
 *
 * <p>The lists are drawn on the client from the client's own records of who is online, so what this
 * class does is keep the set and have it sent: {@link TabHiddenNetwork} carries it to every client,
 * and two client mixins leave a hidden player out of the tab list and out of the social interactions
 * screen. Nothing about the player's entry is touched, which is the point — the entry is also what the
 * client builds a player's body from, so removing it would hide somebody from the world and not merely
 * from a list.
 *
 * <p>Kept by identity and written down in {@code tab_hidden.db} ({@link TabHiddenData}), because a
 * hidden name outlives the server as much as it outlives the player's session: a restart used to
 * put every name back, and an operator who hid someone for the evening had to hide them again after
 * every restart. The set in memory is the working copy, read back from that table the first time it
 * is asked for in a server session and forgotten when the server stops, so one world's hidden names
 * never carry over into the next.
 */
public final class TabHidden {

    /** Who is hidden, with the name to answer a listing with, in the order they were hidden. */
    private static final Map<UUID, String> HIDDEN = new LinkedHashMap<>();

    /** Whether the set has been read back from the table for this server session yet. */
    private static boolean loaded;

    /** {@return the store the set is written to, or null when the databases are unavailable} */
    private static TabHiddenData store() {
        BackUtilsData data = BackUtils.data();
        return data == null ? null : data.tabHidden();
    }

    /**
     * Reads the hidden names back from the table, once per server session.
     *
     * <p>Asked of every entry point rather than of server start, because the databases open on
     * {@code ServerStartedEvent} and there is no second moment a login or a command can reach this
     * class before that. A read that fails leaves the set as it stands — empty — and says so in the
     * log: hiding somebody must keep working for this session even when the file cannot be read.
     */
    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        TabHiddenData store = store();
        if (store == null) return;
        try {
            for (Map.Entry<UUID, String> row : store.load().entrySet()) {
                HIDDEN.putIfAbsent(row.getKey(), row.getValue());
            }
        } catch (RuntimeException e) {
            BackUtils.LOGGER.warn("Could not read the hidden tab-list names; they start out empty this session.", e);
        }
    }

    /** {@return true when this player's name is kept out of the player lists} */
    public static boolean hidden(UUID player) {
        ensureLoaded();
        return player != null && HIDDEN.containsKey(player);
    }

    /** {@return the hidden names, in the order they were hidden}, separated by commas */
    public static String names() {
        ensureLoaded();
        StringJoiner out = new StringJoiner(", ");
        for (String name : HIDDEN.values()) out.add(name);
        return out.toString();
    }

    /**
     * Hides a player's name, writes it down, and has every client told.
     *
     * @return {@code false} when the name was already hidden, which is not an event
     */
    public static boolean hide(ServerPlayer player) {
        ensureLoaded();
        String name = player.getName().getString();
        if (HIDDEN.putIfAbsent(player.getUUID(), name) != null) return false;
        TabHiddenData store = store();
        if (store != null) {
            try {
                store.add(player.getUUID(), name);
            } catch (RuntimeException e) {
                BackUtils.LOGGER.warn("Could not save hidden tab-list name '{}'; it is hidden until the server stops.",
                        name, e);
            }
        }
        TabHiddenNetwork.broadcast(player.server, HIDDEN.keySet());
        return true;
    }

    /**
     * Puts a player's name back, here and in the table.
     *
     * @return {@code false} when it was not hidden, which is not an event either
     */
    public static boolean show(ServerPlayer player) {
        ensureLoaded();
        if (HIDDEN.remove(player.getUUID()) == null) return false;
        TabHiddenData store = store();
        if (store != null) {
            try {
                store.remove(player.getUUID());
            } catch (RuntimeException e) {
                BackUtils.LOGGER.warn("Could not remove hidden tab-list name '{}' from the table.",
                        player.getName().getString(), e);
            }
        }
        TabHiddenNetwork.broadcast(player.server, HIDDEN.keySet());
        return true;
    }

    /**
     * Tells a player who has just joined what is hidden.
     *
     * <p>A client starts with an empty set and forgets the last server's when it disconnects, so the
     * one moment the set has to be sent to somebody in particular is the moment they arrive. The name
     * is taken again from the player rather than trusted from the map, because an account renamed
     * while it was hidden would otherwise be listed under a name it no longer has.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ensureLoaded();
        if (hidden(player.getUUID())) {
            String name = player.getName().getString();
            String known = HIDDEN.put(player.getUUID(), name);
            if (known != null && !known.equals(name)) {
                TabHiddenData store = store();
                if (store != null) {
                    try {
                        store.rename(player.getUUID(), name);
                    } catch (RuntimeException e) {
                        BackUtils.LOGGER.warn("Could not update the hidden tab-list name for '{}'.", name, e);
                    }
                }
            }
        }
        TabHiddenNetwork.send(player, List.copyOf(HIDDEN.keySet()));
    }

    /**
     * Forgets the set when the server stops, so that a second world opened in the same game — single
     * player, or a server restarted in place — reads its own table rather than this one's names.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public void onServerStopping(ServerStoppingEvent event) {
        HIDDEN.clear();
        loaded = false;
    }
}

