package io.github.mvclient;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mvclient.feature.Notify;
import io.github.mvclient.feature.Profiles;
import io.github.mvclient.feature.VideoPresets;
import io.github.mvclient.feature.Waypoints;
import io.github.mvclient.feature.Zoom;
import io.github.mvclient.hud.Hud;
import io.github.mvclient.ui.MenuScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MVClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("MV Client");
	public static final String VERSION = FabricLoader.getInstance().getModContainer("mvclient")
		.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("dev");
	public static final String USER_AGENT = "MVClient-Mod/" + VERSION;

	private static KeyMapping menuKey, waypointKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("mvclient", "main"));
		menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mvclient.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, cat));
		Zoom.key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mvclient.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, cat));
		waypointKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mvclient.waypoint", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, cat));

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("mvclient", "hud"), Hud::render);

		ClientLifecycleEvents.CLIENT_STARTED.register(VideoPresets::tuneOnce);
		ClientTickEvents.END_CLIENT_TICK.register(MVClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(() -> Profiles.onJoin(mc)));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(Profiles::onLeave));
		LOG.info("MV Client {} ready", VERSION);
	}

	private static void tick(Minecraft mc) {
		while (menuKey.consumeClick()) {
			if (mc.screen == null) mc.setScreen(new MenuScreen(MenuScreen.Page.HUD));
		}
		while (waypointKey.consumeClick()) {
			if (mc.player != null && Module.MINIMAP.on()) {
				Config.Waypoint w = Waypoints.addHere(mc);
				if (w != null) Notify.show(T.t("waypoint.added", w.name));
			}
		}
		Zoom.tick(mc);
		Waypoints.tick(mc);
		Hud.MINIMAP.tick(mc);
	}
}
