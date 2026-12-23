package net.xlebupaksa.backutils.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.xlebupaksa.backutils.BackUtils;
import net.xlebupaksa.backutils.item.AdvancedItemProperties;
import net.xlebupaksa.backutils.item.ItemBehaviour;
import net.xlebupaksa.backutils.item.ItemEdit;

import java.util.ArrayList;
import java.util.List;

/**
 * One client saying what the item it is looking at should become.
 *
 * <p><b>The whole edit, not a change to it.</b> An editor holds a name, a lore, a list of attributes
 * and the advanced draft from its second screen, and what an operator presses "apply" on is the state
 * they have been looking at. Sending the difference would mean a protocol that can arrive out of order,
 * be applied twice, or describe a change to something that is no longer there — and none of that can
 * happen to a message that says what the item is.
 *
 * <p><b>And a message says which of the original three sections it is about.</b> Saying what the item
 * is only works if the whole of it is known, and a screen built one section at a time does not know
 * the parts it cannot show: a name edit sent as a whole item would be an edit that deletes the lore,
 * because an empty lore means "no lore" and not "I did not look". The flags are what tell those apart,
 * and they are why the sections could be built in turn without the first one being destructive. The
 * advanced draft travels whole and is applied last, so its own groups decide what they own.
 *
 * <p>Markup travels as text and is parsed by the server, which is fewer bytes and the right side of
 * the wire to be holding the component: a client that invents one has changed nothing that matters.
 *
 * <p>Every count is bounded, and a count outside its bound <b>refuses the message rather than clamping
 * it</b>: the counts are what the rest of the message is made of, so reading four lines of a message
 * that announced six would leave the rest of it being read as something else.
 */
