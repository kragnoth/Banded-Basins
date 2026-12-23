package com.kragnoth.bandedbasins;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Ground, dead plants and dead wood of the blighted waste. Their pictures and JSON come from tools/gen_blocks.py. */
public final class WasteBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(BandedBasins.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(BandedBasins.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, BandedBasins.ID);
    private static final List<DeferredItem<?>> TAB = new ArrayList<>();

    static {
        add("cracked_waste_soil", Block::new, soil(MapColor.SAND, SoundType.PACKED_MUD, 0.7F));
        add("crusted_waste_soil", Block::new, soil(MapColor.TERRACOTTA_WHITE, SoundType.GRAVEL, 0.6F));
        add("waste_soil", Block::new, soil(MapColor.DIRT, SoundType.ROOTED_DIRT, 0.5F));
        add("blighted_mud", Block::new, soil(MapColor.TERRACOTTA_GREEN, SoundType.MUD, 0.5F));
        for (String plant : new String[] {"dried_grass", "dead_grass"}) add(plant, WastePlantBlock::new, plant(MapColor.SAND).replaceable());
        add("tall_dead_grass", WastePlantBlock.Tall::new, plant(MapColor.SAND).replaceable());
        for (String flower : new String[] {"poppy", "cornflower", "daisy"}) add("withered_" + flower, WastePlantBlock::new, plant(MapColor.COLOR_BROWN));
        add("dead_twigs", TwigsBlock::new, plant(MapColor.WOOD).sound(SoundType.WOOD));
        for (String wood : new String[] {"oak", "spruce", "acacia", "birch"}) {
            for (String shape : new String[] {"log", "wood"}) {
                add("dead_" + wood + "_" + shape, Tinder.Log::new, Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GRAY)
                    .instrument(NoteBlockInstrument.BASS).strength(1.5F).sound(SoundType.WOOD).ignitedByLava());
            }
        }
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup." + BandedBasins.ID))
            .icon(() -> new ItemStack(TAB.getFirst().get())).displayItems((where, out) -> TAB.forEach(i -> out.accept(i.get()))).build());
    }

    private static BlockBehaviour.Properties soil(MapColor colour, SoundType sound, float strength) {
        return Properties.of().mapColor(colour).strength(strength).sound(sound);
    }

    private static BlockBehaviour.Properties plant(MapColor colour) {
        return Properties.of().mapColor(colour).noCollision().instabreak().sound(SoundType.GRASS).ignitedByLava().pushReaction(PushReaction.DESTROY);
    }

    private static <B extends Block> DeferredBlock<B> add(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
        DeferredBlock<B> block = BLOCKS.registerBlock(name, make, () -> properties);
        TAB.add(ITEMS.registerSimpleBlockItem(name, block));
        return block;
    }

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }

    private WasteBlocks() {}
}
