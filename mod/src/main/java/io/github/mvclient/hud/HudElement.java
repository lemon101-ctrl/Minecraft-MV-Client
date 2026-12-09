package io.github.mvclient.hud;

import io.github.mvclient.Config;
import io.github.mvclient.Module;
import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** One movable HUD block. It draws itself at (0, 0) and reports its size. */
public abstract class HudElement {
	public final Module module;
	final float defX, defY;
	public int w = 40, h = 12;

	protected HudElement(Module module, float defX, float defY) {
		this.module = module;
		this.defX = defX;
		this.defY = defY;
	}

	/** False when there is nothing to show right now (the editor still shows a preview). */
	public boolean hasContent(Minecraft mc) { return true; }

	/** Draws at (0, 0). {@code preview} is true in the HUD editor, where sample data may be shown. */
	public abstract void render(GuiGraphics g, Minecraft mc, boolean preview);

	public Config.HudPos pos() {
		return Config.get().hud.computeIfAbsent(module.id, k -> new Config.HudPos(defX, defY));
	}

	public void resetPos() {
		Config.get().hud.put(module.id, new Config.HudPos(defX, defY));
	}

	// ---- shared drawing -------------------------------------------------

	protected static final int PAD = 4;

	protected static void bg(GuiGraphics g, int w, int h) {
		if (Config.get().hudBackground) Theme.panel(g, 0, 0, w, h, 0x8C000000, 0);
	}

	protected static void str(GuiGraphics g, Font f, String s, int x, int y, int color) {
		g.drawString(f, s, x, y, color, Config.get().hudShadow);
	}

	/** The classic MV box: "value label", value in white and label in the accent colour. */
	protected void valueBox(GuiGraphics g, Font f, String value, String label) {
		int vw = f.width(value);
		int lw = label.isEmpty() ? 0 : f.width(label) + 3;
		w = Math.max(48, vw + lw + PAD * 2 + 2);
		h = 9 + PAD * 2 - 1;
		bg(g, w, h);
		int x = (w - vw - lw) / 2 + 1;
		str(g, f, value, x, PAD, 0xFFFFFFFF);
		if (lw > 0) str(g, f, label, x + vw + 3, PAD, Theme.accent());
	}

	/** Several lines of "label value". */
	protected void lines(GuiGraphics g, Font f, String[][] rows) {
		int lw = 0, vw = 0;
		for (String[] r : rows) { lw = Math.max(lw, f.width(r[0])); vw = Math.max(vw, f.width(r[1])); }
		w = lw + vw + 6 + PAD * 2;
		h = rows.length * 10 + PAD * 2 - 1;
		bg(g, w, h);
		for (int i = 0; i < rows.length; i++) {
			str(g, f, rows[i][0], PAD, PAD + i * 10, Theme.accent());
			str(g, f, rows[i][1], PAD + lw + 6, PAD + i * 10, 0xFFFFFFFF);
		}
	}
}
