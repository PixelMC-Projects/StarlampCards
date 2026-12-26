/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.registry;

import cn.pixelmc.starlampcards.StarlampCardsMod;
import cn.pixelmc.starlampcards.block.StarlampCardTableBlock;
import cn.pixelmc.starlampcards.block.StarlampCardTableBlockEntity;
import cn.pixelmc.starlampcards.block.StarlampCardTablePartBlock;
import cn.pixelmc.starlampcards.entity.StarlampSeatEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Central Forge DeferredRegister declarations for Starlamp Cards. */
public final class StarlampRegistry {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, StarlampCardsMod.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, StarlampCardsMod.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, StarlampCardsMod.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, StarlampCardsMod.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, StarlampCardsMod.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, StarlampCardsMod.MOD_ID);

    public static final RegistryObject<Block> STARLAMP_CARD_TABLE =
            BLOCKS.register(
                    "starlamp_card_table",
                    () ->
                            new StarlampCardTableBlock(
                                    BlockBehaviour.Properties.of()
                                            .mapColor(MapColor.WOOD)
                                            .strength(2.4f, 4.0f)
                                            .sound(SoundType.WOOD)
                                            .noOcclusion()
                                            .lightLevel(state -> 9)));

    public static final RegistryObject<Block> STARLAMP_CARD_TABLE_PART =
            BLOCKS.register(
                    "starlamp_card_table_part",
                    () ->
                            new StarlampCardTablePartBlock(
                                    BlockBehaviour.Properties.of()
                                            .mapColor(MapColor.WOOD)
                                            .strength(2.4f, 4.0f)
                                            .sound(SoundType.WOOD)
                                            .noOcclusion()
                                            .noLootTable()));

    public static final RegistryObject<Item> STARLAMP_CARD_TABLE_ITEM =
            ITEMS.register(
                    "starlamp_card_table",
                    () ->
                            new BlockItem(
                                    STARLAMP_CARD_TABLE.get(), new Item.Properties().stacksTo(1)));

    public static final RegistryObject<BlockEntityType<StarlampCardTableBlockEntity>>
            STARLAMP_CARD_TABLE_BE =
                    BLOCK_ENTITIES.register(
                            "starlamp_card_table",
                            () ->
                                    BlockEntityType.Builder.of(
                                                    StarlampCardTableBlockEntity::new,
                                                    STARLAMP_CARD_TABLE.get())
                                            .build(null));

    public static final RegistryObject<EntityType<StarlampSeatEntity>> STARLAMP_SEAT_ENTITY =
            ENTITIES.register(
                    "starlamp_seat",
                    () ->
                            EntityType.Builder.<StarlampSeatEntity>of(
                                            StarlampSeatEntity::new, MobCategory.MISC)
                                    .sized(0.01f, 0.01f)
                                    .noSummon()
                                    .noSave()
                                    .fireImmune()
                                    .clientTrackingRange(6)
                                    .updateInterval(20)
                                    .build("starlamp_seat"));

    public static final RegistryObject<CreativeModeTab> STARLAMP_TAB =
            CREATIVE_TABS.register(
                    "starlampcards",
                    () ->
                            CreativeModeTab.builder()
                                    .title(Component.translatable("itemGroup.starlampcards"))
                                    .icon(() -> new ItemStack(STARLAMP_CARD_TABLE_ITEM.get()))
                                    .displayItems(
                                            (params, output) ->
                                                    output.accept(STARLAMP_CARD_TABLE_ITEM.get()))
                                    .build());

    public static final RegistryObject<SoundEvent> SOUND_UI_CLICK = registerSound("ui.click");
    public static final RegistryObject<SoundEvent> SOUND_CARD_PICKUP = registerSound("card.pickup");
    public static final RegistryObject<SoundEvent> SOUND_CARD_THROW = registerSound("card.throw");
    public static final RegistryObject<SoundEvent> SOUND_CARD_REJECT = registerSound("card.reject");
    public static final RegistryObject<SoundEvent> SOUND_CARD_PLAY = registerSound("card.play");
    public static final RegistryObject<SoundEvent> SOUND_CARD_DRAW = registerSound("card.draw");
    public static final RegistryObject<SoundEvent> SOUND_COLOR_PICK = registerSound("color.pick");
    public static final RegistryObject<SoundEvent> SOUND_WHEEL_START = registerSound("wheel.start");
    public static final RegistryObject<SoundEvent> SOUND_WHEEL_TICK = registerSound("wheel.tick");
    public static final RegistryObject<SoundEvent> SOUND_WHEEL_STOP = registerSound("wheel.stop");
    public static final RegistryObject<SoundEvent> SOUND_STARTIDE_SAFE =
            registerSound("startide.safe");
    public static final RegistryObject<SoundEvent> SOUND_STARTIDE_HIT =
            registerSound("startide.hit");
    public static final RegistryObject<SoundEvent> SOUND_BUBBLE_POP = registerSound("bubble.pop");
    public static final RegistryObject<SoundEvent> SOUND_TURN_YOURS = registerSound("turn.yours");
    public static final RegistryObject<SoundEvent> SOUND_MATCH_WIN = registerSound("match.win");

    private static RegistryObject<SoundEvent> registerSound(String path) {
        return SOUND_EVENTS.register(
                path,
                () ->
                        SoundEvent.createVariableRangeEvent(
                                new ResourceLocation(StarlampCardsMod.MOD_ID, path)));
    }

    private StarlampRegistry() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        CREATIVE_TABS.register(modBus);
        SOUND_EVENTS.register(modBus);
    }
}
