package io.github.mvclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.mvclient.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Always sprint: the sprint key counts as held, so sprinting starts again by itself like in vanilla. */
@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 6))
	private boolean mvclient$alwaysSprint(boolean held) {
		return held || (Module.TOGGLE_SPRINT.on() && Minecraft.getInstance().screen == null);
	}
}
