package io.github.mvclient.ui;

import io.github.mvclient.Config;
import io.github.mvclient.T;
import io.github.mvclient.hud.Hud;
import io.github.mvclient.hud.HudElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Drag HUD elements around, scroll to resize, right-click to reset. Snaps to edges and centre lines. */
public final class HudEditorScreen extends Screen {
	private static final int SNAP = 4;
	private final Screen parent;
	private final Ui ui = new Ui();
	private HudElement dragging;
	private double offX, offY;
	private boolean snapX, snapY;

	public HudEditorScreen(Screen parent) {
		super(Component.literal("MV HUD"));
		this.parent = parent;
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
		g.fill(0, 0, width, height, 0x40000000);
	}

	private HudElement at(double x, double y) {
		for (int i = Hud.ELEMENTS.size() - 1; i >= 0; i--) {
			HudElement e = Hud.ELEMENTS.get(i);
			if (!e.module.on()) continue;
			int[] r = Hud.rect(e, width, height);
			if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) return e;
		}
		return null;
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		ui.begin(mx, my);
		// guides
		if (dragging != null && snapX) g.fill(width / 2, 0, width / 2 + 1, height, Theme.alpha(Theme.EMERALD, 0.7f));
		if (dragging != null && snapY) g.fill(0, height / 2, width, height / 2 + 1, Theme.alpha(Theme.EMERALD, 0.7f));
		HudElement hover = dragging != null ? dragging : at(mx, my);
		for (HudElement e : Hud.ELEMENTS) {
			if (!e.module.on()) continue;
			Hud.draw(g, e, true);
			int[] r = Hud.rect(e, width, height);
			int col = e == hover ? Theme.accent() : 0x70FFFFFF;
			outline(g, r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2, col);
		}
		if (hover != null) {
			int[] r = Hud.rect(hover, width, height);
			String name = T.t("module." + hover.module.id) + "  " + Math.round(hover.pos().scale * 100) + "%";
			int tw = font.width(name) + 8;
			int tx = Mth.clamp(r[0], 2, width - tw - 2);
			int ty = r[1] > 14 ? r[1] - 13 : r[1] + r[3] + 2;
			Theme.panel(g, tx, ty, tw, 12, 0xE0101522, 0);
			g.drawString(font, name, tx + 4, ty + 2, Theme.TEXT, false);
		}
		// hint + toolbar
		String hint = T.t("editor.hint");
		int hw = font.width(hint) + 16;
		Theme.panel(g, (width - hw) / 2, height / 2 - 40, hw, 16, 0xC0101522, 0);
		g.drawString(font, hint, (width - hw) / 2 + 8, height / 2 - 36, Theme.MUTED, false);

		int bw = 84, gap = 6, total = bw * 3 + gap * 2, bx = (width - total) / 2, by = height / 2 - 18;
		toolbarButton(g, bx, by, bw, T.t("editor.done"), true, this::onClose);
		toolbarButton(g, bx + bw + gap, by, bw, T.t("hud.reset"), false, () -> {
			for (HudElement e : Hud.ELEMENTS) e.resetPos();
			Config.save();
		});
		toolbarButton(g, bx + (bw + gap) * 2, by, bw, T.t("editor.menu"), false, () -> minecraft.setScreen(new MenuScreen(MenuScreen.Page.HUD)));
		super.render(g, mx, my, pt);
	}

	private void toolbarButton(GuiGraphics g, int x, int y, int w, String label, boolean primary, Runnable action) {
		boolean hov = ui.hover(x, y, w, 18);
		int fill = primary ? (hov ? 0xFF5BF0B4 : Theme.EMERALD) : (hov ? Theme.CARD_HOVER : 0xE0151A29);
		Theme.panel(g, x, y, w, 18, fill, primary ? 0 : (hov ? Theme.BORDER_HI : Theme.BORDER));
		String s = Theme.fit(font, label, w - 8);
		g.drawString(font, s, x + (w - font.width(s)) / 2, y + 5, primary ? 0xFF07130E : Theme.TEXT, false);
		ui.on(x, y, w, 18, action);
	}

	private static void outline(GuiGraphics g, int x, int y, int w, int h, int col) {
		for (int i = 0; i < w; i += 4) {
			g.fill(x + i, y, Math.min(x + i + 2, x + w), y + 1, col);
			g.fill(x + i, y + h - 1, Math.min(x + i + 2, x + w), y + h, col);
		}
		for (int i = 0; i < h; i += 4) {
			g.fill(x, y + i, x + 1, Math.min(y + i + 2, y + h), col);
			g.fill(x + w - 1, y + i, x + w, Math.min(y + i + 2, y + h), col);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (e.button() == 0 && ui.click(e.x(), e.y(), 0)) return true;
		HudElement el = at(e.x(), e.y());
		if (el == null) return super.mouseClicked(e, doubleClick);
		if (e.button() == 1) {
			el.resetPos();
			Config.save();
			return true;
		}
		if (e.button() == 0) {
			int[] r = Hud.rect(el, width, height);
			dragging = el;
			offX = e.x() - r[0];
			offY = e.y() - r[1];
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (dragging == null) return super.mouseDragged(e, dx, dy);
		int[] r = Hud.rect(dragging, width, height);
		double nx = e.x() - offX, ny = e.y() - offY;
		Config.HudPos p = dragging.pos();
		int freeX = Math.max(1, width - r[2]), freeY = Math.max(1, height - r[3]);
		snapX = Math.abs(nx + r[2] / 2.0 - width / 2.0) < SNAP;
		snapY = Math.abs(ny + r[3] / 2.0 - height / 2.0) < SNAP;
		if (snapX) nx = (width - r[2]) / 2.0;
		if (snapY) ny = (height - r[3]) / 2.0;
		if (nx < SNAP) nx = 0;
		if (ny < SNAP) ny = 0;
		if (nx > freeX - SNAP) nx = freeX;
		if (ny > freeY - SNAP) ny = freeY;
		p.x = (float) Mth.clamp(nx / freeX, 0, 1);
		p.y = (float) Mth.clamp(ny / freeY, 0, 1);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (dragging != null) {
			dragging = null;
			snapX = snapY = false;
			Config.save();
			return true;
		}
		return super.mouseReleased(e);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		HudElement el = at(x, y);
		if (el == null) return false;
		Config.HudPos p = el.pos();
		p.scale = Mth.clamp(Math.round((p.scale + (dy > 0 ? 0.1f : -0.1f)) * 10) / 10f, 0.5f, 2.5f);
		Config.save();
		return true;
	}

	@Override
	public void onClose() {
		Config.save();
		minecraft.setScreen(parent instanceof MenuScreen ? new MenuScreen(MenuScreen.Page.HUD) : null);
	}
}
