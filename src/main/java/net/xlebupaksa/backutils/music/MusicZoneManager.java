package net.xlebupaksa.backutils.music;

import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.xlebupaksa.backutils.BackUtils;
import net.xlebupaksa.backutils.Diag;
import net.xlebupaksa.backutils.compat.SableSubLevels;
import net.xlebupaksa.backutils.data.MusicZone;
import net.xlebupaksa.backutils.data.MusicZoneData;
import net.xlebupaksa.backutils.network.ZoneMusicNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps track of which players are inside which music zones. Detection is server-side and
 * authoritative, and only transitions are sent, so a long stay in a zone costs no traffic. Zones are
 * anonymous, so nothing here is addressed by name.
 */
public final class MusicZoneManager {

    /** Which zones each online player is currently inside. */
    private static final Map<UUID, Set<Long>> INSIDE = new HashMap<>();

    private MusicZoneManager() {}

    /** Tests every player against every zone and sends the differences, on a slow schedule: half a
     * second of latency is not noticeable under a fade, and the cost stays off the tick loop. */
    public static void sweep(MinecraftServer server) {
        MusicZoneData zones = zones();
        if (zones == null) return;

        long now = System.currentTimeMillis();

        // Zones that have run out of time stop their music and disappear.
        for (MusicZone zone : zones.expired(now)) {
            stopForEveryone(server, zone.id());
            zones.delete(zone.id());
        }

        List<MusicZone> live = zones.all();
        // One pose lookup and one centre transform per sub-level zone per sweep, not one per player:
        // every player in that dimension needs the same current centre.
        Map<String, SubLevelAccess> subLevels = new HashMap<>();
        Map<Long, Vec3> centres = new HashMap<>();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Set<Long> was = INSIDE.computeIfAbsent(player.getUUID(), key -> new HashSet<>());
            Set<Long> isNow = new HashSet<>();

            for (MusicZone zone : live) {
                if (contains(player, zone, subLevels, centres)) isNow.add(zone.id());
            }

            for (MusicZone zone : live) {
                if (isNow.contains(zone.id()) && !was.contains(zone.id())) {
                    ZoneMusicNetwork.sendPlay(player, zone);
                    Diag.log("zone music: server sent play zone={} sound={} to {}",
                            zone.id(), zone.sound(), player.getName().getString());
                }
            }
            for (Long zoneId : was) {
                if (!isNow.contains(zoneId)) {
                    ZoneMusicNetwork.sendStop(player, zoneId);
                    Diag.log("zone music: server sent stop zone={} to {}",
                            zoneId, player.getName().getString());
                }
            }

            was.clear();
            was.addAll(isNow);
        }
    }

    // ------------------------------------------------------------------
    // Creating
    // ------------------------------------------------------------------

    /** Adds a spherical zone centred on the given position, following a sub-level when there is one. */
    public static MusicZone addRadius(ServerPlayer source, double radius, String sound,
                                      String channel, float volume, float pitch,
                                      long expiresAtMillis) {
        MusicZoneData zones = zones();
        if (zones == null) return null;

        String dimension = source.level().dimension().location().toString();
        SubLevelAccess subLevel = SableSubLevels.tracking(source);
        if (subLevel != null && subLevel.getUniqueId() != null) {
            Vec3 local = SableSubLevels.localPoint(subLevel,
                    new Vec3(source.getX(), source.getY(), source.getZ()));
            if (local != null) {
                return zones.add(dimension, true, local.x, local.y, local.z, 0, 0, 0,
                        radius, sound, channel, volume, pitch, expiresAtMillis,
                        subLevel.getUniqueId().toString());
            }
        }

        return zones.add(dimension, true,
                source.getX(), source.getY(), source.getZ(),
                0, 0, 0,
                radius, sound, channel, volume, pitch, expiresAtMillis);
    }

    /** Adds a box zone between two corners. */
    public static MusicZone addBox(ServerPlayer source, double x1, double y1, double z1,
                                   double x2, double y2, double z2, String sound,
                                   String channel, float volume, float pitch,
                                   long expiresAtMillis) {
        MusicZoneData zones = zones();
        if (zones == null) return null;

        return zones.add(
                source.level().dimension().location().toString(), false,
                x1, y1, z1, x2, y2, z2,
                0, sound, channel, volume, pitch, expiresAtMillis);
    }

    // ------------------------------------------------------------------
    // Removing
    // ------------------------------------------------------------------

    /** Removes one zone by its id, or returns null when no zone has that id. There is deliberately
     * no "stop everything": one mistyped command would silence a whole server's ambience. */
    public static MusicZone stopById(MinecraftServer server, long zoneId) {
        MusicZoneData zones = zones();
        if (zones == null) return null;

        MusicZone target = null;
        for (MusicZone zone : zones.all()) {
            if (zone.id() == zoneId) {
                target = zone;
                break;
            }
        }
        if (target == null) return null;

        zones.delete(zoneId);
        // Sent to everyone rather than only to whoever is standing inside: a client not holding
        // this loop ignores the stop, and a player who entered between the sweep and now cannot be
        // left with a loop that is never stopped.
        if (server != null) stopForEveryone(server, zoneId);
        forgetEverywhere(zoneId);
        return target;
    }

    /** {@return the zones this player is standing in, which were removed}, all of them when zones
     * overlap, since "the zone the player is standing in" has no single answer. */
    public static List<MusicZone> stopContaining(ServerPlayer player) {
        MusicZoneData zones = zones();
        if (zones == null) return List.of();

        Map<String, SubLevelAccess> subLevels = new HashMap<>();
        Map<Long, Vec3> centres = new HashMap<>();
        List<MusicZone> removed = new ArrayList<>();
        for (MusicZone zone : zones.all()) {
            if (contains(player, zone, subLevels, centres)) {
                zones.delete(zone.id());
                if (player.getServer() != null) stopForEveryone(player.getServer(), zone.id());
                forgetEverywhere(zone.id());
                removed.add(zone);
            }
        }
        return removed;
    }

    /** {@return true when the player is inside this zone at this moment} */
    private static boolean contains(ServerPlayer player, MusicZone zone,
                                    Map<String, SubLevelAccess> subLevels,
                                    Map<Long, Vec3> centres) {
        String dimension = player.level().dimension().location().toString();
        if (!dimension.equals(zone.dimension())) return false;

        if (!zone.onSubLevel()) {
            return zone.contains(dimension, player.getX(), player.getY(), player.getZ());
        }

        SubLevelAccess subLevel = subLevels.computeIfAbsent(zone.subLevel(),
                id -> SableSubLevels.named(player.level(), id, zone.x1(), zone.y1(), zone.z1()));
        if (subLevel == null) return false;

        // The stored point is in the hull's space, so it is moved to the world each sweep. Radius
        // stays in world blocks: a twenty-block zone is twenty blocks around the hull, whatever its
        // scale or heading.
        Vec3 centre = centres.get(zone.id());
        if (centre == null) {
            centre = SableSubLevels.worldPoint(subLevel, 0.0F,
                    zone.x1(), zone.y1(), zone.z1());
            centres.put(zone.id(), centre);
        }
        double dx = player.getX() - centre.x;
        double dy = player.getY() - centre.y;
        double dz = player.getZ() - centre.z;
        return dx * dx + dy * dy + dz * dz <= zone.radiusValue() * zone.radiusValue();
    }

    /** {@return every zone, for the list command} */
    public static List<MusicZone> all() {
        MusicZoneData zones = zones();
        return zones == null ? List.of() : zones.all();
    }

    /** Drops a player's record, so they are treated as fresh on their next login. */
    public static void forget(UUID playerId) {
        INSIDE.remove(playerId);
    }

    public static void clear() {
        INSIDE.clear();
    }

    private static void stopForEveryone(MinecraftServer server, long zoneId) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ZoneMusicNetwork.sendStop(player, zoneId);
        }
        forgetEverywhere(zoneId);
    }

    /** Removes a zone id from every player's record, so nobody is left holding a dead loop. */
    private static void forgetEverywhere(long zoneId) {
        for (Set<Long> held : INSIDE.values()) {
            held.remove(zoneId);
        }
    }

    private static MusicZoneData zones() {
        var data = BackUtils.data();
        return data == null ? null : data.musicZones();
    }
}
