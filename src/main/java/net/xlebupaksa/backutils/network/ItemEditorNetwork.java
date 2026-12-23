package net.xlebupaksa.backutils.network;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.xlebupaksa.backutils.BackUtils;
import net.xlebupaksa.backutils.item.ItemEdit;

import java.util.ArrayList;
import java.util.List;
import net.xlebupaksa.backutils.item.AdvancedItemProperties;
import net.xlebupaksa.backutils.item.ItemBehaviour;

/**
 * Where an item edit becomes an item.
 *
 * <p>The server's side of the editor: a name, a lore, a list of attributes, and the advanced
 * properties drafted on the editor's second screen, written onto the stack in the slot the client
 * named. <b>It is deliberately usable with no screen at all</b> — the screen is the next thing built
 * and this is what it will be built on, because a feature that cannot be exercised without its own
 * GUI can only be tested by looking at it.
 *
 * <p>The original three sections are the components the editor started with:
 * {@code minecraft:custom_name}, {@code minecraft:lore} and {@code minecraft:attribute_modifiers}. The
 * advanced draft then sets or removes the components its Properties groups own. An edit that leaves
 * one of the original three empty <b>removes it</b> rather than writing an empty one: an item with
 * no custom name is not an item whose name is nothing, and the two are drawn differently.
 */
@EventBusSubscriber(modid = BackUtils.MOD_ID)
public final class ItemEditorNetwork {

    /**
     * What an operator needs to be to edit somebody's item.
     *
     * <p>The same level every other administrative feature of this mod asks for, written out here
     * rather than reached for across features: the two are the same policy and not the same decision.
     */
    private static final int REQUIRED_LEVEL = 2;

