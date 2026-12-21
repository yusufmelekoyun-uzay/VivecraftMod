package org.vivecraft.client_vr.gameplay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.vivecraft.client.VivecraftVRMod;
import org.vivecraft.client.gui.settings.GuiPieChartPad;
import org.vivecraft.client.network.ServerCompat;
import org.vivecraft.client.utils.ClientUtils;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.provider.openxr.MCOpenXR;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingOverrides;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingProfiles;

/**
 * QuestCraft: extra keys for things that need a keyboard combination normally, and the throw mode
 */
public class QuestCraftKeys {

    private static long throwCooldownUntil = 0L;

    public static void process(Minecraft mc) {
        VivecraftVRMod mod = VivecraftVRMod.INSTANCE;
        boolean inGame = mc.player != null && mc.gui.screen() == null;

        // F3
        if (mod.keyDebugOverlay.consumeClick() && inGame) {
            mc.debugEntries.toggleDebugOverlay();
        }

        // F3 + B
        if (mod.keyHitboxes.consumeClick() && inGame) {
            mc.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
            boolean on = mc.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES);
            ClientUtils.addChatMessage(Component.translatable(on ?
                "vivecraft.messages.hitboxes.on" : "vivecraft.messages.hitboxes.off"));
        }

        // profiler pie chart, the number pad selects the entries
        if (mod.keyPieChart.consumeClick() && inGame) {
            if (!mc.getDebugOverlay().showProfilerChart()) {
                mc.getDebugOverlay().toggleProfilerChart();
            }
            mc.gui.setScreen(new GuiPieChartPad());
        }

        if (mod.keyHeightFix.consumeClick() && mc.player != null &&
            ClientDataHolderVR.getInstance().vr instanceof MCOpenXR xr)
        {
            float offset = xr.fixHeight();
            if (offset == 0.0F) {
                ClientUtils.addChatMessage(Component.translatable("vivecraft.messages.heightfix.reset"));
            } else {
                ClientUtils.addChatMessage(Component.translatable("vivecraft.messages.heightfix.set",
                    String.format("%+.2f", offset)));
            }
        }

        if (mod.keyBindingProfile.consumeClick() && mc.player != null && XRBindingProfiles.xr() != null) {
            String next = XRBindingProfiles.next();
            if (next.equals(XRBindingOverrides.getActiveProfile())) {
                ClientUtils.addChatMessage(Component.translatable("vivecraft.messages.bindingprofile.only", next));
            } else {
                XRBindingProfiles.switchTo(next);
                ClientUtils.addChatMessage(Component.translatable("vivecraft.messages.bindingprofile", next));
            }
        }

        throwMode(mc, inGame);
    }

    /**
     * flicking the main hand forward drops one item, like pressing Q
     */
    private static void throwMode(Minecraft mc, boolean inGame) {
        if (System.nanoTime() < throwCooldownUntil) {
            return;
        }
        ClientDataHolderVR dh = ClientDataHolderVR.getInstance();
        if (!inGame || !dh.vrSettings.throwMode || dh.vrPlayer == null || dh.vrPlayer.vrdata_room_pre == null ||
            dh.vrPlayer.vrdata_world_pre == null || mc.player.isSpectator() ||
            mc.player.getMainHandItem().isEmpty() || ServerCompat.isMining())
        {
            return;
        }
        double window = 0.15;
        Vector3f movement = dh.vr.controllerHistory[0].netMovement(window);
        float distance = movement.length();
        if (distance / window < 2.5F) {
            return;
        }
        Vector3f look = dh.vrPlayer.vrdata_room_pre.hmd.getDirection();
        float lookLength = (float) Math.sqrt(look.x * look.x + look.z * look.z);
        float moveLength = (float) Math.sqrt(movement.x * movement.x + movement.z * movement.z);
        if (lookLength < 1.0E-4F || moveLength < 1.0E-4F) {
            return;
        }
        // mostly forward, and not mainly up or down
        float forward = (look.x * movement.x + look.z * movement.z) / (lookLength * moveLength);
        if (forward < 0.8F || Math.abs(movement.y) > moveLength) {
            return;
        }
        // a hand swinging into a block is mining, not throwing
        Vec3 hand = dh.vrPlayer.vrdata_world_pre.getController(0).getPosition();
        Vector3f dir = dh.vrPlayer.vrdata_world_pre.getController(0).getDirection();
        Vec3 end = hand.add(dir.x * 1.2, dir.y * 1.2, dir.z * 1.2);
        HitResult hit = mc.level.clip(
            new ClipContext(hand, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.MISS) {
            return;
        }
        // same as vanilla's drop key
        if (mc.player.drop(false)) {
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        throwCooldownUntil = System.nanoTime() + 500_000_000L;
    }
}
