package io.github.mvclient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Every feature the player can switch on or off from the MV menu. */
public enum Module {
	// HUD elements
	FPS("fps", Category.HUD, true),
	CPS("cps", Category.HUD, true),
	COORDS("coords", Category.HUD, true),
	ARMOR("armor", Category.HUD, true),
	POTIONS("potions", Category.HUD, true),
	KEYSTROKES("keystrokes", Category.HUD, false),
	PING("ping", Category.HUD, true),
	CLOCK("clock", Category.HUD, false),
	MEMORY("memory", Category.HUD, false),
	SERVER("server", Category.HUD, false),
	FPS_GRAPH("fps_graph", Category.HUD, false),
	COMPASS("compass", Category.HUD, true),
	MINIMAP("minimap", Category.HUD, true),

	// Gameplay helpers
	ZOOM("zoom", Category.MODS, true),
	TOGGLE_SPRINT("toggle_sprint", Category.MODS, false),
	FULLBRIGHT("fullbright", Category.MODS, false),
	LOW_FIRE("low_fire", Category.MODS, true),
	NO_HURT_CAM("no_hurt_cam", Category.MODS, false);

	public enum Category { HUD, MODS }

	public final String id;
	public final Category category;
	public final boolean defaultOn;

	Module(String id, Category category, boolean defaultOn) {
		this.id = id;
		this.category = category;
		this.defaultOn = defaultOn;
	}

	public boolean on() {
		return Config.get().isOn(this);
	}

	public String nameKey() { return "mvclient.module." + id; }
	public String descKey() { return "mvclient.module." + id + ".desc"; }

	public static List<Module> in(Category c) {
		List<Module> list = new ArrayList<>();
		for (Module m : values()) if (m.category == c) list.add(m);
		return Collections.unmodifiableList(list);
	}
}
