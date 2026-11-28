package net.xlebupaksa.backutils.effect;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.xlebupaksa.backutils.compat.SableSubLevels;
import net.xlebupaksa.backutils.data.EffectPlacement;
import net.xlebupaksa.backutils.data.PlacedEffect;
import net.xlebupaksa.backutils.item.EffectAttachment;
import net.xlebupaksa.backutils.item.EffectToolPlacement;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The blank item-display an accurate placement hangs off, which the server owns.
 *
 * <p>The spec asks for one in as many words — "for this purpose creates a blank item-display that
 * the effect is then attached to" — and it has to be a real entity in the world rather than
 * something this mod makes on each client that hears about the effect:
 *
 * <ul>
 *   <li>a display made on one client is that client's alone, so two players watching the same effect
 *       would be watching it hang off two different things;
 *   <li>it would not survive a reload, and an accurate effect is stored to be put back afterwards;
 *   <li>and it could not be found, selected or moved by anything else — an operator who wants a prop
 *       at that spot, for roleplay or for a tool like Axiom, needs an entity the world has.
 * </ul>
 *
 * <p>The display carries no item and no model of its own: it is a place for the effect to be and
 * nothing else, and an empty one renders nothing while still being an entity that exists, is
 * tracked, and can be picked up by anything that looks for entities.
 *
 * <p>The row remembers the display by {@link UUID} rather than by entity id, because an id is handed
 * out per session and means nothing after a restart; a display is found again by asking the level
 * for its UUID.
 */
public final class EffectAnchor {

    /**
     * Where each display was last seen, by identity.
     *
     * <p>What this is for: a display is not nailed to the place its row was written at. It is an
     * entity, anything that moves entities can move it, and the operator who placed the effect is the
     * one most likely to — so "where is this display" is a question whose answer changes, and the
     * row's own coordinates are only the answer it had at the start. Looking where it was last seen is
     * what stops a moved display growing a second one beside it every time its ground is reloaded.
     *
     * <p>Kept in memory rather than written down, which is a deliberate limit: it is this session's
     * knowledge, and a restart begins again from the row — where a replacement is made only if the
     * display really is gone. Held by identity, dropped when a display is taken away, and cleared when
     * the server stops.
     */
    private static final Map<String, Vec3> SEEN = new HashMap<>();

    private EffectAnchor() {}

    /**
     * Puts a blank display at a point and returns its identity.
     *
     * <p>The position is set before the entity is added to the level, and its previous position is
     * set with it. An entity is drawn between where it was last tick and where it is now, and one
     * added with no previous position is drawn between the world's origin and its own place — which
     * for an effect attached to it is a single frame of the effect flying in from nowhere. Setting
     * both is what stops that frame being drawn at all.
     *
     * @return the new display's UUID, or null when the level could not make one
     */
    public static UUID place(ServerLevel level, double x, double y, double z) {
        return place(level, x, y, z, 0.0F, 0.0F);
    }

    /**
     * {@return a blank display at a point, facing the way the placement was aimed}
     *
     * <p>The rotation matters for an accurate effect with auto-rotation: Photon turns the effect by
     * the anchor entity's own facing, and a display created with no rotation would have every
     * auto-rotation option resolve to the same fixed angle.
     */
    public static UUID place(ServerLevel level, double x, double y, double z, float yaw,
                             float pitch) {
        Display.ItemDisplay display = EntityType.ITEM_DISPLAY.create(level);
        if (display == null) return null;

        display.setPos(x, y, z);
        display.setYRot(yaw);
        display.setXRot(pitch);
        display.setOldPosAndRot();
        // Nothing else in the world should be able to move it: an anchor is a place, and an anchor
        // that drifted would take every effect attached to it along with it.
        display.setNoGravity(true);
        display.setInvulnerable(true);
        level.addFreshEntity(display);
        return display.getUUID();
    }

    /**
     * {@return the display a stored effect hangs off}, or null when this level has not got it
     *
     * <p>Looking is also what remembers: a display that has been found is one whose position is worth
     * knowing, and every caller that can see one is a caller that can say where it is — see
     * {@link #ensure}, which is the one that has to look in the right place.
     */
    public static Entity find(ServerLevel level, String uuid) {
        UUID id = parse(uuid);
        if (id == null) return null;
        Entity found = level.getEntity(id);
        if (found != null) SEEN.put(id.toString(), found.position());
        return found;
    }

