package net.xlebupaksa.backutils.item;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The fraction the cooldown shade is drawn from, kept apart from the stack it is read off. */
class ItemBehaviourCooldownFractionTest {

    @Test
    void fullAtTheStartAndEmptyWhenReady() {
        ItemBehaviour behaviour = new ItemBehaviour();
        behaviour.use.cooldownSeconds = 2.0F;          // 40 ticks
        CompoundTag root = new CompoundTag();
        root.putLong("use", 1000L + 40L);

        assertEquals(1.0F, ItemBehaviour.fraction(root, behaviour, 1000.0), 1e-4F);
        assertEquals(0.5F, ItemBehaviour.fraction(root, behaviour, 1020.0), 1e-4F);
        assertEquals(0.0F, ItemBehaviour.fraction(root, behaviour, 1040.0), 1e-4F);
        assertEquals(0.0F, ItemBehaviour.fraction(root, behaviour, 1100.0), 1e-4F);
    }

    @Test
    void noMarkerNoShade() {
        ItemBehaviour behaviour = new ItemBehaviour();
        assertEquals(0.0F, ItemBehaviour.fraction(new CompoundTag(), behaviour, 100.0), 1e-4F);
    }

    @Test
    void theLongerOfTheTwoTriggersWins() {
        ItemBehaviour behaviour = new ItemBehaviour();
        behaviour.attack.cooldownSeconds = 10.0F;      // 200 ticks
        behaviour.use.cooldownSeconds = 1.0F;          // 20 ticks
        CompoundTag root = new CompoundTag();
        root.putLong("attack", 500L);                  // 100 ticks left at 400 -> 0.5
        root.putLong("use", 410L);                     // 10 ticks left at 400 -> 0.5

        assertEquals(0.5F, ItemBehaviour.fraction(root, behaviour, 400.0), 1e-4F);

        root.putLong("use", 420L);                     // a fresh one-second use: still 1.0
        assertEquals(1.0F, ItemBehaviour.fraction(root, behaviour, 400.0), 1e-4F);
    }

    @Test
    void aTriggerWithNoCooldownIsNeverShadedPastFull() {
        ItemBehaviour behaviour = new ItemBehaviour();
        behaviour.use.cooldownSeconds = 0.0F;
        CompoundTag root = new CompoundTag();
        root.putLong("use", 400L);
        // A zero-length cooldown divides by one tick rather than by nothing; whatever is left of the
        // marker is clamped to a full slot.
        float fraction = ItemBehaviour.fraction(root, behaviour, 399.0);
        assertEquals(1.0F, fraction, 1e-4F);
    }
}
