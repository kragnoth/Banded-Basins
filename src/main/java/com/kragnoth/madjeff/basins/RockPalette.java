package com.kragnoth.madjeff.basins;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Named rock roles, each a weighted list of blocks. */
public record RockPalette(Map<String, List<RockPalette.Entry>> roles) {
    public record Entry(BlockState state, int weight) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("state").forGetter(Entry::state),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Entry::weight)
        ).apply(i, Entry::new));
    }

    public static final Codec<RockPalette> CODEC =
        Codec.unboundedMap(Codec.STRING, ExtraCodecs.nonEmptyList(Entry.CODEC.listOf())).xmap(RockPalette::new, RockPalette::roles);

    public BlockState pick(String role, long roll) {
        List<Entry> entries = roles.get(role);
        if (entries == null) return Blocks.STONE.defaultBlockState();
        int total = 0;
        for (Entry e : entries) total += e.weight;
        int r = (int) Math.floorMod(roll, (long) total);
        for (Entry e : entries) {
            r -= e.weight;
            if (r < 0) return e.state;
        }
        return entries.getFirst().state;
    }
}