    private ItemEditorNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(BackUtils.MOD_ID).optional();
        registrar.playToServer(
                ItemEditPayload.TYPE,
                ItemEditPayload.STREAM_CODEC,
                ItemEditorNetwork::onEdit);
    }

    /** Sends one edit. The server decides whether it happens. */
    public static void send(ItemEditPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    /**
     * Writes one edit onto the item the player addressed.
     *
     * <p>Operators only, and only operators: the client is not offered the screen unless the server
     * has already told it it may run this mod's commands, and this is the gate that actually holds.
     * The creative allowance this started with is gone — an item editor is a power over somebody
     * else's item, and being in creative is not a reason to have it.
     */
    private static void onEdit(ItemEditPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!player.hasPermissions(REQUIRED_LEVEL)) {
            BackUtils.LOGGER.info("[itemeditor] refused for {}: permission below {}",
                    player.getName().getString(), REQUIRED_LEVEL);
            refuse(player);
            return;
        }

        Slot slot = AddressedSlots.of(player, payload.where(), payload.containerId(), payload.slot());
        if (slot == null || !slot.hasItem()) {
            refuse(player);
            return;
        }

        // The client checks the same bounds before sending, but the client is not trusted: a message
        // can arrive from anything that can speak this channel.
        String problem = ItemEditPayload.problem(payload);
        if (problem != null) {
            player.displayClientMessage(Component.literal(problem), false);
            return;
        }

        // Console only, and deliberately not the action log: that log belongs to the players at
        // the table, while this is a moderation act on somebody's item and the server's own record
        // of it is the console.
        BackUtils.LOGGER.info("[itemeditor] {} edited {}: {}", player.getName().getString(),
                itemId(slot.getItem()), summary(payload));
        apply(slot.getItem(), payload);
        slot.setChanged();
        // A hotbar item can be in both the menu the client has open and its inventory menu. Marking
        // the slot changed alone waits for a later container sync, so a held item could visibly
        // re-equip the next time an inventory was opened. Send both views now; the hand is drawn
        // from the inventory menu even while another container is on screen.
        player.containerMenu.broadcastChanges();
        if (player.inventoryMenu != player.containerMenu) player.inventoryMenu.broadcastChanges();
        player.displayClientMessage(Component.translatable("backutils.item_editor.applied"), true);
    }

    /** Writes the edits a message describes onto one stack. */
    public static void apply(ItemStack stack, ItemEditPayload payload) {
        apply(stack, payload.name(), payload.withLore(), payload.lore(), payload.withAttributes(),
                payload.attributes());
        payload.advanced().apply(stack);
    }

    /**
     * Writes one edit onto one stack, leaving out every part the caller is not speaking about.
     *
     * <p>The writing half of the message, and deliberately reachable without one: a client chest's
     * slot is a file on the client and has no server to be told about it, so the same edit is applied
     * here instead of being sent. The two paths share this and nothing else, which is what keeps an
     * item edited in a page and an item edited in an inventory the same item.
     */
    public static void apply(ItemStack stack, String name, boolean withLore, List<String> lore,
                             boolean withAttributes, List<ItemEdit.Granted> attributes) {
        if (name == null || name.isBlank()) {
            stack.remove(DataComponents.CUSTOM_NAME);
        } else {
            // The markup itself, under this editor's own default style, and not a component parsed out of it:
            // that is what lets the library read an effect while the item is being drawn — see ItemEdit.line.
            stack.set(DataComponents.CUSTOM_NAME, ItemEdit.line(name));
        }

        // Only when the caller says so: a screen that cannot show the lore has not said the item
        // should have none, and an edit that took it away would be one nobody asked for.
        if (withLore) {
            if (lore == null || lore.isEmpty()) {
                stack.remove(DataComponents.LORE);
            } else {
                List<Component> lines = new ArrayList<>();
                for (String line : lore) lines.add(ItemEdit.line(line));
                stack.set(DataComponents.LORE, new ItemLore(lines));
            }
        }

        if (withAttributes) {
            if (attributes.isEmpty()) {
                stack.remove(DataComponents.ATTRIBUTE_MODIFIERS);
            } else {
                stack.set(DataComponents.ATTRIBUTE_MODIFIERS, modifiers(attributes));
            }
        }
    }

    /**
     * {@return the attribute modifiers one edit describes}
     *
     * <p>An attribute this game does not have is <b>left out rather than invented</b>: the id came from
     * a client, and a client can name anything. What it cannot do is put an attribute into a registry,
     * so the list is built from what this server actually has and the rest is dropped.
     */
    private static ItemAttributeModifiers modifiers(List<ItemEdit.Granted> granted) {
        List<ItemAttributeModifiers.Entry> entries = new ArrayList<>();
        for (ItemEdit.Granted one : granted) {
            Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(one.attribute())
                    .orElse(null);
            if (attribute == null) continue;
            entries.add(new ItemAttributeModifiers.Entry(attribute,
                    new AttributeModifier(ItemEdit.Granted.id(one.attribute()), one.amount(),
                            one.operation()),
                    one.slot() == null ? EquipmentSlotGroup.ANY : one.slot()));
        }
        return new ItemAttributeModifiers(entries, true);
    }

    /** {@return the item's registry id, for the console record} */
    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /**
     * {@return a one-line account of what an edit asked for}
     *
     * <p>Counts and group names, not the texts themselves: the console record says who changed what
     * kind of thing about somebody's item, and a lore line is the item's own content rather than the
     * record of the act.
     */
    private static String summary(ItemEditPayload payload) {
        List<String> parts = new ArrayList<>();
        parts.add(payload.name() == null || payload.name().isBlank() ? "name cleared" : "name");
        if (payload.withLore()) parts.add(payload.lore().size() + " lore line(s)");
        if (payload.withAttributes()) parts.add(payload.attributes().size() + " attribute(s)");

        AdvancedItemProperties advanced = payload.advanced();
        List<String> groups = new ArrayList<>();
        if (advanced.consumable) groups.add("consumable");
        if (advanced.durability) groups.add("durability");
        if (advanced.dyed) groups.add("dyed");
        if (advanced.enchantments) groups.add("enchantments");
        if (advanced.misc) groups.add("misc");
        int commands = behaviourCommands(advanced);
        if (commands > 0) groups.add("behaviour (" + commands + " command(s))");
        if (!groups.isEmpty()) parts.add("advanced: " + String.join(", ", groups));
        return String.join("; ", parts);
    }

    /** {@return how many behaviour commands an advanced draft would run} */
    private static int behaviourCommands(AdvancedItemProperties advanced) {
        ItemBehaviour behaviour = advanced.behaviour;
        if (behaviour == null) return 0;
        int total = 0;
        for (ItemBehaviour.Trigger trigger : new ItemBehaviour.Trigger[]{behaviour.attack, behaviour.use, behaviour.eaten}) {
            if (trigger.enabled) total += trigger.commands.size() + trigger.targetCommands.size();
        }
        return total;
    }

    private static void refuse(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("backutils.item_editor.refused"), false);
    }
}
