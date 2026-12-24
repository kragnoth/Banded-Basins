package com.kragnoth.bandedbasins;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Dusty air over the Blighted Waste. It closes in at about 300 blocks, far enough to still spot a ruin, and fades in and out at the border. */
@EventBusSubscriber(modid = BandedBasins.ID, value = Dist.CLIENT)
final class WasteHaze {
    private static final ResourceKey<Biome> WASTE = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(BandedBasins.ID, "blighted_waste"));
    private static final float REACH = 300, FADE_SECONDS = 4;

    private static float haze;
    private static long last;

    @SubscribeEvent
    static void fog(ViewportEvent.RenderFog event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = System.nanoTime();
        float step = Math.min((now - last) / 1e9F, 0.25F) / FADE_SECONDS;
        last = now;
        haze = Mth.approach(haze, level.getBiome(event.getCamera().getBlockPosition()).is(WASTE) ? 1 : 0, step);
        // Water, lava, snow and blindness keep their own fog.
        if (haze <= 0 || event.getType() != FogType.NONE || event.isCanceled()) return;
        float far = Math.min(event.getFarPlaneDistance(), REACH);
        event.setFarPlaneDistance(Mth.lerp(haze, event.getFarPlaneDistance(), far));
        event.setNearPlaneDistance(Mth.lerp(haze, event.getNearPlaneDistance(), Math.min(event.getNearPlaneDistance(), far * 0.08F)));
        event.setCanceled(true);
    }

    private WasteHaze() {}
}
