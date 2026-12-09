package io.github.mvclient.mixin;

import io.github.mvclient.Module;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Low fire: moves the burning overlay down so it covers less of the screen. */
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
	@ModifyArg(method = "renderFire", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"), index = 1)
	private static float mvclient$lowFire(float y) {
		return Module.LOW_FIRE.on() ? y - 0.28f : y;
	}
}
