package io.github.mvclient.mixin;

import io.github.mvclient.Module;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Fullbright: feeds the lightmap the same value night vision would, so everything is lit. */
@Mixin(LightTexture.class)
abstract class LightTextureMixin {
	@ModifyArg(method = "updateLightTexture", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 3))
	private float mvclient$fullbright(float nightVision) {
		return Module.FULLBRIGHT.on() ? 1f : nightVision;
	}
}
