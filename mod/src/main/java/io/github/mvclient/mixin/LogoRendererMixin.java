package io.github.mvclient.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the MV logo instead of the Minecraft one, on the title screen only (the credits keep Mojang's). */
@Mixin(LogoRenderer.class)
abstract class LogoRendererMixin {
	private static final Identifier MV_LOGO = Identifier.fromNamespaceAndPath("mvclient", "textures/gui/title.png");
	private static final int W = 256, H = 70;

	@Shadow @Final private boolean keepLogoThroughFade;

	@Inject(method = "renderLogo(Lnet/minecraft/client/gui/GuiGraphics;IFI)V", at = @At("HEAD"), cancellable = true)
	private void mvclient$logo(GuiGraphics g, int screenWidth, float alpha, int top, CallbackInfo ci) {
		if (!(Minecraft.getInstance().screen instanceof TitleScreen)) return;
		int color = ARGB.white(keepLogoThroughFade ? 1.0F : alpha);
		// The Minecraft logo plus "Java Edition" is about 51 units tall from `top`; ours is 70, so it starts a bit higher.
		g.blit(RenderPipelines.GUI_TEXTURED, MV_LOGO, screenWidth / 2 - W / 2, top - 12, 0.0F, 0.0F, W, H, W, H, color);
		ci.cancel();
	}
}
