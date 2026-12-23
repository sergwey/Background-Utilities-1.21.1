package net.xlebupaksa.backutils.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * What this client does about its own player being held.
 *
 * <p>Nothing about it is what holds them: the server has their position and refuses what they do, and
 * a client that ignores all of this is still held. What it is for is the client's own prediction —
 * the half of a player's movement that happens at home, before the server is asked.
 *
 * <p>Three things move a player on this side and none of them is the server's to switch off:
 * gravity (not synced), the keys (the speed attribute is zeroed on the server's word, but the input
 * itself is still there, and a tick that runs before that word, or on an attribute map that lost the
 * modifier, walks on it), and the mouse, which turns the camera with nothing but its own numbers.
 * So each tick the input is cleared and the facing is put back, and the camera is pinned again for
 * the frame, because the mouse moves between ticks and the camera follows the mouse.
 *
 * <p>All three are answered for the player only while the server says they are held: the message
 * says which way they were facing when it happened, and withdrawing it lets go of everything.
 */
public final class FrozenClient {

    private static boolean held;
    private static float pinnedYaw;
    private static float pinnedPitch;

    private FrozenClient() {}

    /** Takes the server's word for it, and lets the player fall again the moment it is withdrawn. */
    public static void held(boolean frozen, float yaw, float pitch) {
        held = frozen;
        if (frozen) {
            pinnedYaw = yaw;
            pinnedPitch = pitch;
        }
        Player player = Minecraft.getInstance().player;
        if (player != null && !frozen) player.setNoGravity(false);
    }

    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!held) return;
        Player player = Minecraft.getInstance().player;
        if (player == null) return;

        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (!(player instanceof LocalPlayer local)) return;

        local.setSprinting(false);

        // The facing: put back every tick, so a mouse that turned it is undone before the next
        // tick is sent to the server and the player is not reported as looking elsewhere. The
        // previous-tick angles are written too: the camera interpolates between them, and a mouse
        // that turned the player for a frame would otherwise be visible in that interpolation.
        local.setYRot(pinnedYaw);
        local.setXRot(pinnedPitch);
        local.yRotO = pinnedYaw;
        local.xRotO = pinnedPitch;
        local.setYHeadRot(pinnedYaw);
        local.setYBodyRot(pinnedYaw);
    }

    /**
     * Clears the movement input before the tick uses it.
     *
     * <p>This is the half that actually stops the client walking: the impulses are rebuilt from
     * the keys every tick (KeyboardInput.tick) and only then turned into movement, so clearing
     * them after the tick has run, as the tick handler above used to, changed nothing — the next
     * tick made them again. The event runs right after the keys have been read and before
     * anything moves on them.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!held) return;
        Input input = event.getInput();
        input.leftImpulse = 0.0F;
        input.forwardImpulse = 0.0F;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    /**
     * Stops the hit and use keys from swinging an arm. The server refuses the action anyway; this
     * is what makes the hold look like a hold rather than like a player hitting nothing.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!held) return;
        if (!event.isAttack() && !event.isUseItem()) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    /**
     * Pins the camera angle for the frame: the mouse turns the camera between ticks, and this is
     * what the eye sees, so the hold is only complete if the camera itself is answered here.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!held) return;
        event.setYaw(pinnedYaw);
        event.setPitch(pinnedPitch);
    }

    /**
     * Forgets the hold when the client leaves the server that ordered it.
     *
     * <p>A client that kept this would walk into the next server — or into a single-player world —
     * unable to move, with nobody there who ever held it and no command that could let it go.
     */
    @SubscribeEvent
    @SuppressWarnings("unused") // called by the event bus
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        held = false;
    }
}