    /**
     * {@return the display a stored effect hangs off, loading the ground it stands on to be sure}
     *
     * <p><b>A lookup by identity only answers for what is loaded.</b> An entity in a chunk nobody has
     * loaded is not in the level's entity list at all, so asking for it answers nothing — and taking a
     * display away turns that nothing into damage: an expired effect whose display cannot be reached
     * leaves the display standing in the world for the chunk to bring back.
     *
     * <p>So ground is loaded before the answer is believed, and it is the ground the display was last
     * seen on rather than the row's own coordinates: a display that has been moved is where it was
     * moved to, and loading the place it used to be would answer nothing about it. It is the one cost
     * this class has, paid only when a display is actually taken away.
     */
    public static Entity reach(ServerLevel level, String uuid, double x, double y, double z) {
        Entity found = find(level, uuid);
        if (found != null) return found;

        Vec3 seen = lastSeen(uuid);
        level.getChunkAt(seen != null
                ? BlockPos.containing(seen.x, seen.y, seen.z)
                : BlockPos.containing(x, y, z));
        return find(level, uuid);
    }

    /**
     * Takes a display away, with any effect still attached to it.
     *
     * <p>Asked for by identity rather than by the entity, because the caller has a row and not an
     * entity. This is the half of the timed sweep that has to be right: a row that is deleted while
     * its display cannot be reached leaves the display in the world with nothing left to say it
     * should not be there, and it comes back the next time that chunk is loaded.
     */
    public static void remove(ServerLevel level, String uuid, double x, double y, double z) {
        Entity display = reach(level, uuid, x, y, z);
        if (display != null) display.discard();
        // What was remembered about it is worthless once it is gone, and keeping it would answer a
        // later question about this identity with a position nothing stands at.
        forget(uuid);
    }

    /**
     * {@return the display an effect hangs off, putting a new one there when the old one has gone}
     *
     * <p>A display is an entity, so it is gone after a restart and can be removed by anything that
     * removes entities — and an accurate effect with no display has nothing to be attached to. This is
     * how a stored effect is put back after a restart: the same display when it is still there, and a
     * new one standing where the effect is when it is not.
     *
     * <p><b>A lookup that finds nothing is not the same as a display that has gone</b>, and believing
     * otherwise cost two bugs of one kind. The first: a chunk's entities are added to the level a tick
     * or more <em>after</em> the chunk itself is loaded — read out of
     * {@code PersistentEntitySectionManager}, which queues the entities of a chunk that has become
     * visible and adds them in the next {@code processPendingLoads} — so a lookup running while the
     * ground is arriving answers nothing about a display that is on its way, and a display made there
     * was a second one inside the first, once per unload and load. The second: a display can be
     * <em>moved</em>, and the row still holds where the effect was aimed, so a display an operator has
     * taken elsewhere is neither at the coordinates a lookup uses nor at the ones a replacement would
     * be made at.
     *
     * <p>Two things are therefore asked before one is made. The ground it should be standing on has to
     * have its entities in the level — {@code areEntitiesLoaded}, which is the game's own answer to
     * exactly that question — and the place looked in is where the display was <b>last seen</b> rather
     * than where the row was written, because a display that has been moved is where it was moved to.
     * What is left after both is a display whose own ground is populated and which is not in it: that
     * is one that has gone, and its replacement stands where it did.
     *
     * <p>A move made while this server is running is followed, and one made before it is not: after a
     * restart the row's own coordinates are all there is, and a replacement is made there. Nothing is
     * lost by that — a row naming a display that is really gone is exactly the case this is for.
     *
     * <p>The new identity is written back to the row by the caller, which is the side that has one: an
     * anchor nobody wrote down is an anchor the next restart looks for again, and every restart would
     * leave another display standing in the world.
     *
     * @param level the level the effect is in, which is the one its row names
     * @param uuid  the identity the row remembers, which may name nothing
     * @param x     where the effect is, for a display that has to be made again
     * @return the entity to attach to, or null when there is nothing to attach to yet
     */
    public static Entity ensure(ServerLevel level, String uuid, double x, double y, double z) {
        return ensure(level, uuid, x, y, z, 0.0F, 0.0F);
    }

    /** {@return the display an effect hangs off, making one with the placement's facing if needed} */
    public static Entity ensure(ServerLevel level, String uuid, double x, double y, double z,
                                float yaw, float pitch) {
        Entity existing = find(level, uuid);
        if (existing != null) {
            // A display made before accurate anchors carried a facing has no yaw or pitch, and an
            // entity that has been moved may have been turned; the placement's own aim is the one
            // the auto-rotation is computed from.
            existing.setYRot(yaw);
            existing.setXRot(pitch);
            existing.setOldPosAndRot();
            return existing;
        }

        Vec3 want = lastSeen(uuid);
        if (want == null) want = new Vec3(x, y, z);

        // Asked of the ground the display should be standing on, before anything is concluded from not
        // finding it: a chunk whose entities are not in the level yet answers nothing, and nothing is
        // what is returned. The effect is not lost by that — it arrives with the display, which is
        // tracked the moment it exists and re-sent then.
        if (!level.areEntitiesLoaded(new ChunkPos(BlockPos.containing(want.x, want.y, want.z))
                .toLong())) {
            return null;
        }

        UUID placed = place(level, want.x, want.y, want.z, yaw, pitch);
        return placed == null ? null : find(level, placed.toString());
    }

