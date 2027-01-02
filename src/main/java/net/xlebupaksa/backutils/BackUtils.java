package net.xlebupaksa.backutils;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.xlebupaksa.backutils.chat.ChatHandler;
import net.xlebupaksa.backutils.chat.PrivateMessageGate;
import net.xlebupaksa.backutils.client.BackUtilsClientConfig;
import net.xlebupaksa.backutils.client.ClientSetup;
import net.xlebupaksa.backutils.commands.arguments.TolerantDoubleArgument;
import net.xlebupaksa.backutils.commands.BackUtilsCommands;
import net.xlebupaksa.backutils.commands.ChatCommands;
import net.xlebupaksa.backutils.commands.AdminChatCommand;
import net.xlebupaksa.backutils.commands.MeCommand;
import net.xlebupaksa.backutils.commands.MusicCommands;
import net.xlebupaksa.backutils.commands.ProfileCommands;
import net.xlebupaksa.backutils.commands.RollCommands;
import net.xlebupaksa.backutils.data.BackUtilsData;
import net.xlebupaksa.backutils.data.ModAttachments;
import net.xlebupaksa.backutils.item.AnvilCosts;
import net.xlebupaksa.backutils.item.ItemBehaviourEvents;
import net.xlebupaksa.backutils.item.Unplaceable;
import net.xlebupaksa.backutils.log.LogCommands;
import net.xlebupaksa.backutils.log.HiddenRollTicker;
import net.xlebupaksa.backutils.log.RoleplayLogTicker;
import net.xlebupaksa.backutils.effect.EffectCleanup;
import net.xlebupaksa.backutils.effect.EffectReplay;
import net.xlebupaksa.backutils.effect.EffectTicker;
import net.xlebupaksa.backutils.freeze.FreezeState;
import net.xlebupaksa.backutils.moderation.TabHidden;
import net.xlebupaksa.backutils.music.MusicZoneTicker;
import net.xlebupaksa.backutils.profile.PlayerProfileEvents;
import net.xlebupaksa.backutils.profile.TabListNameHandler;
import org.slf4j.Logger;

@Mod(BackUtils.MOD_ID)
public class BackUtils {

    public static final String MOD_ID = "backutils";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static BackUtilsData data;

    public BackUtils(IEventBus modEventBus, ModContainer modContainer) {
        ModAttachments.REGISTRY.register(modEventBus);

        // Fills ArgumentTypeInfos' class map only, which is what lets the server find an
        // argument's serialiser; the registry entry that gives the type its id comes from the
        // RegisterEvent handler below. Both steps must use the same Info instance.
        ArgumentTypeInfos.registerByClass(TolerantDoubleArgument.class,
                TolerantDoubleArgument.Info.INSTANCE);

        // The mod-bus half of setup, attached explicitly rather than as @SubscribeEvent methods on
        // this class: RegisterEvent and FMLCommonSetupEvent are both IModBusEvent, which NeoForge
        // refuses to register on the game bus that takes `this` below.
        modEventBus.addListener(BackUtilsRegistries::onRegister);
        modEventBus.addListener(BackUtilsRegistries::onCommonSetup);
        modEventBus.addListener(BackUtilsRegistries::onBuildTabContents);

        NeoForge.EVENT_BUS.register(this);
        // A block item marked in Advanced refuses placement in every game mode.
        NeoForge.EVENT_BUS.addListener(Unplaceable::onPlace);
        // Item behaviour commands run on the server as the player who used the item.
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onAttack);
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onUse);
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onUseStart);
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onUseStop);
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onPlace);
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onEaten);
        // The per-player latches of the behaviour triggers, forgotten at a disconnect.
        NeoForge.EVENT_BUS.addListener(ItemBehaviourEvents::onLogout);
        NeoForge.EVENT_BUS.addListener(AnvilCosts::onUpdate);
        NeoForge.EVENT_BUS.register(new ChatHandler());
        // Private messages: a command rather than a line, so it is gated before it runs.
        NeoForge.EVENT_BUS.register(new PrivateMessageGate());
        NeoForge.EVENT_BUS.register(new MeCommand());
        NeoForge.EVENT_BUS.register(new BackUtilsCommands());
        NeoForge.EVENT_BUS.register(new ChatCommands());
        NeoForge.EVENT_BUS.register(new AdminChatCommand());
        NeoForge.EVENT_BUS.register(new MusicCommands());
        NeoForge.EVENT_BUS.register(new ProfileCommands());
        NeoForge.EVENT_BUS.register(new RollCommands());
        NeoForge.EVENT_BUS.register(new LogCommands());
        NeoForge.EVENT_BUS.register(new PlayerProfileEvents());
        NeoForge.EVENT_BUS.register(new TabListNameHandler());
        NeoForge.EVENT_BUS.register(new RoleplayLogTicker());
        NeoForge.EVENT_BUS.register(new HiddenRollTicker());
        NeoForge.EVENT_BUS.register(new MusicZoneTicker());
        // The effects that have run out of the time their tool gave them.
        NeoForge.EVENT_BUS.register(new EffectTicker());
        // An effect whose entity is gone for good (killed, discarded) goes with it.
        NeoForge.EVENT_BUS.register(new EffectCleanup());
        // The effects a player was not there to be told about.
        NeoForge.EVENT_BUS.register(new EffectReplay());
        // Holding a player still, and refusing what they would otherwise do while held.
        NeoForge.EVENT_BUS.register(new FreezeState());
        // The names kept out of the tab list, and the moments a new tab list has to hear about them.
        NeoForge.EVENT_BUS.register(new TabHidden());

        modContainer.registerConfig(ModConfig.Type.SERVER, BackUtilsConfig.SPEC);

        // Client-only: the classes this reaches into do not exist on a dedicated server.
        if (FMLEnvironment.dist.isClient()) {
            modContainer.registerConfig(ModConfig.Type.CLIENT, BackUtilsClientConfig.SPEC);
            ClientSetup.register(modEventBus);
        }
    }

    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public void onServerStarted(ServerStartedEvent event) {
        try {
            data = new BackUtilsData(event.getServer().getServerDirectory());
        } catch (RuntimeException e) {
            // A database that cannot be opened must not take the server down with it; every
            // entry point null-checks data(), so the profile features stay unavailable.
            LOGGER.error("Background Utils could not open its databases; "
                    + "profile features are disabled until this is fixed.", e);
            data = null;
        }
    }

    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public void onServerStopping(ServerStoppingEvent event) {
        // Closed now rather than merely dropped: each manager keeps its one connection between
        // statements, so the reference going away is not enough to release the files.
        if (data != null) data.close();
        data = null;
    }

    public static BackUtilsData data() {
        return data;
    }
}
