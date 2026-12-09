package io.github.mvclient.hud;

import io.github.mvclient.Module;
import io.github.mvclient.T;
import io.github.mvclient.feature.Cps;
import io.github.mvclient.feature.FrameStats;
import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** The simple HUD elements. Minimap and compass live in their own classes. */
final class Elements {
	private Elements() {}

	static final class Fps extends HudElement {
		Fps() { super(Module.FPS, 0.005f, 0.01f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			valueBox(g, mc.font, String.valueOf(mc.getFps()), "FPS");
		}
	}

	static final class CpsEl extends HudElement {
		CpsEl() { super(Module.CPS, 0.005f, 0.09f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			valueBox(g, mc.font, Cps.left() + " | " + Cps.right(), "CPS");
		}
	}

	static final class Ping extends HudElement {
		Ping() { super(Module.PING, 0.005f, 0.17f); }
		@Override public boolean hasContent(Minecraft mc) { return latency(mc) >= 0; }
		static int latency(Minecraft mc) {
			if (mc.player == null || mc.getConnection() == null || mc.isLocalServer()) return -1;
			PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
			return info == null ? -1 : info.getLatency();
		}
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			int l = latency(mc);
			valueBox(g, mc.font, l < 0 ? "42" : String.valueOf(l), "ms");
		}
	}

	static final class Clock extends HudElement {
		private static final DateTimeFormatter F = DateTimeFormatter.ofPattern("HH:mm");
		Clock() { super(Module.CLOCK, 0.3f, 0.01f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			valueBox(g, mc.font, LocalTime.now().format(F), "");
		}
	}

	static final class Memory extends HudElement {
		Memory() { super(Module.MEMORY, 0.7f, 0.01f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			Runtime r = Runtime.getRuntime();
			long used = (r.totalMemory() - r.freeMemory()) >> 20, max = r.maxMemory() >> 20;
			valueBox(g, mc.font, (used * 100 / Math.max(1, max)) + "%", "RAM");
		}
	}

	static final class Server extends HudElement {
		Server() { super(Module.SERVER, 0.5f, 0.14f); }
		@Override public boolean hasContent(Minecraft mc) { return mc.getCurrentServer() != null && !mc.isLocalServer(); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			ServerData s = mc.getCurrentServer();
			valueBox(g, mc.font, s == null ? "play.example.net" : s.ip, "");
		}
	}

	static final class Coords extends HudElement {
		Coords() { super(Module.COORDS, 0.005f, 0.28f); }
		@Override public boolean hasContent(Minecraft mc) { return mc.player != null; }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			Player p = mc.player;
			if (p == null) { lines(g, mc.font, new String[][]{{"XYZ", "128 64 -256"}}); return; }
			BlockPos b = p.blockPosition();
			String dir = switch (p.getDirection()) {
				case NORTH -> T.t("dir.north") + " (-Z)";
				case SOUTH -> T.t("dir.south") + " (+Z)";
				case WEST -> T.t("dir.west") + " (-X)";
				default -> T.t("dir.east") + " (+X)";
			};
			String biome = mc.level == null ? "" : mc.level.getBiome(b).unwrapKey()
				.map(k -> net.minecraft.client.resources.language.I18n.get(k.identifier().toLanguageKey("biome")))
				.orElse("");
			lines(g, mc.font, new String[][]{
				{"XYZ", b.getX() + " " + b.getY() + " " + b.getZ()},
				{T.t("hud.facing"), dir},
				{T.t("hud.biome"), biome}
			});
		}
	}

	static final class Armor extends HudElement {
		private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
		Armor() { super(Module.ARMOR, 0.005f, 0.62f); }
		@Override public boolean hasContent(Minecraft mc) {
			if (mc.player == null) return false;
			for (EquipmentSlot s : SLOTS) if (!mc.player.getItemBySlot(s).isEmpty()) return true;
			return false;
		}
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			Font f = mc.font;
			List<ItemStack> items = new ArrayList<>();
			if (mc.player != null) for (EquipmentSlot s : SLOTS) {
				ItemStack st = mc.player.getItemBySlot(s);
				if (!st.isEmpty()) items.add(st);
			}
			if (items.isEmpty() && preview) {
				items.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
				items.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
				items.add(new ItemStack(net.minecraft.world.item.Items.IRON_LEGGINGS));
				items.add(new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS));
			}
			w = 22;
			for (ItemStack st : items) w = Math.max(w, 20 + f.width(label(st)) + PAD);
			h = Math.max(18, items.size() * 17 + 2);
			bg(g, w, h);
			int y = 1;
			for (ItemStack st : items) {
				g.renderItem(st, 2, y);
				String s = label(st);
				int color = 0xFFFFFFFF;
				if (st.isDamageableItem()) {
					float left = 1f - st.getDamageValue() / (float) Math.max(1, st.getMaxDamage());
					color = left > 0.5f ? 0xFF7CF29A : left > 0.2f ? Theme.GOLD : Theme.RED;
				}
				str(g, f, s, 20, y + 5, color);
				y += 17;
			}
		}
		private static String label(ItemStack st) {
			if (st.isDamageableItem()) return String.valueOf(st.getMaxDamage() - st.getDamageValue());
			return st.getCount() > 1 ? String.valueOf(st.getCount()) : "";
		}
	}

