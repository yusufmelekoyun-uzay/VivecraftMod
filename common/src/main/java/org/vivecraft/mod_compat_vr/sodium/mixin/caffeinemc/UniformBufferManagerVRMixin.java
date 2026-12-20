package org.vivecraft.mod_compat_vr.sodium.mixin.caffeinemc;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.vivecraft.client_vr.VRState;

/**
 * Sodium 0.9 (Minecraft 26.x) writes its global terrain uniforms (projection, model view, fog...) only once per
 * frame and clears them in {@code LevelRenderer.endFrame}. Vivecraft renders the level several times per frame
 * (one pass per eye), so the second eye either found the uniforms cleared and crashed with
 * "Global terrain uniforms have not been updated", or would have been drawn with the first eye's matrices.
 * <p>
 * Rewrite them whenever they were cleared, and in VR whenever the matrices differ from the ones last written.
 * The opaque, cutout and translucent layers of one pass share their matrices, so they still write only once.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager")
public class UniformBufferManagerVRMixin {

    @Shadow
    private GpuBufferSlice uniformData;

    @Shadow
    private boolean hasUpdatedThisFrame;

    @Unique
    private final Matrix4f vivecraft$lastProjection = new Matrix4f();

    @Unique
    private final Matrix4f vivecraft$lastModelView = new Matrix4f();

    // update(ChunkRenderMatrices, FogParameters) in sodium 0.9.2, update(ChunkRenderMatrices, FogParameters, CameraTransform)
    // in 0.9.4, so take the matrices by type
    @Inject(method = "update", at = @At("HEAD"), require = 0)
    private void vivecraft$updatePerPass(CallbackInfo ci, @Local(argsOnly = true) ChunkRenderMatrices matrices) {
        if (this.uniformData == null) {
            this.hasUpdatedThisFrame = false;
        } else if (VRState.VR_RUNNING && (!this.vivecraft$lastProjection.equals(matrices.projection(), 0.0F) ||
            !this.vivecraft$lastModelView.equals(matrices.modelView(), 0.0F)))
        {
            this.hasUpdatedThisFrame = false;
        }

        if (!this.hasUpdatedThisFrame) {
            // sodium writes these now
            this.vivecraft$lastProjection.set(matrices.projection());
            this.vivecraft$lastModelView.set(matrices.modelView());
        }
    }
}
