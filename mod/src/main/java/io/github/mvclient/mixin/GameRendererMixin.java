package io.github.mvclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.mvclient.Module;
import io.github.mvclient.feature.FrameStats;
import io.github.mvclient.feature.Zoom;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void mvclient$zoom(Camera camera, float partial, boolean useOption, CallbackInfoReturnable<Float> cir) {
		if (useOption) cir.setReturnValue(Zoom.apply(cir.getReturnValueF()));
	}

	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void mvclient$noHurtCam(PoseStack poseStack, float partial, CallbackInfo ci) {
		if (Module.NO_HURT_CAM.on()) ci.cancel();
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void mvclient$frame(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
		FrameStats.frame();
	}
}
