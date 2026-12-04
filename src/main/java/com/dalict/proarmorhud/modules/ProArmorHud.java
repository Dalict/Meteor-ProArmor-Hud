package com.dalict.proarmorhud.modules;

import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;

public class ProArmorHud extends Module {
    private static final EquipmentSlot[] SLOTS = {
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET
    };
    private static final int ICON_SIZE = 16;
    private static final int ICON_GAP = 2;
    private static final int TEXT_GAP = 1;
    private static final int BOTTOM_GAP = 1;
    private static final double PERCENT_SCALE = 0.5;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<LocatorBarMode> locatorBar = sgGeneral.add(new EnumSetting.Builder<LocatorBarMode>()
        .name("locator-bar")
        .description("Reserves the 1.21.6+ locator bar slot. Auto reserves it when other players are listed.")
        .defaultValue(LocatorBarMode.AUTO)
        .build()
    );

    public ProArmorHud() {
        super(Categories.Render, "pro-armor-hud", "A more professional armor durability HUD above the hunger bar.");
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        Player player = mc.player;
        if (player == null || mc.level == null) return;

        // Match the vanilla HUD: F1 hides the HUD and F3's debug overlay takes over the screen.
        if (mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || mc.debugEntries.isOverlayVisible()) return;

        int rowWidth = SLOTS.length * ICON_SIZE + (SLOTS.length - 1) * ICON_GAP;
        int centerX = event.screenWidth / 2 + 51;
        int rowX = centerX - rowWidth / 2;

        // The row is anchored to the vanilla HUD stack: hotbar, XP/locator bar,
        // hunger, and air bubbles. It keeps the hunger-bar center line and only moves vertically.
        int anchorY = event.screenHeight;
        boolean spectator = player.isSpectator();
        boolean creative = player.isCreative();

        if (!spectator) anchorY = Math.min(anchorY, event.screenHeight - 22);
        if (!spectator && shouldReserveLocator()) anchorY = Math.min(anchorY, event.screenHeight - 29);
        if (!creative && !spectator) anchorY = Math.min(anchorY, event.screenHeight - 39);
        if (!spectator && (player.isUnderWater() || player.getAirSupply() < player.getMaxAirSupply())) {
            anchorY = Math.min(anchorY, event.screenHeight - 49);
        }

        int iconY = anchorY - BOTTOM_GAP - ICON_SIZE;

        double textHeight = mc.font.lineHeight * PERCENT_SCALE;

        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = player.getItemBySlot(SLOTS[i]);
            if (stack.isEmpty()) continue;

            int x = rowX + i * (ICON_SIZE + ICON_GAP);
            event.graphics.item(stack, x, iconY);
            event.graphics.itemDecorations(mc.font, stack, x, iconY);

            int maxDamage = stack.getMaxDamage();
            if (maxDamage <= 0) continue;

            int damage = stack.getDamageValue();
            int percent = Math.max(0, Math.min(100, (int) Math.floor((maxDamage - damage) * 100.0 / maxDamage)));

            int barColor = stack.getBarColor() & 0xFFFFFF;
            if (barColor == 0) barColor = 0x55FF55;

            String value = percent + "%";
            double valueWidth = mc.font.width(value) * PERCENT_SCALE;
            double valueX = x + (ICON_SIZE - valueWidth) / 2.0;
            double valueY = iconY - textHeight - TEXT_GAP;

            Matrix3x2fStack pose = event.graphics.pose();
            pose.pushMatrix();
            pose.translate((float) valueX, (float) valueY);
            pose.scale((float) PERCENT_SCALE, (float) PERCENT_SCALE);
            event.graphics.text(mc.font, value, 0, 0, 0xFF000000 | barColor, true);
            pose.popMatrix();
        }
    }

    private boolean shouldReserveLocator() {
        if (locatorBar.get() == LocatorBarMode.ALWAYS) return true;
        if (locatorBar.get() == LocatorBarMode.NEVER) return false;
        return mc.getConnection() != null && mc.getConnection().getOnlinePlayers().size() > 1;
    }

    private enum LocatorBarMode {
        AUTO,
        ALWAYS,
        NEVER
    }
}
