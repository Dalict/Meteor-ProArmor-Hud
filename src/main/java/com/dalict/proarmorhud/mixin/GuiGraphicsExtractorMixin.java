package com.dalict.proarmorhud.mixin;

import com.dalict.proarmorhud.hud.VanillaHudLayout;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
    /**
     * Common funnel for every sprite/texture blit (both Identifier and TextureAtlasSprite
     * overloads, including nine-sliced sprites used by the hotbar).
     */
    @Inject(
        method = "innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V",
        at = @At("HEAD")
    )
    private void proArmorHud$recordBlit(RenderPipeline pipeline, GpuTextureView textureView, GpuSampler sampler,
                                        int x0, int y0, int x1, int y1,
                                        float u0, float u1, float v0, float v1, int color,
                                        CallbackInfo ci) {
        VanillaHudLayout.recordBlit(x0, y0, x1, y1);
    }

    /** Covers tiled GUI sprites, which bypass the normal innerBlit funnel. */
    @Inject(
        method = "innerTiledBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIIIFFFFI)V",
        at = @At("HEAD")
    )
    private void proArmorHud$recordTiledBlit(RenderPipeline pipeline, GpuTextureView textureView, GpuSampler sampler,
                                             int x0, int y0, int x1, int y1, int tileWidth, int tileHeight,
                                             float u0, float u1, float v0, float v1, int color,
                                             CallbackInfo ci) {
        VanillaHudLayout.recordBlit(x0, y0, x1, y1);
    }
}