    /** {@return where a display was last seen}, or null when this session has not seen it */
    private static Vec3 lastSeen(String uuid) {
        UUID id = parse(uuid);
        return id == null ? null : SEEN.get(id.toString());
    }

    /** Drops what is remembered about one display, which taking it away makes worthless. */
    private static void forget(String uuid) {
        UUID id = parse(uuid);
        if (id != null) SEEN.remove(id.toString());
    }

    /** Drops everything remembered, which a server that is stopping requires. */
    public static void clear() {
        SEEN.clear();
    }

    /**
     * {@return the level a stored effect's anchor should be in}, or null when it is not loaded
     *
     * <p>An effect is stored with the dimension it was placed in, and a dimension that is not loaded
     * has no level to put a display into: this is the answer for both a world that has never had
     * that dimension and one whose chunks are not loaded yet, and either way there is nothing to do
     * rather than something to get wrong.
     */
    public static ServerLevel levelOf(MinecraftServer server, String dimension) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(dimension)) return level;
        }
        return null;
    }

    /**
     * {@return where a stored effect is now, which is where the display it hangs off is}
     *
     * <p>A row records the point an accurate effect was aimed at, and that is where the effect
     * <em>was</em>: the blank display the server put there is an entity anything in the world may
     * move — a prop set up for roleplay, a tool like Axiom, a command — and the effect follows it,
     * because the library re-reads the entity's own position every frame. So "where is this effect"
     * is a question whose answer is not the one the row holds, and every caller that cares asks it
     * here rather than reading the coordinates out of the row: the delete tool, which removes by
     * place, the replay, which sends what a player can see, and the ending a client reports, which is
     * bounded by how near the reporter is.
     *
     * <p>The point is the library's own sum, read through {@link EffectAttachment#at}: the display's
     * eye plus the offset the effect was attached with. An item display is an entity of no size, so
     * its eye is its position — asked for as the eye because that is the accessor the effect is placed
     * through, rather than because the two agree here.
     *
     * <p>A row that names no display answers with the point it holds, and so does one whose display
     * this server cannot see: the row is then the only thing that knows where the effect was asked
     * for, which is a better answer than a point nobody can check. <b>Loaded entities only</b>, as
     * {@link #find} is: a caller asking about a place the player is looking at is asking about ground
     * that is loaded, and a display that is not loaded cannot be standing in it.
     *
     * @return the point the effect is at, or null when the row names no place at all
     */
    public static EffectToolPlacement.Point whereIs(ServerLevel level, PlacedEffect effect) {
        EffectPlacement where = effect.placement();
        if (where == null) return null;

        // A row on a sub-level is not anywhere in the world until its hull is: its coordinates are the
        // hull's own, and the world point is that pose applied to them. A hull this server has not got
        // answers null, which every caller already reads as "nothing to do about this row yet" — and
        // is also what keeps the distance below from being the distance to a plot.
        if (where.onSubLevel()) {
            SubLevelAccess subLevel = SableSubLevels.named(level, where.subLevel(),
                    where.centreX(), where.centreY(), where.centreZ());
            if (subLevel == null) return null;
            EffectToolPlacement.Point local = EffectAttachment.of(effect.config(), where).at();
            Vec3 world = SableSubLevels.worldPoint(subLevel, 0.0F, local.x(), local.y(), local.z());
            return new EffectToolPlacement.Point(world.x, world.y, world.z);
        }

        EffectToolPlacement.Point planned =
                new EffectToolPlacement.Point(where.centreX(), where.centreY(), where.centreZ());
        if (effect.anchorUuid() == null || effect.anchorUuid().isBlank()) return planned;

        Entity display = find(level, effect.anchorUuid());
        if (display == null) return planned;

        Vec3 eye = display.getEyePosition();
        return EffectAttachment.of(effect.config(), where).at(eye.x, eye.y, eye.z);
    }

    /**
     * {@return the identity a stored string names}, or null when it names none
     *
     * <p>Deliberately the one reading of a stored identity, and deliberately forgiving: the text comes
     * back from a database that outlives any one build of this mod, so a row it cannot read is a row to
     * skip rather than one to fail on. The replay reads rows by identity too and asks here, so that a
     * malformed one is left behind on its own instead of ending the pass over the rows around it.
     */
    static UUID parse(String uuid) {
        if (uuid == null || uuid.isBlank()) return null;
        try {
            return UUID.fromString(uuid.trim());
        } catch (IllegalArgumentException notAnIdentity) {
            return null;
        }
    }
}
