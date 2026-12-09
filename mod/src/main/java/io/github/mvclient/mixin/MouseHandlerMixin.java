package io.github.mvclient.mixin;

import io.github.mvclient.feature.Cps;
import io.github.mvclient.feature.Zoom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void mvclient$cps(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (action == 1 && Minecraft.getInstance().screen == null) Cps.click(info.button());
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void mvclient$zoomScroll(long window, double dx, double dy, CallbackInfo ci) {
		if (Minecraft.getInstance().screen == null && Zoom.scroll(dy)) ci.cancel();
	}
}
