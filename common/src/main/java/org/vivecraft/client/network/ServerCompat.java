package org.vivecraft.client.network;

import net.minecraft.client.Minecraft;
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
 *     <li>no roomscale position changes, no step-up, no hand based block/entity touching or climbing</li>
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
}
