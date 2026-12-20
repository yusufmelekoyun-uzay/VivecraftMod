package org.vivecraft.client.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.VRState;
import org.vivecraft.client_vr.settings.VRSettings;

/**
 * Server compatible controls.
 * <p>
 * On servers without the Vivecraft plugin the server, and its anti-cheat, treat a VR player like a regular
 * player. Anti-cheats that simulate player movement (like Grim) then see packets they can't explain:
 * extra rotation packets outside the tick, movement in directions no key combination produces, step-ups
 * without a jump, and position changes from walking around the room. That leads to setbacks (rubberbanding)
 * and cancelled block placements.
 * <p>
 * When active, the client sends what a vanilla client would send for the same action:
 * <ul>
 *     <li>the rotation is set at the start of the tick and sent with the regular movement packet only</li>
 *     <li>movement uses vanilla input relative to that rotation</li>
 *     <li>no roomscale position changes, no step-up, no hand based entity hitting, block touching or climbing</li>
 *     <li>swinging at a block mines it like holding left click while looking at it: the rotation turns to the
 *     block first, then it is mined at vanilla speed, one dig per tick, with the arm swing</li>
 * </ul>
 * This gives no advantage over a vanilla player, it only removes the mismatches.
 */
public class ServerCompat {

    /**
     * @return if server compatible controls should be used right now
     */
    public static boolean isActive() {
        if (!VRState.VR_RUNNING) {
            return false;
        }
        ClientDataHolderVR dataHolder = ClientDataHolderVR.getInstance();
        if (dataHolder.vrSettings == null) {
            return false;
        }
        VRSettings.ServerCompat mode = dataHolder.vrSettings.serverCompat;
        if (mode == VRSettings.ServerCompat.OFF) {
            return false;
        } else if (mode == VRSettings.ServerCompat.ON) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        // AUTO: only on remote servers that don't talk to vivecraft
        return mc.player != null && !mc.hasSingleplayerServer() && !ClientNetworking.SERVER_WANTS_DATA;
    }

    // swing mining
    private static final int MINE_TICKS = 10;
    private static BlockPos minePos;
    private static Direction mineFace;
    private static Vec3 mineLocation;
    private static int mineTicks;
    /**
     * if the rotation towards the block was set last tick, so the server knows we look at it
     */
    private static boolean aimed;

    /**
     * a swing hit this block, keep mining it for a bit
     */
    public static void swingMine(BlockHitResult hit) {
        if (!hit.getBlockPos().equals(minePos)) {
            aimed = false;
        }
        minePos = hit.getBlockPos();
        mineFace = hit.getDirection();
        mineLocation = hit.getLocation();
        mineTicks = MINE_TICKS;
    }

    public static void stopMining() {
        Minecraft mc = Minecraft.getInstance();
        if (minePos != null && mc.gameMode != null && mc.gameMode.isDestroying()) {
            mc.gameMode.stopDestroyBlock();
        }
        minePos = null;
        aimed = false;
        mineTicks = 0;
    }

    /**
     * called at the start of the player tick, after the look override: turns the player to the mined block,
     * this rotation is sent with the movement packet of this tick
     */
    public static void miningLook(LocalPlayer player) {
        if (minePos == null) return;
        if (!isActive() || mineTicks <= 0 || player.level().getBlockState(minePos).isAir() ||
            player.getEyePosition().distanceToSqr(mineLocation) > 4.5 * 4.5)
        {
            stopMining();
            return;
        }
        mineTicks--;
        Vec3 dir = player.getEyePosition().subtract(mineLocation); // backwards, like VRPlayer
        double length = dir.length();
        if (length < 1.0E-4) return;
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, dir.y / length))));
        float yaw = (float) Math.toDegrees(Math.atan2(dir.x, -dir.z));
        player.setXRot(pitch);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        aimed = true;
    }

    /**
     * called instead of vanilla continueAttack
     *
     * @return if vanilla should be skipped
     */
    public static boolean continueAttack(Minecraft mc) {
        if (minePos == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            return false;
        }
        if (!isActive() || mc.player.isUsingItem()) {
            return false;
        }
        if (mc.level.getBlockState(minePos).isAir()) {
            stopMining();
            return false;
        }
        if (!aimed) {
            // wait for the rotation to reach the server first
            return true;
        }
        // same as vanilla holding left click
        if (mc.gameMode.continueDestroyBlock(minePos, mineFace)) {
            mc.level.addBreakingBlockEffect(minePos, mineFace);
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        return true;
    }
}
