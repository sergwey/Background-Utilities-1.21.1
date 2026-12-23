package net.xlebupaksa.backutils.item;

import net.minecraft.commands.CommandResultCallback;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.xlebupaksa.backutils.BackUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs an item's behaviour commands on the server.
 *
 * <p>All three triggers execute on the server as the player who owns the action, not as the server
 * console: the command source is the player's own, so its entity, position and rotation are what
 * the command sees. The source is lifted to operator permission because the commands were written
 * by an operator in the item editor; this is what lets an ordinary player use an item that an
 * operator configured without every command failing on its own permissions.
 *
 * <p>The attack and use triggers store their ready-at game time in the stack's own custom data,
 * separately for attack and use. That is deliberately not vanilla's item cooldown: vanilla keys the
 * hotbar cooldown by item type, which put every copy of a sword on cooldown. The trade-off is that
 * there is no vanilla cooldown overlay on the hotbar slot. Eating has no cooldown, as requested.
 */
public final class ItemBehaviourEvents {

    /**
     * The last tick each player's use trigger ran.
     *
     * <p>Holding right-click sends an item-use packet every tick. A trigger with a zero cooldown
     * would otherwise run every tick for one held button, so the same tick and the one after are
     * treated as the same use.
     */
    private static final Map<UUID, Long> LAST_USE_TICK = new HashMap<>();

    /**
     * When each player began the use that is currently running.
     *
     * <p>An item with a use duration can fire Start again and again if something restarts the use
     * (for example a command that stops it). The real Stop/Finish events clear this; the timeout is
     * only a recovery path for a use that never reports one.
     */
    private static final Map<UUID, Long> USE_STARTED = new HashMap<>();
    private static final long USE_START_RECOVERY_TICKS = 200L;

    /**
     * Behaviour commands are configured by an operator in the item editor, so they run with
     * operator permission even when the player holding the item is not an operator. The source is
     * still that player's own: their entity, position and rotation are what the command sees. This
     * is what lets an item be handed to an ordinary player without every trigger failing on
     * permission.
     */
    private static final int BEHAVIOUR_PERMISSION = 4;

    /** How much of a command list the console record quotes. */
    private static final int MAX_LOGGED_TEXT = 400;

    private ItemBehaviourEvents() {}

