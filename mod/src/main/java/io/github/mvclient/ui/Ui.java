package io.github.mvclient.ui;

import java.util.ArrayList;
import java.util.List;

/** Tiny immediate-mode helper: things drawn this frame register their clickable areas. */
final class Ui {
	private record Hit(int x, int y, int w, int h, int button, Runnable action) {}

	private final List<Hit> hits = new ArrayList<>();
	int mx, my;
	/** Vertical offset applied to content coordinates (scrolling). */
	int dy;
	private int cx, cy, cw, ch;
	private boolean clipped;

	void begin(int mx, int my) {
		hits.clear();
		this.mx = mx;
		this.my = my;
		dy = 0;
		clipped = false;
	}

	void clip(int x, int y, int w, int h) { cx = x; cy = y; cw = w; ch = h; clipped = true; }
	void unclip() { clipped = false; dy = 0; }

	private boolean inClip() {
		return !clipped || (mx >= cx && mx < cx + cw && my >= cy && my < cy + ch);
	}

	boolean hover(int x, int y, int w, int h) {
		int sy = y + dy;
		return inClip() && mx >= x && mx < x + w && my >= sy && my < sy + h;
	}

	void on(int x, int y, int w, int h, Runnable action) { on(x, y, w, h, 0, action); }

	void on(int x, int y, int w, int h, int button, Runnable action) {
		int sy = y + dy;
		if (clipped) {
			int x0 = Math.max(x, cx), y0 = Math.max(sy, cy);
			int x1 = Math.min(x + w, cx + cw), y1 = Math.min(sy + h, cy + ch);
			if (x1 <= x0 || y1 <= y0) return;
			hits.add(new Hit(x0, y0, x1 - x0, y1 - y0, button, action));
		} else {
			hits.add(new Hit(x, sy, w, h, button, action));
		}
	}

	boolean click(double x, double y, int button) {
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (h.button == button && x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
				h.action.run();
				return true;
			}
		}
		return false;
	}
}
