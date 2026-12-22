package com.kragnoth.madjeff.basins;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The world type itself is all data (see tools/gen_worldgen.py); only the rock features need code. */
@Mod(MadJeffBasins.ID)
public final class MadJeffBasins {
    public static final String ID = "madjeff_basins";

    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, ID);

    static {
        FEATURES.register("spire_cluster", SpireClusterFeature::new);
        FEATURES.register("boulder_dome", BoulderDomeFeature::new);
        FEATURES.register("lava_crater", LavaCraterFeature::new);
        FEATURES.register("gorge_falls", GorgeFallsFeature::new);
    }

    public MadJeffBasins(IEventBus modBus) {
        FEATURES.register(modBus);
    }
}
