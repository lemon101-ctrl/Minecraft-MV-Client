package io.github.mvclient.feature;

import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Small message shown for a few seconds at the top of the screen. */
public final class Notify {
	private Notify() {}
	private static String text;
	private static long until;

	public static void show(String message) {
		text = message;
		until = System.currentTimeMillis() + 2800;
	}

	public static void render(GuiGraphics g, Minecraft mc) {
		if (text == null) return;
		long left = until - System.currentTimeMillis();
		if (left <= 0) { text = null; return; }
		float a = Math.min(1f, left / 400f);
		int w = mc.font.width(text) + 16, x = (g.guiWidth() - w) / 2, y = 30;
		Theme.panel(g, x, y, w, 16, Theme.alpha(0xE0101522, a), Theme.alpha(Theme.accent(), a));
		g.drawString(mc.font, text, x + 8, y + 4, Theme.alpha(0xFFFFFFFF, Math.max(0.05f, a)), false);
	}
}
