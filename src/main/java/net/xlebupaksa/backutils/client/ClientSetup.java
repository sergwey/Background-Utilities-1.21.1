package net.xlebupaksa.backutils.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.xlebupaksa.backutils.clientchest.ChestCommand;
import net.xlebupaksa.backutils.clientchest.ChestCreativeButton;
import net.xlebupaksa.backutils.item.HiddenEnchantments;
import net.xlebupaksa.backutils.ui.AdminCornerHandler;
import net.xlebupaksa.backutils.ui.ChatScreenOverlayHandler;

/**
 * Entry point for everything that is only valid on the physical client: {@code BackUtils} calls
 * {@link #register(IEventBus)} behind a {@code FMLEnvironment.dist.isClient()} check, so nothing
 * here is resolved on a dedicated server.
 *
 * <p>The mod bus carries lifecycle and registration events, the common bus
 * ({@code NeoForge.EVENT_BUS}) carries gameplay events, and registering one on the other fails mod
 * loading.
 */
public final class ClientSetup {

    private ClientSetup() {}

    public static void register(IEventBus modEventBus) {
        NeoForge.EVENT_BUS.register(ClientNametagHandler.class);
        // The hold-W gesture over an effect tool in an inventory.
        NeoForge.EVENT_BUS.register(EffectToolGesture.class);
        // The right-click that places what the held effect tool is aiming at.
        NeoForge.EVENT_BUS.register(EffectToolClick.class);
        // The click that removes what is already placed, and the blink a deletion leaves behind.
        NeoForge.EVENT_BUS.register(DeleteToolClick.class);
        // What this client is drawing, which is what removes, counts and draws placed effects.
        NeoForge.EVENT_BUS.register(PlacedEffects.class);
        // Where the held tool's preview or view of what is placed is drawn.
        NeoForge.EVENT_BUS.register(EffectToolPreviewRenderer.class);
        // Agreeing with the server about a player who is being held, so the client stops predicting
        // the fall of somebody the server is not letting fall.
        NeoForge.EVENT_BUS.register(FrozenClient.class);
        // Space over an item in an inventory, which opens the item editor on it.
        NeoForge.EVENT_BUS.register(ItemEditorGesture.class);
        // The item editor's "Hide enchants" marker is a tooltip filter, not a component: the
        // vanilla hide flag does not cover the enchantment lines 1.21.1 adds after it.
        NeoForge.EVENT_BUS.addListener(HiddenEnchantments::onTooltip);
        // The client chest: a library of items that follows the player between servers, the command
        // that opens it, and the button that opens it from the creative inventory.
        NeoForge.EVENT_BUS.register(ChestCommand.class);
        NeoForge.EVENT_BUS.register(ChestCreativeButton.class);
        // The resources the placed effects were built from — their definitions, materials and
        // shaders — are rebuilt by a resource reload, so what this client is drawing has to be
        // started again from the rows it holds. Its own listener rather than another subscriber on
        // the common bus, and on the mod bus like the client config.
        modEventBus.addListener(PlacedEffects::onRegisterReloadListeners);
        // The behaviour cooldown shade over a slot, from the stack's own marker instead of the game's
        // per-item cooldowns.
        modEventBus.addListener(BehaviourCooldownDecorator::onRegisterDecorations);
        ClientConfigLoader.register(modEventBus);
        ChatScreenOverlayHandler.register();
        AdminCornerHandler.register();
    }
}