	static final class Potions extends HudElement {
		Potions() { super(Module.POTIONS, 0.995f, 0.62f); }
		@Override public boolean hasContent(Minecraft mc) { return mc.player != null && !mc.player.getActiveEffects().isEmpty(); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			Font f = mc.font;
			List<MobEffectInstance> list = new ArrayList<>();
			if (mc.player != null) list.addAll(mc.player.getActiveEffects());
			if (list.isEmpty() && preview) {
				list.add(new MobEffectInstance(MobEffects.SPEED, 20 * 95, 1));
				list.add(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 180));
			}
			float tick = mc.level != null ? mc.level.tickRateManager().tickrate() : 20f;
			w = 60;
			for (MobEffectInstance e : list) w = Math.max(w, 24 + Math.max(f.width(name(e)), f.width(time(e, tick))) + PAD);
			h = Math.max(22, list.size() * 22);
			bg(g, w, h);
			int y = 0;
			for (MobEffectInstance e : list) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, Gui.getMobEffectSprite(e.getEffect()), 3, y + 2, 18, 18);
				str(g, f, name(e), 24, y + 3, 0xFFFFFFFF);
				str(g, f, time(e, tick), 24, y + 12, e.endsWithin(200) ? Theme.RED : Theme.accent());
				y += 22;
			}
		}
		private static String name(MobEffectInstance e) {
			String n = e.getEffect().value().getDisplayName().getString();
			int a = e.getAmplifier();
			return a > 0 ? n + " " + net.minecraft.client.resources.language.I18n.get("enchantment.level." + (a + 1)) : n;
		}
		private static String time(MobEffectInstance e, float tick) {
			return MobEffectUtil.formatDuration(e, 1f, tick).getString();
		}
	}

	static final class Keystrokes extends HudElement {
		Keystrokes() { super(Module.KEYSTROKES, 0.995f, 0.99f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			var o = mc.options;
			int k = 22, gap = 2;
			w = k * 3 + gap * 2;
			h = k * 2 + gap + gap + 18 + gap + 10;
			key(g, mc.font, k + gap, 0, k, k, label(o.keyUp), o.keyUp.isDown());
			key(g, mc.font, 0, k + gap, k, k, label(o.keyLeft), o.keyLeft.isDown());
			key(g, mc.font, k + gap, k + gap, k, k, label(o.keyDown), o.keyDown.isDown());
			key(g, mc.font, (k + gap) * 2, k + gap, k, k, label(o.keyRight), o.keyRight.isDown());
			int half = (w - gap) / 2, y = (k + gap) * 2;
			key(g, mc.font, 0, y, half, 18, "LMB", o.keyAttack.isDown());
			key(g, mc.font, half + gap, y, w - half - gap, 18, "RMB", o.keyUse.isDown());
			key(g, mc.font, 0, y + 18 + gap, w, 10, "▬▬▬", o.keyJump.isDown());
		}
		private static String label(net.minecraft.client.KeyMapping km) {
			String s = km.getTranslatedKeyMessage().getString();
			return s.length() > 3 ? s.substring(0, 3) : s;
		}
		private static void key(GuiGraphics g, Font f, int x, int y, int w, int h, String s, boolean down) {
			int fill = down ? Theme.alpha(0xFFFFFFFF, 0.85f) : 0x8C000000;
			Theme.panel(g, x, y, w, h, fill, 0);
			int color = down ? 0xFF10131C : 0xFFFFFFFF;
			g.drawString(f, s, x + (w - f.width(s)) / 2 + 1, y + (h - 8) / 2, color, !down && io.github.mvclient.Config.get().hudShadow);
		}
	}

	static final class FpsGraph extends HudElement {
		FpsGraph() { super(Module.FPS_GRAPH, 0.005f, 0.99f); }
		@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
			Font f = mc.font;
			w = 124; h = 44;
			bg(g, w, h);
			int gx = 3, gy = 12, gw = w - 6, gh = h - 15;
			int n = Math.min(FrameStats.count(), gw);
			float worst = 0, sum = 0;
			// 33 ms (30 FPS) at the top of the graph, 16.7 ms (60 FPS) halfway.
			g.fill(gx, gy, gx + gw, gy + 1, 0x40FFFFFF);
			g.fill(gx, gy + gh / 2, gx + gw, gy + gh / 2 + 1, 0x30FFFFFF);
			for (int i = 0; i < n; i++) {
				float ms = FrameStats.get(FrameStats.count() - n + i);
				worst = Math.max(worst, ms); sum += ms;
				int bar = Math.max(1, Math.min(gh, Math.round(ms / 33.3f * gh)));
				int col = ms <= 16.7f ? Theme.EMERALD : ms <= 33.3f ? Theme.GOLD : Theme.RED;
				g.fill(gx + gw - n + i, gy + gh - bar, gx + gw - n + i + 1, gy + gh, Theme.alpha(col, 0.9f));
			}
			float avg = n == 0 ? 0 : sum / n;
			str(g, f, String.format("%.1f ms", avg), 3, 2, 0xFFFFFFFF);
			String m = String.format("max %.0f", worst);
			str(g, f, m, w - 3 - f.width(m), 2, Theme.accent());
		}
	}
}