    /**
     * Forgets a leaving player's latches.
     *
     * <p>Both maps are keyed by player and hold one entry per account that has used a trigger this
     * session; nothing in the game removes them at a disconnect because nothing there needs to — a
     * new player gets a new UUID — so a server that runs for weeks would keep a row for every account
     * that ever swung a behaviour item. The two timestamps are worthless once the player is gone.
     */
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LAST_USE_TICK.remove(id);
        USE_STARTED.remove(id);
    }

    public static void onAttack(AttackEntityEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = player.getMainHandItem();
        run(player, stack, ItemBehaviour.from(stack).attack, true, "attack", event.getTarget());
    }

    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (event.isCanceled()) return;
        if (event.getEntity().level().isClientSide()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = event.getItemStack();
        // A block item's use is its placement, which is handled by onPlace. Running both would
        // execute the same trigger twice for one block.
        if (stack.getItem() instanceof BlockItem) return;
        // An item with a use duration sends a RightClickItem every tick while the button is held.
        // Start handles those once, when the use actually begins.
        if (stack.getUseDuration(player) > 0) return;
        long now = player.level().getGameTime();
        Long last = LAST_USE_TICK.get(player.getUUID());
        if (last != null && now - last < 2) return;
        LAST_USE_TICK.put(player.getUUID(), now);
        run(player, stack, ItemBehaviour.from(stack).use, true, "use", null);
    }

    public static void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.level().isClientSide()) return;
        ItemStack stack = event.getItem();
        if (stack.getItem() instanceof BlockItem) return;
        long now = player.level().getGameTime();
        Long started = USE_STARTED.get(player.getUUID());
        if (started != null && now - started < USE_START_RECOVERY_TICKS) return;
        USE_STARTED.put(player.getUUID(), now);
        run(player, stack, ItemBehaviour.from(stack).use, true, "use", null);
    }

    /** A use that stopped is free to start again, and its latch goes with it. */
    public static void onUseStop(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            USE_STARTED.remove(player.getUUID());
        }
    }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof BlockItem)) stack = player.getOffhandItem();
        if (!(stack.getItem() instanceof BlockItem)) return;
        run(player, stack, ItemBehaviour.from(stack).use, true, "use", null);
    }

    /**
     * The use trigger for an unplaceable block.
     *
     * <p>Such a block never reaches {@link BlockEvent.EntityPlaceEvent}, because the placement is
     * refused before it. The attempt itself is therefore the use that should run the commands, and
     * the item cooldown still applies.
     */
    public static void onUnplaceableUseAttempt(ServerPlayer player, ItemStack stack) {
        long now = player.level().getGameTime();
        Long last = LAST_USE_TICK.get(player.getUUID());
        if (last != null && now - last < 2) return;
        LAST_USE_TICK.put(player.getUUID(), now);
        run(player, stack, ItemBehaviour.from(stack).use, true, "use", null);
    }

    public static void onEaten(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        USE_STARTED.remove(player.getUUID());
        ItemStack stack = event.getItem();
        // Finish is also fired for things that are used rather than eaten. This trigger is for
        // food, so an item with no food component is left alone.
        if (stack.get(DataComponents.FOOD) == null) return;
        run(player, stack, ItemBehaviour.from(stack).eaten, false, null, null);
    }

    private static void run(ServerPlayer player, ItemStack stack, ItemBehaviour.Trigger trigger,
            boolean useCooldown, String cooldownKey, Entity target) {
        boolean hasCommands = !trigger.commands.isEmpty();
        boolean hasTargetCommands = target != null && !trigger.targetCommands.isEmpty();
        if (!trigger.enabled || (!hasCommands && !hasTargetCommands)) return;
        long now = player.level().getGameTime();
        if (useCooldown && cooldownKey != null && !ItemBehaviour.ready(stack, cooldownKey, now)) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) return;
        // Console only: the server's record of an operator-written command having run with operator
        // permission on somebody else's hand. Not the action log — that log is the players' — and
        // not a chat message, because the whole point is that the table sees nothing of it.
        BackUtils.LOGGER.info("[itembehaviour] {} used {} ({}): {}{}", player.getName().getString(),
                BuiltInRegistries.ITEM.getKey(stack.getItem()), cooldownKey == null ? "eaten" : cooldownKey,
                hasCommands ? lines(trigger.commands) : "",
                hasTargetCommands ? (hasCommands ? "; " : "") + "on the target: " + lines(trigger.targetCommands) : "");
        if (hasCommands) {
            execute(server, behaviourSource(player.createCommandSourceStack()), trigger.commands);
        }
        if (hasTargetCommands && !target.isRemoved()) {
            execute(server, behaviourSource(target.createCommandSourceStack()), trigger.targetCommands);
        }

        if (useCooldown && cooldownKey != null && trigger.cooldownSeconds > 0.0f) {
            int ticks = Math.max(1, Math.round(trigger.cooldownSeconds * 20.0f));
            ItemBehaviour.setCooldown(stack, cooldownKey, now + ticks);
            // The cooldown lives on the stack, so the slot has to be sent again for the client to
            // have the same marker. It is not the vanilla item cooldown, which is per item type.
            player.getInventory().setChanged();
        }
    }

    /**
     * The source an item's commands run under.
     *
     * <p>Operator permission, because the commands were written by an operator in the item editor and
     * an ordinary player using the item must not have every one of them fail on its own permissions.
     * <b>Silent, because the player is not the one who wrote them.</b> A behaviour that is meant to
     * show something says so in its own command ({@code tellraw} to a named target, {@code title} to a
     * named player); the command's own result — "Gave 1 [Diamond] to Dev", the red text of a command
     * that would not parse — belongs to the operator who wrote it and to nobody at the table. So the
     * output is suppressed (which is what stops {@code sendSuccess}, the operator broadcast, and the
     * failure text alike) and the result callback is the empty one.
     */
    private static CommandSourceStack behaviourSource(CommandSourceStack base) {
        return base.withPermission(BEHAVIOUR_PERMISSION)
                .withSuppressedOutput()
                .withCallback(CommandResultCallback.EMPTY);
    }

    /**
     * {@return the commands as one line of the console record}
     *
     * <p>Cut short past {@value #MAX_LOGGED_TEXT} characters: an item may carry thirty-two commands of
     * up to 256 characters, and a record that says what ran does not have to be the whole of it.
     */
    private static String lines(List<String> commands) {
        String joined = String.join(" | ", commands);
        if (joined.length() > MAX_LOGGED_TEXT) joined = joined.substring(0, MAX_LOGGED_TEXT) + "…";
        return commands.size() + " command(s): " + joined;
    }

    private static void execute(MinecraftServer server,
            net.minecraft.commands.CommandSourceStack source, java.util.List<String> commands) {
        for (String raw : commands) {
            String command = raw == null ? "" : raw.trim();
            if (command.isEmpty()) continue;
            if (command.startsWith("/")) command = command.substring(1);
            server.getCommands().performPrefixedCommand(source, command);
        }
    }
}
