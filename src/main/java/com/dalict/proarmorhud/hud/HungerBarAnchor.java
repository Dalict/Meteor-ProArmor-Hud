package com.dalict.proarmorhud.hud;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/**
 * Shared anchor helpers for Pro Armor HUD and the extended Armor HUD element.
 *
 * <p>The vertical anchor comes from {@link VanillaHudLayout}, which measures the actual vanilla
 * bottom HUD stack every frame. There are no per-row offset conditions (mount health, bubbles,
 * hunger, contextual bars, etc.) to keep in sync with Minecraft updates.</p>
 */
public final class HungerBarAnchor {
    private static final int HUNGER_CENTER_OFFSET = 51;

    private HungerBarAnchor() {}

    /** Center of the hunger bar, which occupies the right half of the hotbar. */
    public static int centerX(int screenWidth) {
        return screenWidth / 2 + HUNGER_CENTER_OFFSET;
    }

    /** Whether a locator bar can be shown, which needs at least one other player. */
    public static boolean hasOtherPlayers() {
        return mc.getConnection() != null && mc.getConnection().getOnlinePlayers().size() > 1;
    }

    /** Screen size in GUI-scaled pixels. */
    public static int screenWidth() {
        return (int) (mc.getWindow().getWidth() / mc.getWindow().getGuiScale());
    }

    public static int screenHeight() {
        return (int) (mc.getWindow().getHeight() / mc.getWindow().getGuiScale());
    }
}
