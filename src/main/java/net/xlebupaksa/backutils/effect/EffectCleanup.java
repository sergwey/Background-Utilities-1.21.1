package net.xlebupaksa.backutils.effect;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.xlebupaksa.backutils.BackUtils;
import net.xlebupaksa.backutils.data.DbGuard;
import net.xlebupaksa.backutils.data.EffectData;
import net.xlebupaksa.backutils.data.PlacedEffect;
import net.xlebupaksa.backutils.network.EffectToolNetwork;

import java.util.List;

/**
 * Takes away a placed effect when the entity it hangs off is gone for good.
 *
 * <p>A placement is tied to an entity in two of its modes: an entity-mode effect sits on the mob it
 * was aimed at, and an accurate one hangs off the blank display the server put in the world for it.
 * Neither outlives that entity — the spec's lifetime is how long the effect lasts, and the entity is
 * what the effect is on. A mob that is killed or removed, or a display that is deleted (by an
 * operator, a command, or a tool like Axiom), is the effect's end as much as its timer is.
 *
 * <p>Without this the row simply stayed: the replay skips a row whose entity it cannot find, so the
 * effect went quiet for the session — and then the next time the ground was watched again, the
 * replay saw a display that was no longer there and made a new one where the effect had last been,
 * so a deleted entity's effect came back at its last place after a relogin. For the same reason the
 * replay no longer puts a display back: a missing display on loaded ground is an entity that is
 * gone, and the effect is forgotten instead.
 *
 * <p>Only a removal that ends the entity counts. An entity that leaves the level to be saved with
 * its chunk, or leaves with a logging-out player, or changes dimension, is not gone: those are
 * {@code UNLOADED_TO_CHUNK}, {@code UNLOADED_WITH_PLAYER} and {@code CHANGED_DIMENSION}, and the
 * effect must wait for it. {@code KILLED} and {@code DISCARDED} are the two reasons that destroy the
 * entity, and those are the ones acted on.
 */
public class EffectCleanup {

    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public void onLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        MinecraftServer server = level.getServer();
        if (server == null || BackUtils.data() == null) return;

        Entity entity = event.getEntity();
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.DISCARDED) return;
        // The database work is guarded the way the sweep's is: a row that cannot be read is a line
        // in the log, not a dead server on the tick that removed an entity.
        DbGuard.tick("the effect cleanup", () -> forgetAttachedTo(server, level, entity.getUUID().toString()));
    }

    /** Removes every effect the entity hangs off, in either mode's column. */
    private static void forgetAttachedTo(MinecraftServer server, ServerLevel level, String uuid) {
        EffectData store = BackUtils.data().effects();
        if (store == null) return;
        String dimension = level.dimension().location().toString();
        // Read into a list first: forget() walks the table itself and removes rows as it goes.
        List<PlacedEffect> attached = store.attachedTo(dimension, uuid);
        for (PlacedEffect effect : attached) {
            if (effect.placement() == null || !effect.placement().dimension().equals(dimension)) continue;
            if (uuid.equals(effect.targetUuid()) || uuid.equals(effect.anchorUuid())) {
                EffectToolNetwork.forget(server, store, effect.id());
            }
        }
    }
}
