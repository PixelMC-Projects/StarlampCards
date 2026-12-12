/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.block;

import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One of the 8 surrounding invisible structural blocks of the 3x3 Starlamp Card Table. Encodes
 * (dx+1, dz+1) directly in BlockState properties so no extra BlockEntities are needed, and supplies
 * exact per-cell VoxelShapes matching the 4 chairs, protruding octagonal tabletop rim, and corner
 * lantern / teacup props without blocking walkways around the corners.
 */
public final class StarlampCardTablePartBlock extends Block {
    public static final IntegerProperty OFFSET_X = IntegerProperty.create("ox", 0, 2);
    public static final IntegerProperty OFFSET_Z = IntegerProperty.create("oz", 0, 2);

    private static final VoxelShape[][] CELL_SHAPES = buildPerCellShapes();

    public StarlampCardTablePartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OFFSET_X, 1).setValue(OFFSET_Z, 1));
    }

    private static VoxelShape[][] buildPerCellShapes() {
        VoxelShape[][] grid = new VoxelShape[3][3];

        // North cardinal cell (dx=0, dz=-1 -> ox=1, oz=0):
        // Exact model coordinates translated by +16 in Z (local lz = mz + 16).
        VoxelShape northChairAndRim =
                Shapes.or(
                                // 4 chair legs + feet (Y=0..6)
                                Block.box(3.0, 0.0, 8.5, 4.5, 6.0, 10.0),
                                Block.box(11.5, 0.0, 8.5, 13.0, 6.0, 10.0),
                                Block.box(3.0, 0.0, 0.5, 4.5, 6.0, 2.0),
                                Block.box(11.5, 0.0, 0.5, 13.0, 6.0, 2.0),
                                // Seat wood frame (Y=6..7.5) & sky-blue cushion (Y=7.5..8.5)
                                Block.box(3.0, 6.0, 0.5, 13.0, 7.5, 10.0),
                                Block.box(3.75, 7.5, 1.75, 12.25, 8.5, 9.75),
                                // Backrest frame + stiles + back cushion (Y=7.5..16.0)
                                Block.box(3.0, 7.5, 0.4, 13.0, 16.0, 2.25),
                                // Backrest crown arch (Y=16.0..16.5)
                                Block.box(5.75, 16.0, 0.5, 10.25, 16.5, 2.0),
                                // Left & right armrests + front armposts (Y=7.5..11.0)
                                Block.box(3.0, 10.5, 1.25, 4.0, 11.0, 9.25),
                                Block.box(3.0, 7.5, 8.45, 4.05, 10.5, 9.55),
                                Block.box(12.0, 10.5, 1.25, 13.0, 11.0, 9.25),
                                Block.box(11.95, 7.5, 8.45, 13.0, 10.5, 9.55),
                                // Protruding octagonal tabletop rim overhanging into north cell
                                // (Y=11.5..13.5, leaving open space below for knees)
                                Block.box(1.5, 11.5, 8.6, 14.5, 13.5, 16.0),
                                Block.box(0.0, 11.5, 10.2, 16.0, 13.5, 16.0))
                        .optimize();

        grid[1][0] = northChairAndRim; // North (0, -1)
        grid[2][1] = rotateShapeCW(northChairAndRim, 1); // East (+1, 0)
        grid[1][2] = rotateShapeCW(northChairAndRim, 2); // South (0, +1)
        grid[0][1] = rotateShapeCW(northChairAndRim, 3); // West (-1, 0)

        // Diagonal corner base shape for NE cell (dx=+1, dz=-1 -> ox=2, oz=0):
        // Octagon boundary lx + (16 - lz) <= 5.85 at Y=11.5..13.5 only, leaving the outer 93%
        // of the cell and all floor space (Y=0..11.5) completely unobstructed for walking.
        VoxelShape neCornerBase =
                Shapes.or(
                                Block.box(0.0, 11.5, 11.6, 1.5, 13.5, 16.0),
                                Block.box(0.0, 11.5, 13.0, 3.0, 13.5, 16.0),
                                Block.box(0.0, 11.5, 14.5, 4.4, 13.5, 16.0))
                        .optimize();

        // NE corner (+1, -1): tabletop bevel + Starlamp lantern sitting on the corner
        grid[2][0] =
                Shapes.or(neCornerBase, Block.box(0.5, 13.5, 12.5, 3.5, 18.5, 15.5)).optimize();
        // SE corner (+1, +1): tabletop bevel + tiny protruding draw card tray corner
        grid[2][2] =
                Shapes.or(
                                rotateShapeCW(neCornerBase, 1),
                                Block.box(0.0, 13.5, 0.0, 1.5, 14.75, 1.5))
                        .optimize();
        // SW corner (-1, +1): tabletop bevel + winter teacup & saucer on the corner
        grid[0][2] =
                Shapes.or(
                                rotateShapeCW(neCornerBase, 2),
                                Block.box(12.75, 13.5, 0.75, 15.25, 15.25, 3.25))
                        .optimize();
        // NW corner (-1, -1): tabletop bevel only
        grid[0][0] = rotateShapeCW(neCornerBase, 3);

        grid[1][1] = Shapes.empty();
        return grid;
    }

    /** Rotates a VoxelShape clockwise around the block Y center (0.5, *, 0.5) by quarterTurns. */
    private static VoxelShape rotateShapeCW(VoxelShape shape, int quarterTurns) {
        VoxelShape current = shape;
        int turns = Math.floorMod(quarterTurns, 4);
        for (int i = 0; i < turns; i++) {
            VoxelShape[] acc = {Shapes.empty()};
            current.forAllBoxes(
                    (minX, minY, minZ, maxX, maxY, maxZ) ->
                            acc[0] =
                                    Shapes.or(
                                            acc[0],
                                            Shapes.box(
                                                    1.0 - maxZ,
                                                    minY,
                                                    minX,
                                                    1.0 - minZ,
                                                    maxY,
                                                    maxX)));
            current = acc[0].optimize();
        }
        return current;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OFFSET_X, OFFSET_Z);
    }

    public static BlockPos getMasterPos(BlockPos partPos, BlockState state) {
        int dx = state.getValue(OFFSET_X) - 1;
        int dz = state.getValue(OFFSET_Z) - 1;
        return partPos.offset(-dx, 0, -dz);
    }

    public static int preferredSeatForOffset(int dx, int dz) {
        if (dz < 0 && Math.abs(dz) >= Math.abs(dx)) return 0; // North
        if (dx > 0 && Math.abs(dx) >= Math.abs(dz)) return 1; // East
        if (dz > 0 && Math.abs(dz) >= Math.abs(dx)) return 2; // South
        if (dx < 0 && Math.abs(dx) >= Math.abs(dz)) return 3; // West
        return -1;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    private static VoxelShape shapeForState(BlockState state) {
        int ox = state.getValue(OFFSET_X);
        int oz = state.getValue(OFFSET_Z);
        if (ox >= 0 && ox < 3 && oz >= 0 && oz < 3) {
            return CELL_SHAPES[ox][oz];
        }
        return Shapes.empty();
    }

    @Override
    public VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
    }

    @Override
    public InteractionResult use(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        BlockPos masterPos = getMasterPos(pos, state);
        BlockState masterState = level.getBlockState(masterPos);
        if (masterState.getBlock() instanceof StarlampCardTableBlock masterBlock) {
            int dx = state.getValue(OFFSET_X) - 1;
            int dz = state.getValue(OFFSET_Z) - 1;
            return masterBlock.interactSeat(
                    level, masterPos, player, hand, preferredSeatForOffset(dx, dz));
        }
        return InteractionResult.PASS;
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos masterPos = getMasterPos(pos, state);
            BlockState masterState = level.getBlockState(masterPos);
            if (masterState.is(StarlampRegistry.STARLAMP_CARD_TABLE.get())) {
                if (!player.isCreative()) {
                    Block.dropResources(
                            masterState,
                            level,
                            masterPos,
                            level.getBlockEntity(masterPos),
                            player,
                            player.getMainHandItem());
                }
                level.removeBlock(masterPos, false);
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public ItemStack getCloneItemStack(
            BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
        return new ItemStack(StarlampRegistry.STARLAMP_CARD_TABLE_ITEM.get());
    }
}
