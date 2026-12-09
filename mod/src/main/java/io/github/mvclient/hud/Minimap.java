package io.github.mvclient.hud;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mvclient.Config;
import io.github.mvclient.Module;
import io.github.mvclient.feature.Waypoints;
import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Top-down map around the player, coloured like vanilla maps. The texture is kept centred on the
 * player: when they move, old pixels are shifted and only the new strip is read from the world,
 * and a few rows are refreshed every tick, so it stays cheap on weak PCs. Surface only: no caves,
 * no entities, so it gives no unfair advantage on servers.
 */
public final class Minimap extends HudElement {
	static final int S = 184;            // texture size: covers the 128-texel view even when rotated
	static final int VIEW = 128;         // texels visible across the map
	private static final int REFRESH_ROWS = 12;
	private static final Identifier ID = Identifier.fromNamespaceAndPath("mvclient", "minimap");

	private final int[] px = new int[S * S];
	private DynamicTexture texture;
	private int cx = Integer.MIN_VALUE, cz, zoom = 1, row;
	private String dimension = "";
	private boolean dirty, circle;

	Minimap() { super(Module.MINIMAP, 0.995f, 0.01f); }

	@Override public boolean hasContent(Minecraft mc) { return mc.level != null && mc.player != null; }

	/** Client tick: update the map data. */
	public void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null || !module.on()) { cx = Integer.MIN_VALUE; return; }
		Config c = Config.get();
		String dim = level.dimension().identifier().toString();
		BlockPos p = mc.player.blockPosition();
		int nz = c.minimapZoom;
		int ncx = Math.floorDiv(p.getX(), nz) * nz, ncz = Math.floorDiv(p.getZ(), nz) * nz;
		boolean full = cx == Integer.MIN_VALUE || nz != zoom || !dim.equals(dimension) || circle != c.minimapCircle;
		zoom = nz; dimension = dim; circle = c.minimapCircle;
		if (full) {
			cx = ncx; cz = ncz;
			for (int j = 0; j < S; j++) computeRow(level, j, mc);
		} else if (ncx != cx || ncz != cz) {
			int dx = (ncx - cx) / zoom, dz = (ncz - cz) / zoom;
			cx = ncx; cz = ncz;
			if (Math.abs(dx) >= S || Math.abs(dz) >= S) {
				for (int j = 0; j < S; j++) computeRow(level, j, mc);
			} else {
				shift(dx, dz);
				for (int j = 0; j < S; j++) {
					boolean newRow = dz > 0 ? j >= S - dz : j < -dz;
					if (newRow) computeRow(level, j, mc);
					else if (dx != 0) {
						int from = dx > 0 ? S - dx : 0, to = dx > 0 ? S : -dx;
						for (int i = from; i < to; i++) px[j * S + i] = color(level, i, j, mc);
					}
				}
			}
		}
		for (int k = 0; k < REFRESH_ROWS; k++) { computeRow(level, row, mc); row = (row + 1) % S; }
		dirty = true;
	}

	private void shift(int dx, int dz) {
		int[] old = px.clone();
		for (int j = 0; j < S; j++) {
			int sj = j + dz;
			for (int i = 0; i < S; i++) {
				int si = i + dx;
				px[j * S + i] = (si >= 0 && si < S && sj >= 0 && sj < S) ? old[sj * S + si] : 0;
			}
		}
	}

	private void computeRow(ClientLevel level, int j, Minecraft mc) {
		for (int i = 0; i < S; i++) px[j * S + i] = color(level, i, j, mc);
	}

	private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

	private int color(ClientLevel level, int i, int j, Minecraft mc) {
		if (circle) {
			float di = i - S / 2f + 0.5f, dj = j - S / 2f + 0.5f;
			if (di * di + dj * dj > (VIEW / 2f) * (VIEW / 2f)) return 0;
		}
		int x = cx + (i - S / 2) * zoom, z = cz + (j - S / 2) * zoom;
		if (!level.hasChunkAt(x, z)) return 0;
		int y = surface(level, x, z, mc);
		if (y == Integer.MIN_VALUE) return 0xFF101010;
		m.set(x, y, z);
		BlockState state = level.getBlockState(m);
		MapColor color = state.getMapColor(level, m);
		if (state.getFluidState().is(FluidTags.WATER)) {
			int depth = 0;
			while (depth < 12 && level.getFluidState(m.move(0, -1, 0)).is(FluidTags.WATER)) depth++;
			MapColor.Brightness b = depth > 6 ? MapColor.Brightness.LOW : depth > 2 ? MapColor.Brightness.NORMAL : MapColor.Brightness.HIGH;
			return MapColor.WATER.calculateARGBColor(b);
		}
		if (color == MapColor.NONE) return 0xFF101010;
		int north = surface(level, x, z - zoom, mc);
		MapColor.Brightness b = north == Integer.MIN_VALUE || north == y ? MapColor.Brightness.NORMAL
			: north < y ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
		return color.calculateARGBColor(b);
	}

	/** Top block, or for dimensions with a roof (the Nether) the first floor under the player's head. */
	private int surface(ClientLevel level, int x, int z, Minecraft mc) {
		if (!level.dimensionType().hasCeiling()) {
			return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
		}
		int start = Math.min(mc.player.getBlockY() + 2, level.getMaxY());
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(x, start, z);
		boolean air = false;
		for (int n = 0; n < 48 && q.getY() > level.getMinY(); n++, q.move(0, -1, 0)) {
			boolean empty = level.getBlockState(q).isAir();
			if (empty) air = true;
			else if (air) return q.getY();
		}
		return Integer.MIN_VALUE;
	}

	private void upload(Minecraft mc) {
		if (texture == null) {
			texture = new DynamicTexture(() -> "mvclient minimap", S, S, true);
			mc.getTextureManager().register(ID, texture);
		}
		if (!dirty) return;
		NativeImage img = texture.getPixels();
		if (img == null) return;
		for (int j = 0; j < S; j++) for (int i = 0; i < S; i++) img.setPixel(i, j, px[j * S + i]);
		texture.upload();
		dirty = false;
	}

	@Override
	public void render(GuiGraphics g, Minecraft mc, boolean preview) {
		Config c = Config.get();
		int d = c.minimapSize;
		w = d; h = d;
		boolean ready = mc.player != null && cx != Integer.MIN_VALUE;
		if (!ready) {
			Theme.panel(g, 0, 0, d, d, 0xC0101522, Theme.alpha(Theme.accent(), 0.8f));
			g.drawCenteredString(mc.font, "MAP", d / 2, d / 2 - 4, 0xFFFFFFFF);
			return;
		}
		upload(mc);
		float scale = d / (float) VIEW;
		float yaw = mc.player.getYRot();
		boolean rotate = c.minimapRotate;
		// background + frame
		if (c.minimapCircle) {
			disc(g, d, 0xC0101522);
		} else {
			Theme.panel(g, -1, -1, d + 2, d + 2, 0xC0101522, Theme.alpha(Theme.accent(), 0.9f));
		}
		var pose = g.pose();
		g.enableScissor(0, 0, d, d);
		pose.pushMatrix();
		pose.translate(d / 2f, d / 2f);
		pose.scale(scale, scale);
		if (rotate) pose.rotate((float) Math.toRadians(180 - yaw));
		// The player stands inside texel (S/2, S/2); offset by the fraction of a block for smooth movement.
		float fx = (float) ((mc.player.getX() - cx) / zoom), fz = (float) ((mc.player.getZ() - cz) / zoom);
		pose.translate(-fx, -fz);
		g.blit(RenderPipelines.GUI_TEXTURED, ID, -S / 2, -S / 2, 0, 0, S, S, S, S);
		// waypoints
		for (Config.Waypoint wp : Waypoints.list(mc)) {
			if (!wp.visible) continue;
			float wx = (wp.x + 0.5f - cx) / zoom - 0.5f, wz = (wp.z + 0.5f - cz) / zoom - 0.5f;
			float rx = wx - fx, rz = wz - fz;
			float lim = VIEW / 2f - 4 / scale;
			float len = Math.max(Math.abs(rx), Math.abs(rz));
			if (c.minimapCircle || rotate) len = (float) Math.sqrt(rx * rx + rz * rz);
			if (len > lim) { rx = rx / len * lim; rz = rz / len * lim; }
			pose.pushMatrix();
			pose.translate(fx + rx, fz + rz);
			if (rotate) pose.rotate((float) Math.toRadians(yaw - 180));
			pose.scale(1 / scale, 1 / scale);
			g.fill(-3, -2, 3, 2, 0xFF000000);
			g.fill(-2, -3, 2, 3, 0xFF000000);
			g.fill(-2, -1, 2, 1, wp.color);
			g.fill(-1, -2, 1, 2, wp.color);
			pose.popMatrix();
		}
		pose.popMatrix();
		g.disableScissor();
		// player arrow
		pose.pushMatrix();
		pose.translate(d / 2f, d / 2f);
		if (!rotate) pose.rotate((float) Math.toRadians(yaw + 180));
		arrow(g);
		pose.popMatrix();
		if (c.minimapCircle) ring(g, d, Theme.alpha(Theme.accent(), 0.9f));
		// north marker
		float a = rotate ? (float) Math.toRadians(180 - yaw) : 0;
		float r = d / 2f - (c.minimapCircle ? 0 : 1);
		int nx = Math.round(d / 2f + (float) Math.sin(a) * r * (c.minimapCircle || rotate ? 1 : 0));
		int ny = Math.round(d / 2f - (float) Math.cos(a) * r);
		if (!rotate) { nx = d / 2; ny = 0; }
		nx = Math.max(4, Math.min(d - 4, nx)); ny = Math.max(4, Math.min(d - 4, ny));
		Theme.panel(g, nx - 5, ny - 5, 10, 10, 0xE0101522, 0);
		g.drawString(mc.font, "N", nx - 2, ny - 4, 0xFFFF6B6B, false);
	}

	private static void arrow(GuiGraphics g) {
		// Points up (north when not rotating, forward when rotating); drawn with pixel rows.
		int[][] rows = {{0, 0}, {-1, 1}, {-1, 1}, {-2, 2}, {-2, 2}, {-3, 3}, {-3, -1}, {1, 3}};
		for (int k = 0; k < rows.length; k++) {
			int y = k - 4;
			g.fill(rows[k][0] - 1, y - 1, rows[k][1] + 2, y + 2, 0xFF000000);
		}
		for (int k = 0; k < rows.length; k++) {
			int y = k - 4;
			g.fill(rows[k][0], y, rows[k][1] + 1, y + 1, 0xFFFFFFFF);
		}
	}

	private static void disc(GuiGraphics g, int d, int color) {
		float r = d / 2f;
		for (int y = 0; y < d; y++) {
			float dy = y + 0.5f - r;
			int half = (int) Math.sqrt(Math.max(0, r * r - dy * dy));
			g.fill(Math.round(r) - half, y, Math.round(r) + half, y + 1, color);
		}
	}

	private static void ring(GuiGraphics g, int d, int color) {
		float r = d / 2f;
		int prev = -1;
		for (int y = 0; y < d; y++) {
			float dy = y + 0.5f - r;
			int half = (int) Math.sqrt(Math.max(0, r * r - dy * dy));
			int l = Math.round(r) - half, rr = Math.round(r) + half;
			int span = prev < 0 ? 1 : Math.max(1, Math.abs(half - prev));
			g.fill(l - 1, y, l - 1 + span, y + 1, color);
			g.fill(rr + 1 - span, y, rr + 1, y + 1, color);
			if (y == 0 || y == d - 1) g.fill(l, y, rr, y + 1, color);
			prev = half;
		}
	}
}
