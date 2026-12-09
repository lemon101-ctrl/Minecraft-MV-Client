package io.github.mvclient.ui;

import io.github.mvclient.Config;
import io.github.mvclient.MVClient;
import io.github.mvclient.Module;
import io.github.mvclient.T;
import io.github.mvclient.feature.Benchmark;
import io.github.mvclient.feature.FrameStats;
import io.github.mvclient.feature.PerfMods;
import io.github.mvclient.feature.VideoPresets;
import io.github.mvclient.feature.Profiles;
import io.github.mvclient.feature.Shaders;
import io.github.mvclient.feature.Waypoints;
import io.github.mvclient.feature.Zoom;
import io.github.mvclient.hud.Hud;
import io.github.mvclient.hud.HudElement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The MV menu (Right Shift). Everything is drawn by hand in the MV style with the Minecraft font. */
public final class MenuScreen extends Screen {
	public enum Page { HUD, MODS, SHADERS, MAP, BENCHMARK, PROFILES, PERFORMANCE }

	private static Page lastPage = Page.HUD;
	private Page page;
	private final Ui ui = new Ui();
	private final Map<String, Float> anim = new HashMap<>();
	private long openedAt;
	private float scroll, scrollTarget;
	private int contentHeight;

	private String tooltip;
	private EditBox edit;
	private Consumer<String> editCommit;
	private Object editOwner;

	// layout
	private int px, py, pw, ph;
	private static final int SIDE = 98, HEAD = 30;

	public MenuScreen(Page page) {
		super(Component.literal("MV Client"));
		this.page = page == null ? lastPage : page;
	}

	@Override
	protected void init() {
		pw = Math.min(440, width - 16);
		ph = Math.min(268, height - 16);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		if (openedAt == 0) openedAt = System.currentTimeMillis();
		if (edit != null) { removeWidget(edit); edit = null; editCommit = null; editOwner = null; }
	}

