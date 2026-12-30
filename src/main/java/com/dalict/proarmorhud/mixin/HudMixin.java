package com.dalict.proarmorhud.mixin;

import com.dalict.proarmorhud.hud.VanillaHudLayout;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"))
    private void proArmorHud$beginLayoutProbe(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        VanillaHudLayout.beginProbe(graphics.guiWidth(), graphics.guiHeight());
    }

    @Inject(method = "extractHotbarAndDecorations", at = @At("RETURN"))
    private void proArmorHud$endLayoutProbe(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        VanillaHudLayout.endProbe();
    }
}