public record ItemEditPayload(EffectToolConfigPayload.Where where, int containerId, int slot,
                              String name, List<String> lore, List<ItemEdit.Granted> attributes,
                              boolean withLore, boolean withAttributes,
                              AdvancedItemProperties advanced)
        implements CustomPacketPayload {

    /** Keeps a hand-built message from ever carrying no draft at all. */
    public ItemEditPayload {
        advanced = advanced == null ? new AdvancedItemProperties() : advanced;
    }

    /** How long a name may be, and how long one line of lore may be. */
    private static final int MAX_TEXT = 512;

    /** How many lore lines and how many attributes one edit may carry. */
    private static final int MAX_LINES = 64;
    private static final int MAX_ATTRIBUTES = 32;
    private static final int MAX_EFFECTS = 32;
    private static final int MAX_ENCHANTMENTS = 32;

    /** How long a component id may be. */
    private static final int MAX_ID = 128;

    /** How long the name of an operation or a slot may be. */
    private static final int MAX_WORD = 32;

    public static final CustomPacketPayload.Type<ItemEditPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(BackUtils.MOD_ID, "item_edit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ItemEditPayload> STREAM_CODEC =
            StreamCodec.of(ItemEditPayload::write, ItemEditPayload::read);

    /**
     * {@return a message that changes all three parts of an item}
     *
     * <p>What the editor sends now that it shows all three. The flags that say which parts a message is
     * about stay, because they are the reason the three sections could be built one at a time without
     * the first two being destructive — and a screen that shows less than all three has to say so.
     */
    public static ItemEditPayload full(EffectToolConfigPayload.Where where, int containerId, int slot,
                                       String name, List<String> lore,
                                       List<ItemEdit.Granted> attributes) {
        return full(where, containerId, slot, name, lore, attributes,
                new AdvancedItemProperties());
    }

    /** The same, with the advanced properties the editor's second screen holds. */
    public static ItemEditPayload full(EffectToolConfigPayload.Where where, int containerId, int slot,
                                       String name, List<String> lore,
                                       List<ItemEdit.Granted> attributes,
                                       AdvancedItemProperties advanced) {
        return new ItemEditPayload(where, containerId, slot, name, lore, attributes, true, true,
                advanced == null ? new AdvancedItemProperties() : advanced);
    }

    /**
     * {@return why this edit cannot be sent, or null when it can}
     *
     * <p>The writer answers to the reader's bounds, so a list longer than {@link #MAX_LINES} or
     * {@link #MAX_ATTRIBUTES} is a refusal at the other end, and a text longer than {@link #MAX_TEXT}
     * throws while the message is being written — an exception on Apply, after the screen has already
     * said the edit was written. The editor asks this before sending, so that what it says happened is
     * what happened, rather than the wire quietly writing a smaller item than the one on screen.
     */
    public static String problem(ItemEditPayload payload) {
        if (payload.name() != null && payload.name().length() > MAX_TEXT) {
            return "The name is longer than " + MAX_TEXT + " characters.";
        }

        List<String> lore = payload.lore();
        if (lore != null) {
            if (lore.size() > MAX_LINES) {
                return "An item carries at most " + MAX_LINES + " lines of lore.";
            }
            for (String line : lore) {
                if (line != null && line.length() > MAX_TEXT) {
                    return "A line of lore is longer than " + MAX_TEXT + " characters.";
                }
            }
        }

        List<ItemEdit.Granted> attributes = payload.attributes();
        if (attributes != null && attributes.size() > MAX_ATTRIBUTES) {
            return "An item carries at most " + MAX_ATTRIBUTES + " attributes.";
        }
        String advanced = payload.advanced() == null ? null : payload.advanced().problem();
        return advanced;
    }

    private static void write(RegistryFriendlyByteBuf buf, ItemEditPayload payload) {
        buf.writeVarInt(payload.where() == null ? 0 : payload.where().ordinal());
        buf.writeVarInt(payload.containerId());
        buf.writeVarInt(payload.slot());
        buf.writeUtf(payload.name() == null ? "" : payload.name(), MAX_TEXT);
        buf.writeBoolean(payload.withLore());
        buf.writeBoolean(payload.withAttributes());

        List<String> lore = payload.lore() == null ? List.of() : payload.lore();
        buf.writeVarInt(Math.min(lore.size(), MAX_LINES));
        for (int i = 0; i < Math.min(lore.size(), MAX_LINES); i++) {
            String line = lore.get(i);
            buf.writeUtf(line == null ? "" : line, MAX_TEXT);
        }

        List<ItemEdit.Granted> attributes = payload.attributes() == null
                ? List.of() : payload.attributes();
        int count = Math.min(attributes.size(), MAX_ATTRIBUTES);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            ItemEdit.Granted granted = attributes.get(i);
            buf.writeResourceLocation(granted.attribute());
            buf.writeDouble(granted.amount());
            buf.writeUtf(granted.operation().name(), MAX_WORD);
            buf.writeUtf(granted.slot().name(), MAX_WORD);
        }

        writeAdvanced(buf, payload.advanced());
    }

    private static void writeAdvanced(RegistryFriendlyByteBuf buf, AdvancedItemProperties a) {
        AdvancedItemProperties advanced = a == null ? new AdvancedItemProperties() : a;
        buf.writeBoolean(advanced.consumable);
        if (advanced.consumable) {
            buf.writeVarInt(advanced.nutrition);
            buf.writeVarInt(advanced.saturation);
            buf.writeBoolean(advanced.canAlwaysEat);
            buf.writeFloat(advanced.eatSeconds);
            int effects = Math.min(advanced.effects.size(), MAX_EFFECTS);
            buf.writeVarInt(effects);
            for (int i = 0; i < effects; i++) {
                AdvancedItemProperties.Effect effect = advanced.effects.get(i);
                buf.writeUtf(effect.id() == null ? "" : effect.id(), MAX_ID);
                buf.writeVarInt(effect.durationTicks());
                buf.writeVarInt(effect.amplifier());
                buf.writeBoolean(effect.ambient());
                buf.writeBoolean(effect.visible());
                buf.writeBoolean(effect.showIcon());
            }
        }

        buf.writeBoolean(advanced.durability);
        if (advanced.durability) {
            buf.writeVarInt(advanced.maxDamage);
            buf.writeVarInt(advanced.currentDurability);
            buf.writeBoolean(advanced.unbreakable);
        }

        buf.writeBoolean(advanced.dyed);
        if (advanced.dyed) buf.writeInt(advanced.dyedColor);

        buf.writeBoolean(advanced.enchantments);
        if (advanced.enchantments) {
            int count = Math.min(advanced.enchantmentLevels.size(), MAX_ENCHANTMENTS);
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                AdvancedItemProperties.EnchantmentLevel line = advanced.enchantmentLevels.get(i);
                buf.writeUtf(line.id() == null ? "" : line.id(), MAX_ID);
                buf.writeVarInt(line.level());
            }
        }
        buf.writeByte(advanced.anvilCost);

        buf.writeBoolean(advanced.fireResistant);
        buf.writeBoolean(advanced.glint);
        buf.writeBoolean(advanced.hideEnchants);
        buf.writeBoolean(advanced.cannotBePlaced);
        buf.writeBoolean(advanced.misc);
        buf.writeVarInt(advanced.maxStackSize);
        advanced.behaviour.write(buf);
    }

    private static ItemEditPayload read(RegistryFriendlyByteBuf buf) {
        EffectToolConfigPayload.Where where = EffectToolConfigPayload.Where.byId(buf.readVarInt());
        int containerId = buf.readVarInt();
        int slot = buf.readVarInt();
        String name = buf.readUtf(MAX_TEXT);
        boolean withLore = buf.readBoolean();
        boolean withAttributes = buf.readBoolean();

        int lines = buf.readVarInt();
        if (lines < 0 || lines > MAX_LINES) {
            throw new DecoderException("An item edit announced " + lines + " lines of lore");
        }
        List<String> lore = new ArrayList<>(lines);
        for (int i = 0; i < lines; i++) lore.add(buf.readUtf(MAX_TEXT));

        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ATTRIBUTES) {
            throw new DecoderException("An item edit announced " + count + " attributes");
        }
        List<ItemEdit.Granted> attributes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation attribute = buf.readResourceLocation();
            double amount = buf.readDouble();
            attributes.add(new ItemEdit.Granted(attribute, amount,
                    operation(buf.readUtf(MAX_WORD)), group(buf.readUtf(MAX_WORD))));
        }

        AdvancedItemProperties advanced = readAdvanced(buf);
        return new ItemEditPayload(where, containerId, slot, name, lore, attributes, withLore,
                withAttributes, advanced);
    }

    private static AdvancedItemProperties readAdvanced(RegistryFriendlyByteBuf buf) {
        AdvancedItemProperties a = new AdvancedItemProperties();
        a.consumable = buf.readBoolean();
        if (a.consumable) {
            a.nutrition = buf.readVarInt();
            a.saturation = buf.readVarInt();
            a.canAlwaysEat = buf.readBoolean();
            a.eatSeconds = buf.readFloat();
            int effects = buf.readVarInt();
            if (effects < 0 || effects > MAX_EFFECTS) {
                throw new DecoderException("An item edit announced " + effects + " effects");
            }
            for (int i = 0; i < effects; i++) {
                a.effects.add(new AdvancedItemProperties.Effect(
                        buf.readUtf(MAX_ID), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
            }
        }

        a.durability = buf.readBoolean();
        if (a.durability) {
            a.maxDamage = buf.readVarInt();
            a.currentDurability = buf.readVarInt();
            a.unbreakable = buf.readBoolean();
        }

        a.dyed = buf.readBoolean();
        if (a.dyed) a.dyedColor = buf.readInt();

        a.enchantments = buf.readBoolean();
        if (a.enchantments) {
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_ENCHANTMENTS) {
                throw new DecoderException("An item edit announced " + count + " enchantments");
            }
            for (int i = 0; i < count; i++) {
                a.enchantmentLevels.add(new AdvancedItemProperties.EnchantmentLevel(
                        buf.readUtf(MAX_ID), buf.readVarInt()));
            }
        }
        a.anvilCost = buf.readByte();

        a.fireResistant = buf.readBoolean();
        a.glint = buf.readBoolean();
        a.hideEnchants = buf.readBoolean();
        a.cannotBePlaced = buf.readBoolean();
        a.misc = buf.readBoolean();
        a.maxStackSize = buf.readVarInt();
        a.behaviour.copyFrom(ItemBehaviour.read(buf));
        return a;
    }

    /**
     * {@return the operation a name stands for}, reading one this game does not have as adding a value
     *
     * <p>By name rather than by the number the enum happens to sit at: a number means a different
     * operation the moment the game inserts one before it, and a name that means nothing is at least
     * visibly a name that meant nothing.
     */
    private static AttributeModifier.Operation operation(String name) {
        try {
            return AttributeModifier.Operation.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return AttributeModifier.Operation.ADD_VALUE;
        }
    }

    /** {@return the slot group a name stands for}, read the same way and for the same reason */
    private static EquipmentSlotGroup group(String name) {
        try {
            return EquipmentSlotGroup.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return EquipmentSlotGroup.ANY;
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
