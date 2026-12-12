/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.block;

import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Center master block of the 3x3x1 Starlamp Card Table (星灯纸牌桌). Renders the full 3x3 octagonal
 * oak/diamond table + 4 chairs model and owns the match BlockEntity.
 */
public final class StarlampCardTableBlock extends BaseEntityBlock {
    /**
     * Exact multi-box shape matching the center cell of starlamp_card_table.json: octagonal
     * pedestal plinth + corner feet + shaft + brass waist ring + tabletop (Y=11.5..13.5) + SE card
     * tray lip, leaving legroom beneath the tabletop cleanly open.
     */
    private static final VoxelShape TABLE_CORE_SHAPE =
            Shapes.or(
                            // Octagonal pedestal plinth (Y=0..1)
                            Block.box(2.5, 0.0, 5.7, 13.5, 1.0, 10.3),
                            Block.box(5.7, 0.0, 2.5, 10.3, 1.0, 13.5),
                            Block.box(3.5, 0.0, 3.5, 12.5, 1.0, 12.5),
                            // Diagonal pedestal claw feet tips (Y=0..1.2)
                            Block.box(0.0, 0.0, 0.0, 2.5, 1.2, 2.5),
                            Block.box(13.5, 0.0, 0.0, 16.0, 1.2, 2.5),
                            Block.box(0.0, 0.0, 13.5, 2.5, 1.2, 16.0),
                            Block.box(13.5, 0.0, 13.5, 16.0, 1.2, 16.0),
                            // Octagonal center shaft (Y=1..11.5)
                            Block.box(4.8, 1.0, 6.5, 11.2, 11.5, 9.5),
                            Block.box(6.5, 1.0, 4.8, 9.5, 11.5, 11.2),
                            Block.box(5.4, 1.0, 5.4, 10.6, 11.5, 10.6),
                            // Brass waist band (Y=5.5..6.5)
                            Block.box(4.3, 5.5, 6.4, 11.7, 6.5, 9.6),
                            Block.box(6.4, 5.5, 4.3, 9.6, 6.5, 11.7),
                            // Tabletop core underframe + felt (Y=11.5..13.5)
                            Block.box(0.0, 11.5, 0.0, 16.0, 13.5, 16.0),
                            // Wooden draw card tray resting near SE corner (Y=13.5..14.75)
                            Block.box(13.5, 13.5, 12.5, 16.0, 14.75, 16.0))
                    .optimize();

    public StarlampCardTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TABLE_CORE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TABLE_CORE_SHAPE;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos center = ctx.getClickedPos();
        if (!level.isInWorldBounds(center)) {
            return null;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos check = center.offset(dx, 0, dz);
                if (!level.isInWorldBounds(check)
                        || !level.getBlockState(check).canBeReplaced(ctx)) {
                    return null;
                }
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(
            Level level,
            BlockPos center,
            BlockState state,
            @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, center, state, placer, stack);
        if (level.isClientSide) return;
        Block partBlock = StarlampRegistry.STARLAMP_CARD_TABLE_PART.get();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos target = center.offset(dx, 0, dz);
                BlockState partState =
                        partBlock
                                .defaultBlockState()
                                .setValue(StarlampCardTablePartBlock.OFFSET_X, dx + 1)
                                .setValue(StarlampCardTablePartBlock.OFFSET_Z, dz + 1);
                level.setBlock(target, partState, Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public void onRemove(
            BlockState state, Level level, BlockPos center, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock())) {
            if (!level.isClientSide) {
                if (level.getBlockEntity(center) instanceof StarlampCardTableBlockEntity be) {
                    be.evictAllPlayers();
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        BlockPos partPos = center.offset(dx, 0, dz);
                        BlockState partState = level.getBlockState(partPos);
                        if (partState.is(StarlampRegistry.STARLAMP_CARD_TABLE_PART.get())
                                && StarlampCardTablePartBlock.getMasterPos(partPos, partState)
                                        .equals(center)) {
                            level.removeBlock(partPos, false);
                        }
                    }
                }
            }
            super.onRemove(state, level, center, newState, isMoving);
        }
    }

    @Override
    public InteractionResult use(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        // Choose the chair closest to where the player is standing relative to table center
        double rx = player.getX() - (pos.getX() + 0.5);
        double rz = player.getZ() - (pos.getZ() + 0.5);
        int preferred;
        if (Math.abs(rz) >= Math.abs(rx)) {
            preferred = rz < 0 ? 0 : 2;
        } else {
            preferred = rx > 0 ? 1 : 3;
        }
        return interactSeat(level, pos, player, hand, preferred);
    }

    public InteractionResult interactSeat(
            Level level,
            BlockPos masterPos,
            Player player,
            InteractionHand hand,
            int preferredSeat) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer sp
                && level.getBlockEntity(masterPos) instanceof StarlampCardTableBlockEntity be) {
            be.handlePlayerInteract(sp, preferredSeat);
        }
        return InteractionResult.CONSUME;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StarlampCardTableBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(
                        type,
                        StarlampRegistry.STARLAMP_CARD_TABLE_BE.get(),
                        StarlampCardTableBlockEntity::serverTick);
    }
}
