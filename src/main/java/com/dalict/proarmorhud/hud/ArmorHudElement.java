package com.dalict.proarmorhud.hud;

import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.DisplayItemUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3x2fStack;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/**
 * The built-in Armor element with two additions: a Pro Armor style durability percentage and a
 * mode that keeps it above the hunger bar. Registered under the built-in's id, so HUD configs
 * that already contain the element load this version with their original settings intact.
 */
public class ArmorHudElement extends HudElement {
    public static final HudElementInfo<ArmorHudElement> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "armor",
        "Armor",
        "Displays your armor.",
        ArmorHudElement::new
    );

    private static final EquipmentSlot[] SLOTS = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    private static final int ICON_SIZE = 16;
    private static final int ICON_PITCH = 18;
    private static final double DEFAULT_SCALE = 2;

    private static final double PERCENT_SCALE = 0.5;
    private static final int PERCENT_GAP = 1;
    // Width of "100%" and the line height of the vanilla font at 1x.
    private static final int PERCENT_WIDTH = 24;
    private static final int PERCENT_HEIGHT = 9;
    private static final int ANCHOR_GAP = 1;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgDurability = settings.createGroup("Durability");
    private final SettingGroup sgScale = settings.createGroup("Scale");
    private final SettingGroup sgBackground = settings.createGroup("Background");

    // General

    private final Setting<Orientation> orientation = sgGeneral.add(new EnumSetting.Builder<Orientation>()
        .name("orientation")
        .description("How to display armor.")
        .defaultValue(Orientation.Horizontal)
        .onChanged(_ -> calculateSize())
        .build()
    );

    private final Setting<Boolean> flipOrder = sgGeneral.add(new BoolSetting.Builder()
        .name("flip-order")
        .description("Flips the order of armor items.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> showEmpty = sgGeneral.add(new BoolSetting.Builder()
        .name("show-empty")
        .description("Renders barrier icons for empty slots.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> anchorAboveHunger = sgGeneral.add(new BoolSetting.Builder()
        .name("anchor-above-hunger")
        .description("Fixes the element above the hunger bar. (Moves vertically up and down automatically as the related HUD elements disappear or appear.) The position can't be edited while this is enabled.")
        .defaultValue(false)
        .build()
    );

    // Durability

    private final Setting<Durability> durability = sgDurability.add(new EnumSetting.Builder<Durability>()
        .name("durability")
        .description("How to display armor durability.")
        .defaultValue(Durability.Bar)
        .build()
    );

    private final Setting<SettingColor> durabilityColor = sgDurability.add(new ColorSetting.Builder()
        .name("durability-color")
        .description("Color of the text.")
        .visible(() -> durability.get() == Durability.Total || durability.get() == Durability.Percentage)
        .defaultValue(new SettingColor())
        .build()
    );

    private final Setting<Boolean> durabilityShadow = sgDurability.add(new BoolSetting.Builder()
        .name("durability-shadow")
        .description("Text shadow.")
        .visible(() -> durability.get() == Durability.Total || durability.get() == Durability.Percentage)
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> extraDurabilityPercentage = sgDurability.add(new BoolSetting.Builder()
        .name("extra-durability-percentage")
        .description("Adds a durability percentage above each icon, or beside the icons when vertical. Same text size and spacing as the Pro Armor HUD module.")
        .defaultValue(false)
        .onChanged(_ -> calculateSize())
        .build()
    );

    // Scale

    private final Setting<Boolean> customScale = sgScale.add(new BoolSetting.Builder()
        .name("custom-scale")
        .description("Applies a custom scale to this hud element.")
        .defaultValue(false)
        .onChanged(_ -> calculateSize())
        .build()
    );

    private final Setting<Double> scale = sgScale.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Custom scale.")
        .visible(customScale::get)
        .defaultValue(2)
        .min(0.5)
        .sliderRange(0.5, 3)
        .onChanged(_ -> calculateSize())
        .build()
    );

    // Background

    private final Setting<Boolean> background = sgBackground.add(new BoolSetting.Builder()
        .name("background")
        .description("Displays background.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgBackground.add(new ColorSetting.Builder()
        .name("background-color")
        .description("Color used for the background.")
        .visible(background::get)
        .defaultValue(new SettingColor(25, 25, 25, 50))
        .build()
    );

    public ArmorHudElement() {
        super(INFO);

        calculateSize();
    }

    private void calculateSize() {
        boolean horizontal = orientation.get() == Orientation.Horizontal;
        double icons = ICON_PITCH * SLOTS.length * getScale();
        double width = horizontal ? icons : ICON_SIZE * getScale();
        double height = horizontal ? ICON_SIZE * getScale() : icons;

        // The percentage text needs its own room: above the row, or on one side of the column.
        if (extraDurabilityPercentage.get()) {
            if (horizontal) height += percentExtraHeight();
            else width += percentExtraWidth();
        }

        setSize(width, height);
    }

    @Override
    public void updatePos() {
        super.updatePos();

        Player player = mc.player;
        if (!anchorAboveHunger.get() || player == null) return;

        // The box is left untouched, so the element returns to it when the anchor is turned off.
        x = HungerBarAnchor.centerX(HungerBarAnchor.screenWidth()) - getWidth() / 2;
        int top = VanillaHudLayout.topYAbove(x, x + getWidth(), HungerBarAnchor.screenHeight());
        y = top - ANCHOR_GAP - getHeight();
    }

    @Override
    public void move(int deltaX, int deltaY) {
        if (anchorAboveHunger.get()) return;
        super.move(deltaX, deltaY);
    }

    @Override
    public void setPos(int x, int y) {
        if (anchorAboveHunger.get()) return;
        super.setPos(x, y);
    }

    @Override
    public void render(HudRenderer renderer) {
        ItemStack[] armor = new ItemStack[SLOTS.length];
        boolean hasArmor = false;

        for (int i = 0; i < SLOTS.length; i++) {
            // Default order is head to boots.
            armor[i] = getItem(SLOTS[flipOrder.get() ? i : SLOTS.length - 1 - i]);
            if (!armor[i].isEmpty()) hasArmor = true;
        }

        if (background.get() && hasArmor) {
            renderer.quad(this.x, this.y, getWidth(), getHeight(), backgroundColor.get());
        }

        renderer.post(() -> renderContent(renderer, armor));
    }

    private void renderContent(HudRenderer renderer, ItemStack[] armor) {
        boolean horizontal = orientation.get() == Orientation.Horizontal;
        boolean percent = extraDurabilityPercentage.get();
        boolean percentOnLeft = percent && !horizontal && percentOnLeft();
        double scale = getScale();

        double iconX = this.x;
        double iconY = this.y;
        if (percent) {
            if (horizontal) iconY += percentExtraHeight();
            else if (percentOnLeft) iconX += percentExtraWidth();
        }

        boolean durabilityText = durability.get() == Durability.Total || durability.get() == Durability.Percentage;
        TextRenderer textRenderer = TextRenderer.get();
        if (durabilityText) textRenderer.begin(renderer.graphics, Hud.get().getTextScale());

        for (int i = 0; i < armor.length; i++) {
            ItemStack stack = armor[i];
            double x = horizontal ? iconX + i * ICON_PITCH * scale : iconX;
            double y = horizontal ? iconY : iconY + i * ICON_PITCH * scale;

            renderer.item(stack, (int) x, (int) y, (float) scale, stack.isDamageableItem() && durability.get() == Durability.Bar);

            if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) continue;

            int maxDamage = stack.getMaxDamage();
            int damage = stack.getDamageValue();

            if (durabilityText) {
                String message = durability.get() == Durability.Total
                    ? Integer.toString(maxDamage - damage)
                    : Integer.toString(Math.round((maxDamage - damage) * 100f / maxDamage));

                boolean shadow = durabilityShadow.get();
                double messageWidth = textRenderer.getWidth(message, shadow);
                double messageHeight = textRenderer.getHeight(shadow);

                double textX = x + ICON_SIZE * scale / 2 - messageWidth / 2.0;
                double textY = horizontal ? this.y + getHeight() - messageHeight : y + ICON_PITCH * scale - messageHeight;

                textRenderer.render(message, textX, textY, durabilityColor.get(), shadow);
            }

            if (percent) {
                String value = durabilityPercent(damage, maxDamage) + "%";
                double textScale = percentScale();
                double valueWidth = mc.font.width(value) * textScale;
                double valueHeight = mc.font.lineHeight * textScale;

                double valueX;
                double valueY;
                if (horizontal) {
                    valueX = x + (ICON_SIZE * scale - valueWidth) / 2.0;
                    valueY = y - PERCENT_GAP * scale - valueHeight;
                } else {
                    valueY = y + (ICON_SIZE * scale - valueHeight) / 2.0;
                    valueX = percentOnLeft ? x - PERCENT_GAP * scale - valueWidth : x + ICON_SIZE * scale + PERCENT_GAP * scale;
                }

                renderPercent(renderer, value, valueX, valueY, textScale, percentColor(stack));
            }
        }

        if (durabilityText) textRenderer.end();
    }

    private ItemStack getItem(EquipmentSlot slot) {
        if (isInEditor()) {
            return switch (slot) {
                case HEAD -> DisplayItemUtils.toStack(Items.NETHERITE_HELMET);
                case CHEST -> DisplayItemUtils.toStack(Items.NETHERITE_CHESTPLATE);
                case LEGS -> DisplayItemUtils.toStack(Items.NETHERITE_LEGGINGS);
                case FEET -> DisplayItemUtils.toStack(Items.NETHERITE_BOOTS);
                default -> ItemStack.EMPTY;
            };
        }

        ItemStack stack = mc.player.getItemBySlot(slot);
        return stack.isEmpty() && showEmpty.get() ? DisplayItemUtils.toStack(Items.BARRIER) : stack;
    }

    /** The percentage goes on the side of the column that faces the center of the screen. */
    private boolean percentOnLeft() {
        return this.x + getWidth() / 2.0 >= HungerBarAnchor.screenWidth() / 2.0;
    }

    private static void renderPercent(HudRenderer renderer, String value, double x, double y, double scale, int color) {
        Matrix3x2fStack pose = renderer.graphics.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        pose.scale((float) scale, (float) scale);
        renderer.graphics.text(mc.font, value, 0, 0, 0xFF000000 | color, true);
        pose.popMatrix();
    }

    /** Floors the value so 99.x% is never shown as 100%. */
    private static int durabilityPercent(int damage, int maxDamage) {
        return Math.max(0, Math.min(100, (int) Math.floor((maxDamage - damage) * 100.0 / maxDamage)));
    }

    private static int percentColor(ItemStack stack) {
        int color = stack.getBarColor() & 0xFFFFFF;
        return color == 0 ? 0x55FF55 : color;
    }

    private double getScale() {
        return customScale.get() ? scale.get() : DEFAULT_SCALE;
    }

    private double percentScale() {
        return PERCENT_SCALE * getScale();
    }

    private double percentExtraHeight() {
        return PERCENT_HEIGHT * percentScale() + PERCENT_GAP * getScale();
    }

    private double percentExtraWidth() {
        return PERCENT_WIDTH * percentScale() + PERCENT_GAP * getScale();
    }

    public enum Durability {
        None,
        Bar,
        Total,
        Percentage
    }

    public enum Orientation {
        Horizontal,
        Vertical
    }
}
