package io.github.mvclient;

import net.minecraft.client.resources.language.I18n;

/** Short translation helper: T.t("menu.title") reads "mvclient.menu.title" in the game's language. */
public final class T {
	private T() {}
	public static String t(String key, Object... args) {
		return I18n.get("mvclient." + key, args);
	}
}
