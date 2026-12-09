package io.github.mvclient.ui;

import io.github.mvclient.Config;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** MV colours and the small pixel-art drawing helpers shared by the HUD and the menus. */
public final class Theme {
	private Theme() {}

	public static final int BG = 0xF00B0E17;
	public static final int PANEL = 0xF2121624;
	public static final int PANEL_2 = 0xFF181D2E;
	public static final int CARD = 0xFF151A29;
	public static final int CARD_HOVER = 0xFF1C2236;
	public static final int BORDER = 0xFF262B3D;
	public static final int BORDER_HI = 0xFF3A4160;
	public static final int TEXT = 0xFFE9ECF5;
	public static final int MUTED = 0xFF8A90A6;
	public static final int DIM = 0xFF5D6378;
	public static final int AMETHYST = 0xFFA98BFF;
	public static final int EMERALD = 0xFF3EE6A0;
	public static final int GOLD = 0xFFFFCF5A;
	public static final int RED = 0xFFFF6B6B;

	/** Accent colours the player can pick for the HUD. The last entry is "chroma". */
	public static final int[] ACCENTS = {0xFFA98BFF, 0xFF3EE6A0, 0xFFFFCF5A, 0xFF6EC1FF, 0xFFFF9BD2, 0xFFF2F4FA, 0};
	public static final String[] ACCENT_KEYS = {"amethyst", "emerald", "gold", "aqua", "rose", "white", "chroma"};

	public static int accent() {
		int i = Mth.clamp(Config.get().accent, 0, ACCENTS.length - 1);
		if (ACCENTS[i] != 0) return ACCENTS[i];
		float hue = (System.currentTimeMillis() % 4000L) / 4000f;
		return 0xFF000000 | Mth.hsvToRgb(hue, 0.55f, 1f);
	}

	public static int alpha(int color, float a) {
		int base = (color >>> 24) & 0xFF;
		return ((int) (base * Mth.clamp(a, 0f, 1f)) << 24) | (color & 0xFFFFFF);
	}

	public static int mix(int a, int b, float t) {
		t = Mth.clamp(t, 0f, 1f);
		int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
			| ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	/** A box with 1-pixel notched corners: the Minecraft way to round a rectangle. */
	public static void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
		if (w < 3 || h < 3) { g.fill(x, y, x + w, y + h, fill); return; }
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
		if ((border >>> 24) == 0) {
			g.fill(x + 1, y, x + w - 1, y + 1, fill);
			g.fill(x + 1, y + h - 1, x + w - 1, y + h, fill);
			g.fill(x, y + 1, x + 1, y + h - 1, fill);
			g.fill(x + w - 1, y + 1, x + w, y + h - 1, fill);
			return;
		}
		g.fill(x + 1, y, x + w - 1, y + 1, border);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
		g.fill(x, y + 1, x + 1, y + h - 1, border);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
	}

	/** Horizontal two-colour gradient made of 1-pixel columns. */
	public static void hGradient(GuiGraphics g, int x, int y, int w, int h, int left, int right) {
		for (int i = 0; i < w; i++) g.fill(x + i, y, x + i + 1, y + h, mix(left, right, w <= 1 ? 0 : i / (float) (w - 1)));
	}

	private static final String[] M = {"X...X", "XX.XX", "X.X.X", "X...X", "X...X", "X...X", "X...X"};
	private static final String[] V = {"X...X", "X...X", "X...X", "X...X", ".X.X.", ".X.X.", "..X.."};

	/** The MV pixel logo, 11 x 7 cells. */
	public static void logo(GuiGraphics g, int x, int y, int cell, float alpha) {
		for (int r = 0; r < 7; r++) {
			String row = M[r] + "." + V[r];
			for (int c = 0; c < row.length(); c++) {
				if (row.charAt(c) != 'X') continue;
				float t = (c + r * 0.6f) / 14f;
				int col = t < 0.5f ? mix(0xFFC3A6FF, 0xFF8F7DFF, t * 2) : mix(0xFF8F7DFF, 0xFF3EE6A0, (t - 0.5f) * 2);
				g.fill(x + c * cell, y + r * cell, x + (c + 1) * cell, y + (r + 1) * cell, alpha(col, alpha));
			}
		}
	}

	/** Pixel toggle switch, 20 x 10. {@code t} animates from 0 (off) to 1 (on). */
	public static void toggle(GuiGraphics g, int x, int y, float t, boolean hover) {
		int track = mix(0xFF2A3045, EMERALD, t);
		panel(g, x, y, 20, 10, track, hover ? BORDER_HI : 0);
		int kx = x + 1 + Math.round(10 * t);
		panel(g, kx, y + 1, 9, 8, 0xFFF4F6FB, 0);
		g.fill(kx + 1, y + 7, kx + 8, y + 8, 0xFFC9CEDD);
	}

	public static void text(GuiGraphics g, Font f, String s, int x, int y, int color) {
		g.drawString(f, s, x, y, color, false);
	}

	public static void textShadow(GuiGraphics g, Font f, String s, int x, int y, int color) {
		g.drawString(f, s, x, y, color, true);
	}

	public static void centered(GuiGraphics g, Font f, String s, int cx, int y, int color) {
		g.drawString(f, s, cx - f.width(s) / 2, y, color, false);
	}

	public static float ease(float t) {
		t = Mth.clamp(t, 0f, 1f);
		return 1f - (float) Math.pow(1f - t, 3);
	}

	/** Shortens text with "…" so it fits in {@code max} pixels. */
	public static String fit(Font f, String s, int max) {
		if (f.width(s) <= max) return s;
		String ell = "…";
		while (!s.isEmpty() && f.width(s + ell) > max) s = s.substring(0, s.length() - 1);
		return s + ell;
	}
}