	@Override public boolean isPauseScreen() { return true; }

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
		// Plain dim instead of blur: blur costs FPS on weak PCs.
		g.fill(0, 0, width, height, 0xA0050710);
	}

	@Override
	public void onClose() {
		commitEdit();
		Config.save();
		lastPage = page;
		super.onClose();
	}

	// ------------------------------------------------------------------ render

	@Override
	public void render(GuiGraphics g, int mx, int my, float pt) {
		ui.begin(mx, my);
		tooltip = null;
		Font f = font;
		float t = Theme.ease((System.currentTimeMillis() - openedAt) / 220f);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(0, Math.round((1 - t) * 10));

		Theme.panel(g, px - 1, py - 1, pw + 2, ph + 2, 0x60000000, 0);
		Theme.panel(g, px, py, pw, ph, Theme.PANEL, Theme.BORDER);
		Theme.hGradient(g, px + 1, py, pw - 2, 1, Theme.AMETHYST, Theme.EMERALD);

		// header
		Theme.logo(g, px + 10, py + 8, 2, 1f);
		g.drawString(f, Component.literal("MV CLIENT").withStyle(ChatFormatting.BOLD), px + 40, py + 8, Theme.TEXT, false);
		g.drawString(f, "v" + MVClient.VERSION.split("\\+")[0], px + 40, py + 18, Theme.DIM, false);
		int cbx = px + pw - 22, cby = py + 8;
		boolean ch = ui.hover(cbx, cby, 14, 14);
		Theme.panel(g, cbx, cby, 14, 14, ch ? Theme.CARD_HOVER : Theme.CARD, ch ? Theme.BORDER_HI : Theme.BORDER);
		g.drawString(f, "✕", cbx + 4, cby + 3, ch ? Theme.TEXT : Theme.MUTED, false);
		ui.on(cbx, cby, 14, 14, this::onClose);
		g.fill(px + 1, py + HEAD - 1, px + pw - 1, py + HEAD, Theme.BORDER);

		// sidebar
		g.fill(px + SIDE - 1, py + HEAD, px + SIDE, py + ph - 1, Theme.BORDER);
		int y = py + HEAD + 6;
		for (Page p : Page.values()) {
			boolean sel = p == page, hov = ui.hover(px + 5, y, SIDE - 11, 17);
			if (sel || hov) Theme.panel(g, px + 5, y, SIDE - 11, 17, sel ? Theme.CARD_HOVER : Theme.CARD, 0);
			if (sel) g.fill(px + 5, y + 3, px + 7, y + 14, Theme.accent());
			g.drawString(f, Theme.fit(f, T.t("page." + p.name().toLowerCase()), SIDE - 26), px + 12, y + 5, sel ? Theme.TEXT : Theme.MUTED, false);
			final Page target = p;
			ui.on(px + 5, y, SIDE - 11, 17, () -> go(target));
			y += 19;
		}
		button(g, px + 5, py + ph - 26, SIDE - 11, 18, T.t("hud.edit"), Style.PRIMARY, true,
			() -> minecraft.setScreen(new HudEditorScreen(this)));

		// content
		int cx = px + SIDE + 10, cy = py + HEAD + 8, cw = pw - SIDE - 20, chh = ph - HEAD - 12;
		scroll += (scrollTarget - scroll) * 0.35f;
		if (Math.abs(scrollTarget - scroll) < 0.5f) scroll = scrollTarget;
		g.enableScissor(cx - 2, cy - 2, cx + cw + 2, cy + chh + 2);
		ui.clip(cx - 2, cy - 2, cw + 4, chh + 4);
		ui.dy = -Math.round(scroll);
		pose.pushMatrix();
		pose.translate(0, -Math.round(scroll));
		int end = switch (page) {
			case HUD -> pageHud(g, cx, cy, cw);
			case MODS -> pageMods(g, cx, cy, cw);
			case SHADERS -> pageShaders(g, cx, cy, cw);
			case MAP -> pageMap(g, cx, cy, cw);
			case BENCHMARK -> pageBenchmark(g, cx, cy, cw);
			case PROFILES -> pageProfiles(g, cx, cy, cw);
			case PERFORMANCE -> pagePerformance(g, cx, cy, cw);
		};
		pose.popMatrix();
		ui.unclip();
		g.disableScissor();
		contentHeight = end - cy;
		float max = Math.max(0, contentHeight - chh);
		scrollTarget = Mth.clamp(scrollTarget, 0, max);
		if (max > 0) {
			int bh = Math.max(16, Math.round(chh * chh / (float) contentHeight));
			int by = cy + Math.round((chh - bh) * (scroll / max));
			g.fill(px + pw - 6, cy, px + pw - 4, cy + chh, 0x20FFFFFF);
			g.fill(px + pw - 6, by, px + pw - 4, by + bh, Theme.alpha(Theme.accent(), 0.8f));
		}
		if (edit != null) {
			// keep the text box glued to the row it edits
			edit.setY(edit.getY() - Math.round(scroll) + 0);
		}
		pose.popMatrix();
		super.render(g, mx, my, pt);
		if (edit != null) edit.setY(edit.getY() + Math.round(scroll));
		if (tooltip != null) g.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
	}

	private void go(Page p) {
		commitEdit();
		page = p;
		scroll = scrollTarget = 0;
	}

	// ------------------------------------------------------------------ pages

	private int title(GuiGraphics g, int x, int y, int w, String key) {
		g.drawString(font, Component.literal(T.t("page." + key)).withStyle(ChatFormatting.BOLD), x, y, Theme.TEXT, false);
		int ty = y + 13;
		for (var line : font.split(Component.literal(T.t("page." + key + ".desc")), w)) {
			g.drawString(font, line, x, ty, Theme.MUTED, false);
			ty += 10;
		}
		return ty + 6;
	}

	private int section(GuiGraphics g, int x, int y, int w, String text) {
		g.drawString(font, text.toUpperCase(), x, y + 4, Theme.DIM, false);
		int tw = font.width(text.toUpperCase());
		g.fill(x + tw + 6, y + 8, x + w, y + 9, Theme.BORDER);
		return y + 18;
	}

	private int moduleGrid(GuiGraphics g, int x, int y, int w, List<Module> mods) {
		int gap = 6, cw = (w - gap) / 2, chh = 34;
		for (int i = 0; i < mods.size(); i++) {
			Module m = mods.get(i);
			int cx = x + (i % 2) * (cw + gap), cy = y + (i / 2) * (chh + gap);
			toggleCard(g, cx, cy, cw, chh, T.t("module." + m.id), T.t("module." + m.id + ".desc"), m.on(), m.id,
				() -> { Config.get().set(m, !m.on()); Config.save(); });
		}
		return y + ((mods.size() + 1) / 2) * (chh + gap);
	}

	private int pageHud(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "hud");
		List<Module> mods = new ArrayList<>(Module.in(Module.Category.HUD));
		mods.remove(Module.MINIMAP);
		mods.remove(Module.COMPASS);
		y = moduleGrid(g, x, y, w, mods);
		y = section(g, x, y + 4, w, T.t("section.style"));
		Config c = Config.get();
		int ai = Mth.clamp(c.accent, 0, Theme.ACCENTS.length - 1);
		y = optionRow(g, x, y, w, T.t("opt.accent"), T.t("color." + Theme.ACCENT_KEYS[ai]), Theme.accent(),
			() -> { c.accent = (ai + 1) % Theme.ACCENTS.length; Config.save(); });
		y = toggleRow(g, x, y, w, T.t("opt.background"), c.hudBackground, "bg", () -> c.hudBackground = !c.hudBackground);
		y = toggleRow(g, x, y, w, T.t("opt.shadow"), c.hudShadow, "shadow", () -> c.hudShadow = !c.hudShadow);
		y += 4;
		int bw = (w - 6) / 2;
		button(g, x, y, bw, 20, T.t("hud.edit"), Style.PRIMARY, true, () -> minecraft.setScreen(new HudEditorScreen(this)));
		button(g, x + bw + 6, y, w - bw - 6, 20, T.t("hud.reset"), Style.NORMAL, true, () -> {
			for (HudElement e : Hud.ELEMENTS) e.resetPos();
			Config.save();
		});
		return y + 24;
	}

	private int pageMods(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "mods");
		y = moduleGrid(g, x, y, w, Module.in(Module.Category.MODS));
		Config c = Config.get();
		y = section(g, x, y + 4, w, T.t("module.zoom"));
		float[] levels = {2f, 3f, 4f, 6f, 8f, 12f};
		int li = 0;
		for (int i = 0; i < levels.length; i++) if (Math.abs(levels[i] - c.zoomLevel) < 0.3f) li = i;
		final int cur = li;
		y = optionRow(g, x, y, w, T.t("opt.zoom_level"), (int) levels[li] + "×", 0,
			() -> { c.zoomLevel = levels[(cur + 1) % levels.length]; Config.save(); });
		y = toggleRow(g, x, y, w, T.t("opt.zoom_smooth"), c.zoomSmooth, "zsmooth", () -> c.zoomSmooth = !c.zoomSmooth);
		y = section(g, x, y + 4, w, T.t("section.keys"));
		y = infoRow(g, x, y, w, T.t("key.menu"), keyName("key.mvclient.menu"));
		y = infoRow(g, x, y, w, T.t("key.zoom"), Zoom.key == null ? "C" : Zoom.key.getTranslatedKeyMessage().getString());
		y = infoRow(g, x, y, w, T.t("key.waypoint"), keyName("key.mvclient.waypoint"));
		g.drawString(font, T.t("key.hint"), x, y + 2, Theme.DIM, false);
		return y + 14;
	}

	private static String keyName(String id) {
		var km = net.minecraft.client.KeyMapping.get(id);
		return km == null ? "?" : km.getTranslatedKeyMessage().getString();
	}

	private int pageShaders(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "shaders");
		if (!Shaders.available()) {
			Theme.panel(g, x, y, w, 40, Theme.CARD, Theme.BORDER);
			int ty = y + 8;
			for (var line : font.split(Component.literal(T.t("shader.noiris")), w - 16)) {
				g.drawString(font, line, x + 8, ty, Theme.MUTED, false);
				ty += 10;
			}
			return y + 44;
		}
		Shaders.Preset current = Shaders.current(), busy = Shaders.busy();
		if (current == null && busy == null) {
			// The player's own pack (chosen in Iris): say so instead of marking a preset as active.
			g.drawString(font, Theme.fit(font, "✔ " + T.t("shader.custom") + " · " + Shaders.packName(), w), x, y + 2, Theme.EMERALD, false);
			y += 14;
		}
		int gap = 6, cw = (w - gap) / 2, chh = 58;
		Shaders.Preset[] all = Shaders.Preset.values();
		for (int i = 0; i < all.length; i++) {
			Shaders.Preset p = all[i];
			int cx = x + (i % 2) * (cw + gap), cy = y + (i / 2) * (chh + gap);
			boolean active = p == current && busy == null, hov = ui.hover(cx, cy, cw, chh);
			Theme.panel(g, cx, cy, cw, chh, hov ? Theme.CARD_HOVER : Theme.CARD, active ? Theme.EMERALD : hov ? Theme.BORDER_HI : Theme.BORDER);
			g.drawString(font, Component.literal(T.t("shader." + p.key())).withStyle(ChatFormatting.BOLD), cx + 8, cy + 7, Theme.TEXT, false);
			g.drawString(font, Theme.fit(font, p == Shaders.Preset.OFF ? T.t("shader.off.desc") : p.packName, cw - 16), cx + 8, cy + 19, Theme.MUTED, false);
			// FPS cost: 0-3 bars
			String cost = T.t("shader.cost");
			g.drawString(font, cost, cx + 8, cy + 31, Theme.DIM, false);
			int bx = cx + 12 + font.width(cost);
			for (int b = 0; b < 3; b++) {
				int col = b < p.cost ? (p.cost == 1 ? Theme.EMERALD : p.cost == 2 ? Theme.GOLD : Theme.RED) : 0xFF2A3045;
				g.fill(bx + b * 7, cy + 31, bx + b * 7 + 5, cy + 38, col);
			}
			String status;
			int sc;
			if (busy == p) {
				status = T.t("shader.downloading", Math.round(Shaders.progress() * 100));
				sc = Theme.GOLD;
				g.fill(cx + 8, cy + chh - 6, cx + cw - 8, cy + chh - 4, 0xFF2A3045);
				Theme.hGradient(g, cx + 8, cy + chh - 6, Math.round((cw - 16) * Shaders.progress()), 2, Theme.AMETHYST, Theme.EMERALD);
			} else if (active) {
				status = "✔ " + T.t("shader.active");
				sc = Theme.EMERALD;
			} else {
				status = T.t("shader.use");
				sc = hov ? Theme.TEXT : Theme.MUTED;
			}
			g.drawString(font, status, cx + 8, cy + 43, sc, false);
			if (busy == null) ui.on(cx, cy, cw, chh, () -> Shaders.choose(p));
		}
		y += ((all.length + 1) / 2) * (chh + gap);
		if (Shaders.error() != null) {
			g.drawString(font, Shaders.error(), x, y + 2, Theme.RED, false);
			y += 14;
		}
		for (var line : font.split(Component.literal(T.t("shader.credits")), w)) {
			g.drawString(font, line, x, y + 2, Theme.DIM, false);
			y += 10;
		}
		return y + 6;
	}

	private int pageMap(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "map");
		y = moduleGrid(g, x, y, w, List.of(Module.MINIMAP, Module.COMPASS));
		Config c = Config.get();
		int[] sizes = {64, 80, 96, 112, 128, 160};
		int si = 2;
		for (int i = 0; i < sizes.length; i++) if (sizes[i] == c.minimapSize) si = i;
		final int cur = si;
		y = optionRow(g, x, y, w, T.t("opt.map_size"), String.valueOf(c.minimapSize), 0,
			() -> c.minimapSize = sizes[(cur + 1) % sizes.length]);
		y = optionRow(g, x, y, w, T.t("opt.map_zoom"), T.t(c.minimapZoom == 1 ? "opt.near" : "opt.far"), 0,
			() -> c.minimapZoom = c.minimapZoom == 1 ? 2 : 1);
		y = optionRow(g, x, y, w, T.t("opt.map_shape"), T.t(c.minimapCircle ? "opt.circle" : "opt.square"), 0,
			() -> c.minimapCircle = !c.minimapCircle);
		y = toggleRow(g, x, y, w, T.t("opt.map_rotate"), c.minimapRotate, "rot", () -> c.minimapRotate = !c.minimapRotate);
		y = toggleRow(g, x, y, w, T.t("opt.death_waypoints"), c.deathWaypoints, "death", () -> c.deathWaypoints = !c.deathWaypoints);

		y = section(g, x, y + 4, w, T.t("section.waypoints"));
		if (minecraft.player == null) {
			g.drawString(font, T.t("waypoint.noworld"), x, y, Theme.MUTED, false);
			return y + 14;
		}
		button(g, x, y, w, 18, "+ " + T.t("waypoint.add", keyName("key.mvclient.waypoint")), Style.PRIMARY, true, () -> {
			Config.Waypoint wp = Waypoints.addHere(minecraft);
			if (wp != null) startEdit(wp, wp.name, s -> wp.name = s);
		});
		y += 24;
		List<Config.Waypoint> list = Waypoints.list(minecraft);
		if (list.isEmpty()) {
			g.drawString(font, T.t("waypoint.none"), x, y, Theme.MUTED, false);
			return y + 14;
		}
		for (Config.Waypoint wp : new ArrayList<>(list)) {
			boolean hov = ui.hover(x, y, w, 22);
			Theme.panel(g, x, y, w, 22, hov ? Theme.CARD_HOVER : Theme.CARD, 0);
			// colour swatch (click to change)
			Theme.panel(g, x + 5, y + 5, 12, 12, wp.color, 0xFF000000);
			ui.on(x + 5, y + 5, 12, 12, () -> {
				int idx = 0;
				for (int i = 0; i < Waypoints.COLORS.length; i++) if (Waypoints.COLORS[i] == wp.color) idx = i;
				wp.color = Waypoints.COLORS[(idx + 1) % Waypoints.COLORS.length];
				Config.save();
			});
			double dist = Math.sqrt(minecraft.player.distanceToSqr(wp.x + 0.5, minecraft.player.getY(), wp.z + 0.5));
			String coords = wp.x + " " + wp.y + " " + wp.z + "  ·  " + (int) dist + "m";
			int nameW = w - 60 - font.width(coords);
			if (editOwner == wp) {
				placeEdit(x + 22, y + 4, Math.max(60, nameW), 14);
			} else {
				g.drawString(font, Theme.fit(font, wp.name, Math.max(30, nameW)), x + 22, y + 7, wp.visible ? Theme.TEXT : Theme.DIM, false);
				ui.on(x + 22, y, Math.max(30, nameW), 22, () -> startEdit(wp, wp.name, s -> wp.name = s));
			}
			g.drawString(font, coords, x + w - 46 - font.width(coords), y + 7, Theme.MUTED, false);
			iconButton(g, x + w - 40, y + 4, wp.visible ? "◉" : "○", wp.visible ? Theme.EMERALD : Theme.DIM, () -> { wp.visible = !wp.visible; Config.save(); });
			iconButton(g, x + w - 20, y + 4, "✕", Theme.RED, () -> { list.remove(wp); Config.save(); });
			y += 24;
		}
		return y + 4;
	}

	private int pageBenchmark(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "benchmark");
		Config c = Config.get();
		boolean inWorld = minecraft.player != null;
		button(g, x, y, w, 24, "▶  " + T.t("bench.start"), Style.PRIMARY, inWorld && !Benchmark.running(), () -> Benchmark.start(minecraft));
		y += 28;
		if (!inWorld) {
			g.drawString(font, T.t("bench.noworld"), x, y, Theme.MUTED, false);
			y += 14;
		}
		int[] secs = {10, 20, 30, 60};
		int si = 1;
		for (int i = 0; i < secs.length; i++) if (secs[i] == c.benchSeconds) si = i;
		final int cur = si;
		y = optionRow(g, x, y, w, T.t("opt.bench_duration"), c.benchSeconds + " s", 0, () -> c.benchSeconds = secs[(cur + 1) % secs.length]);
		y = toggleRow(g, x, y, w, T.t("opt.bench_rotate"), c.benchRotate, "brot", () -> c.benchRotate = !c.benchRotate);

		if (c.benchmarks.isEmpty()) {
			y = section(g, x, y + 4, w, T.t("section.results"));
			g.drawString(font, T.t("bench.none"), x, y, Theme.MUTED, false);
			return y + 14;
		}
		Config.BenchResult r = c.benchmarks.get(0);
		y = section(g, x, y + 4, w, T.t("section.last_result"));
		int cardH = 92;
		Theme.panel(g, x, y, w, cardH, Theme.CARD, Theme.BORDER);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + 10, y + 9);
		pose.scale(2.5f, 2.5f);
		g.drawString(font, String.valueOf(Math.round(r.avg)), 0, 0, Theme.TEXT, true);
		pose.popMatrix();
		int bigW = Math.round(font.width(String.valueOf(Math.round(r.avg))) * 2.5f);
		g.drawString(font, T.t("bench.avg"), x + 14 + bigW, y + 18, Theme.accent(), false);
		if (c.benchmarks.size() > 1) {
			float prev = c.benchmarks.get(1).avg;
			float d = prev <= 0 ? 0 : (r.avg - prev) / prev * 100f;
			String s = (d >= 0 ? "+" : "") + Math.round(d) + "% " + T.t("bench.vs_prev");
			g.drawString(font, s, x + w - 10 - font.width(s), y + 9, d >= 0 ? Theme.EMERALD : Theme.RED, false);
		}
		g.drawString(font, Theme.fit(font, r.label, w - 20), x + 10, y + 34, Theme.MUTED, false);
		String[][] stats = {{"1% low", fmt(r.low1)}, {"0.1% low", fmt(r.low01)}, {"min", fmt(r.min)}, {"max", fmt(r.max)}};
		int sw = (w - 20) / 4;
		for (int i = 0; i < 4; i++) {
			g.drawString(font, stats[i][1], x + 10 + i * sw, y + 47, Theme.TEXT, false);
			g.drawString(font, stats[i][0], x + 10 + i * sw, y + 57, Theme.DIM, false);
		}
		graph(g, x + 10, y + 69, w - 20, 17, r.frameMs);
		y += cardH + 6;
		if (c.benchmarks.size() > 1) {
			y = section(g, x, y, w, T.t("section.history"));
			DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
			for (int i = 1; i < c.benchmarks.size(); i++) {
				Config.BenchResult h = c.benchmarks.get(i);
				Theme.panel(g, x, y, w, 18, Theme.CARD, 0);
				String right = fmt(h.avg) + " FPS · 1% " + fmt(h.low1);
				g.drawString(font, Theme.fit(font, df.format(new Date(h.time)) + "  " + h.label, w - 20 - font.width(right)), x + 6, y + 5, Theme.MUTED, false);
				g.drawString(font, right, x + w - 6 - font.width(right), y + 5, Theme.TEXT, false);
				y += 20;
			}
		}
		button(g, x, y + 2, w, 18, T.t("bench.clear"), Style.DANGER, true, () -> { c.benchmarks.clear(); Config.save(); });
		return y + 24;
	}

	private static String fmt(float v) { return String.valueOf(Math.round(v)); }

	private void graph(GuiGraphics g, int x, int y, int w, int h, float[] ms) {
		g.fill(x, y, x + w, y + h, 0x30000000);
		if (ms == null || ms.length == 0) return;
		float worst = 0;
		for (float v : ms) worst = Math.max(worst, v);
		float top = Math.max(20f, worst);
		for (int i = 0; i < w; i++) {
			float v = ms[(int) ((long) i * ms.length / w)];
			int bh = Math.max(1, Math.round(v / top * h));
			int col = v <= 16.7f ? Theme.EMERALD : v <= 33.3f ? Theme.GOLD : Theme.RED;
			g.fill(x + i, y + h - bh, x + i + 1, y + h, Theme.alpha(col, 0.85f));
		}
	}

	private int pageProfiles(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "profiles");
		Config c = Config.get();
		String server = Profiles.server(minecraft);
		String where = server == null ? T.t("profile.noserver") : T.t("profile.server", server);
		for (var line : font.split(Component.literal(where), w)) {
			g.drawString(font, line, x, y, server == null ? Theme.MUTED : Theme.EMERALD, false);
			y += 10;
		}
		y += 4;
		button(g, x, y, w, 18, "+ " + T.t("profile.save_current"), Style.PRIMARY, true, () -> {
			int n = c.profiles.size() + 1;
			String name = T.t("profile.default_name", n);
			while (c.profiles.containsKey(name)) name = T.t("profile.default_name", ++n);
			c.profiles.put(name, Profiles.snapshot());
			Config.save();
			final String created = name;
			startEdit(created, created, s -> renameProfile(created, s));
		});
		y += 24;
		if (c.profiles.isEmpty()) {
			for (var line : font.split(Component.literal(T.t("profile.none")), w)) {
				g.drawString(font, line, x, y, Theme.MUTED, false);
				y += 10;
			}
			return y + 4;
		}
		for (String name : new ArrayList<>(c.profiles.keySet())) {
			Config.Profile p = c.profiles.get(name);
			boolean linked = server != null && name.equals(c.serverProfiles.get(server));
			int rh = 34;
			Theme.panel(g, x, y, w, rh, Theme.CARD, linked ? Theme.EMERALD : Theme.BORDER);
			long on = p.enabled.values().stream().filter(b -> b).count();
			long servers = c.serverProfiles.values().stream().filter(name::equals).count();
			String info = T.t("profile.info", on, T.t(p.shaders ? "profile.shaders_on" : "profile.shaders_off"), servers);
			int btnW = 56;
			int nameMax = w - 16 - btnW * (server != null ? 2 : 1) - 26;
			if (editOwner == name) placeEdit(x + 8, y + 4, nameMax, 13);
			else {
				g.drawString(font, Theme.fit(font, name, nameMax), x + 8, y + 7, Theme.TEXT, false);
				ui.on(x + 8, y + 4, nameMax, 13, () -> startEdit(name, name, s -> renameProfile(name, s)));
			}
			g.drawString(font, Theme.fit(font, info, nameMax), x + 8, y + 20, Theme.DIM, false);
			int bx = x + w - 8 - 18;
			iconButton(g, bx, y + 10, "✕", Theme.RED, () -> {
				c.profiles.remove(name);
				c.serverProfiles.values().removeIf(name::equals);
				Config.save();
			});
			bx -= btnW + 4;
			button(g, bx, y + 8, btnW, 18, T.t("profile.apply"), Style.NORMAL, true, () -> {
				Profiles.apply(p);
				io.github.mvclient.feature.Notify.show(T.t("profile.applied", name));
			});
			if (server != null) {
				bx -= btnW + 4;
				button(g, bx, y + 8, btnW, 18, linked ? "✔ " + T.t("profile.linked") : T.t("profile.link"), linked ? Style.PRIMARY : Style.NORMAL, true, () -> {
					if (linked) c.serverProfiles.remove(server); else c.serverProfiles.put(server, name);
					Config.save();
				});
			}
			y += rh + 4;
		}
		return y + 4;
	}

	private void renameProfile(String from, String to) {
		Config c = Config.get();
		to = to.trim();
		if (to.isEmpty() || to.equals(from) || c.profiles.containsKey(to)) return;
		Map<String, Config.Profile> copy = new java.util.LinkedHashMap<>();
		for (var e : c.profiles.entrySet()) copy.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
		c.profiles = copy;
		for (var e : c.serverProfiles.entrySet()) if (e.getValue().equals(from)) e.setValue(to);
		Config.save();
	}

	private int pagePerformance(GuiGraphics g, int x, int y, int w) {
		y = title(g, x, y, w, "performance");
		float sum = 0;
		int n = Math.min(120, FrameStats.count());
		for (int i = 0; i < n; i++) sum += FrameStats.get(FrameStats.count() - n + i);
		String now = minecraft.getFps() + " FPS  ·  " + (n == 0 ? "-" : String.format("%.1f ms", sum / n));
		Theme.panel(g, x, y, w, 20, Theme.CARD, Theme.BORDER);
		g.drawString(font, T.t("perf.now"), x + 8, y + 6, Theme.MUTED, false);
		g.drawString(font, now, x + w - 8 - font.width(now), y + 6, Theme.EMERALD, false);
		y += 26;
		y = section(g, x, y, w, T.t("section.video"));
		{
			var desc = font.split(Component.literal(T.t("perf.weak.desc")), w - 50);
			int rh = 20 + desc.size() * 10;
			boolean hov = ui.hover(x, y, w, rh), on = VideoPresets.weakPc();
			Theme.panel(g, x, y, w, rh, hov ? Theme.CARD_HOVER : Theme.CARD, on ? Theme.EMERALD : 0);
			g.drawString(font, T.t("perf.weak"), x + 8, y + 6, Theme.TEXT, false);
			for (int i = 0; i < desc.size(); i++) g.drawString(font, desc.get(i), x + 8, y + 17 + i * 10, Theme.MUTED, false);
			Theme.toggle(g, x + w - 28, y + rh / 2 - 4, animate("perf.weak", on), hov);
			ui.on(x, y, w, rh, () -> VideoPresets.setWeakPc(minecraft, !VideoPresets.weakPc()));
			y += rh + 8;
		}
		y = section(g, x, y, w, T.t("section.perf_mods"));
		boolean changed = false;
		for (PerfMods.Mod m : PerfMods.MODS) {
			boolean loaded = PerfMods.loaded(m), wanted = PerfMods.wanted(m);
			if (loaded != wanted) changed = true;
			int rh = 22;
			boolean hov = ui.hover(x, y, w, rh);
			Theme.panel(g, x, y, w, rh, hov ? Theme.CARD_HOVER : Theme.CARD, 0);
			g.drawString(font, m.name(), x + 8, y + 7, Theme.TEXT, false);
			String st = loaded ? "● " + T.t("perf.active") : "○ " + T.t("perf.not_loaded");
			g.drawString(font, st, x + 120, y + 7, loaded ? Theme.EMERALD : Theme.DIM, false);
			float a = animate("perf." + m.slug(), wanted);
			Theme.toggle(g, x + w - 28, y + 6, a, hov);
			ui.on(x, y, w, rh, () -> PerfMods.setWanted(m, !PerfMods.wanted(m)));
			y += rh + 3;
		}
		y += 4;
		for (var line : font.split(Component.literal(T.t(changed ? "perf.restart" : "perf.note")), w)) {
			g.drawString(font, line, x, y, changed ? Theme.GOLD : Theme.DIM, false);
			y += 10;
		}
		return y + 6;
	}

	// ------------------------------------------------------------------ widgets

	enum Style { PRIMARY, NORMAL, DANGER }

	private void button(GuiGraphics g, int x, int y, int w, int h, String label, Style style, boolean enabled, Runnable action) {
		boolean hov = enabled && ui.hover(x, y, w, h);
		int fill, border, text;
		switch (style) {
			case PRIMARY -> {
				fill = enabled ? (hov ? 0xFF5BF0B4 : Theme.EMERALD) : 0xFF2A3045;
				border = 0;
				text = enabled ? 0xFF07130E : Theme.DIM;
			}
			case DANGER -> {
				fill = hov ? 0xFF2A1A22 : Theme.CARD;
				border = hov ? Theme.RED : Theme.BORDER;
				text = Theme.RED;
			}
			default -> {
				fill = hov ? Theme.CARD_HOVER : Theme.CARD;
				border = hov ? Theme.BORDER_HI : Theme.BORDER;
				text = enabled ? Theme.TEXT : Theme.DIM;
			}
		}
		Theme.panel(g, x, y, w, h, fill, border);
		if (style == Style.PRIMARY && enabled) g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x40000000);
		String s = Theme.fit(font, label, w - 8);
		g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, text, false);
		if (enabled) ui.on(x, y, w, h, action);
	}

	private void iconButton(GuiGraphics g, int x, int y, String icon, int color, Runnable action) {
		boolean hov = ui.hover(x, y, 14, 14);
		if (hov) Theme.panel(g, x, y, 14, 14, Theme.PANEL_2, Theme.BORDER_HI);
		g.drawString(font, icon, x + (14 - font.width(icon)) / 2 + 1, y + 3, hov ? color : Theme.mix(color, Theme.MUTED, 0.4f), false);
		ui.on(x, y, 14, 14, action);
	}

	private float animate(String key, boolean on) {
		float target = on ? 1f : 0f;
		float v = anim.getOrDefault(key, target);
		v += (target - v) * 0.3f;
		if (Math.abs(target - v) < 0.02f) v = target;
		anim.put(key, v);
		return v;
	}

	private void toggleCard(GuiGraphics g, int x, int y, int w, int h, String title, String desc, boolean on, String key, Runnable action) {
		boolean hov = ui.hover(x, y, w, h);
		float a = animate("card." + key, on);
		Theme.panel(g, x, y, w, h, hov ? Theme.CARD_HOVER : Theme.CARD, Theme.mix(hov ? Theme.BORDER_HI : Theme.BORDER, Theme.alpha(Theme.EMERALD, 0.7f), a * 0.6f));
		g.drawString(font, Theme.fit(font, title, w - 38), x + 8, y + 7, Theme.TEXT, false);
		String shown = Theme.fit(font, desc, w - 38);
		g.drawString(font, shown, x + 8, y + 19, Theme.MUTED, false);
		Theme.toggle(g, x + w - 28, y + (h - 10) / 2, a, hov);
		if (hov && !shown.equals(desc)) tooltip = desc;
		ui.on(x, y, w, h, action);
	}

	private int toggleRow(GuiGraphics g, int x, int y, int w, String label, boolean on, String key, Runnable action) {
		boolean hov = ui.hover(x, y, w, 18);
		if (hov) Theme.panel(g, x, y, w, 18, Theme.CARD, 0);
		g.drawString(font, Theme.fit(font, label, w - 40), x + 6, y + 5, Theme.TEXT, false);
		Theme.toggle(g, x + w - 26, y + 4, animate("row." + key, on), hov);
		ui.on(x, y, w, 18, () -> { action.run(); Config.save(); });
		return y + 20;
	}

	private int optionRow(GuiGraphics g, int x, int y, int w, String label, String value, int swatch, Runnable action) {
		boolean hov = ui.hover(x, y, w, 18);
		if (hov) Theme.panel(g, x, y, w, 18, Theme.CARD, 0);
		g.drawString(font, Theme.fit(font, label, w / 2), x + 6, y + 5, Theme.TEXT, false);
		String v = value + "  ›";
		int vx = x + w - 6 - font.width(v);
		g.drawString(font, v, vx, y + 5, hov ? Theme.TEXT : Theme.MUTED, false);
		if (swatch != 0) Theme.panel(g, vx - 13, y + 4, 9, 9, swatch, 0xFF000000);
		ui.on(x, y, w, 18, () -> { action.run(); Config.save(); });
		return y + 20;
	}

	private int infoRow(GuiGraphics g, int x, int y, int w, String label, String value) {
		g.drawString(font, label, x + 6, y + 5, Theme.MUTED, false);
		int vw = font.width(value) + 10;
		Theme.panel(g, x + w - vw - 2, y + 1, vw, 15, Theme.PANEL_2, Theme.BORDER);
		g.drawString(font, value, x + w - vw + 3, y + 5, Theme.TEXT, false);
		return y + 18;
	}

	// ------------------------------------------------------------------ text editing

	private void startEdit(Object owner, String initial, Consumer<String> commit) {
		commitEdit();
		edit = new EditBox(font, 0, 0, 100, 14, Component.empty());
		edit.setMaxLength(32);
		edit.setValue(initial);
		edit.moveCursorToEnd(false);
		editCommit = commit;
		editOwner = owner;
		addRenderableWidget(edit);
		setFocused(edit);
		edit.setFocused(true);
	}

	private void placeEdit(int x, int y, int w, int h) {
		if (edit == null) return;
		edit.setX(x);
		edit.setY(y);
		edit.setWidth(w);
	}

	private void commitEdit() {
		if (edit == null) return;
		String v = edit.getValue().trim();
		Consumer<String> c = editCommit;
		removeWidget(edit);
		edit = null;
		editCommit = null;
		editOwner = null;
		if (c != null && !v.isEmpty()) c.accept(v);
		Config.save();
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (edit != null) {
			int sy = edit.getY() - Math.round(scroll);
			boolean inside = e.x() >= edit.getX() && e.x() < edit.getX() + edit.getWidth() && e.y() >= sy && e.y() < sy + edit.getHeight();
			if (!inside) commitEdit();
			else {
				MouseButtonEvent shifted = new MouseButtonEvent(e.x(), e.y() + Math.round(scroll), e.buttonInfo());
				return edit.mouseClicked(shifted, doubleClick);
			}
		}
		if (ui.click(e.x(), e.y(), e.button())) {
			minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
				net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
			return true;
		}
		return super.mouseClicked(e, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		scrollTarget -= (float) (dy * 24);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (edit != null) {
			if (e.isEscape()) {
				removeWidget(edit);
				edit = null; editCommit = null; editOwner = null;
				return true;
			}
			if (e.isConfirmation()) { commitEdit(); return true; }
			return edit.keyPressed(e) || super.keyPressed(e);
		}
		return super.keyPressed(e);
	}
}
