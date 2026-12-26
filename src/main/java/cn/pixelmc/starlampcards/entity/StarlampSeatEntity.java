/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.entity;

import cn.pixelmc.starlampcards.block.StarlampCardTableBlockEntity;
import cn.pixelmc.starlampcards.registry.StarlampRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/**
 * Lightweight invisible seat entity placed on one of the 4 chairs around a 3x3 Starlamp Card Table.
 * Seat index convention (clockwise from North): 0 = North, 1 = East, 2 = South, 3 = West.
 */
public final class StarlampSeatEntity extends Entity {
    /**
     * Exact chair cushion center distance from table center (model cushion Z=[-14.25..-6.25],
     * center=-10.25 -> 18.25/16 = 1.141; slight forward seating posture sits cleanly at 1.12).
     */
    public static final double CHAIR_DIST = 1.12;

    /**
     * Model cushion top is Y = 8.5/16 = 0.53125. With Player#getMyRidingOffset() == -0.35 and
     * getPassengersRidingOffset() == 0.0, passenger.y = tableY + 0.24 - 0.35 = tableY - 0.11,
     * placing seated player hips at tableY + 0.515 (firmly resting on the sky-blue cushion with
     * legs tucked naturally under the Y=11.5/16 tabletop overhang and eye height at tableY + 1.51).
     */
    public static final double SEAT_Y_OFFSET = 0.24;

    /** Model sky-blue chair cushion top height in block units (8.5 / 16). */
    public static final double CUSHION_TOP_Y = 8.5 / 16.0;

    private static final EntityDataAccessor<BlockPos> DATA_TABLE_POS =
            SynchedEntityData.defineId(StarlampSeatEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> DATA_SEAT_INDEX =
            SynchedEntityData.defineId(StarlampSeatEntity.class, EntityDataSerializers.INT);

    // Runtime link only. A seat loaded from NBT, or one created without a successful mount,
    // must never confer protection or evict somebody from a new game at the same position.
    private StarlampCardTableBlockEntity table;
    private Vec3 anchor;
    private boolean firstScreenPending;
    private int mountTick;

    public boolean firstScreenPending() {
        return firstScreenPending;
    }

    // The vanilla tracker sends passengers before block entities tick. Wait for that pass
    // so even clients which immediately close unmounted tables receive messages in order.
    public boolean takeFirstScreen(int serverTick) {
        if (!firstScreenPending || serverTick == mountTick) return false;
        firstScreenPending = false;
        return true;
    }

    public void bind(StarlampCardTableBlockEntity table) {
        this.table = table;
        mountTick = level().getServer().getTickCount();
        firstScreenPending = true;
        this.anchor = seatWorldPos(table.getBlockPos(), getSeatIndex());
    }

    public boolean holds(ServerPlayer player, StarlampCardTableBlockEntity expected) {
        return table != null
                && table == expected
                && !table.isRemoved()
                && table.getLevel() == level()
                && player.level() == level()
                && isAddedToWorld()
                && !isRemoved()
                && !player.isRemoved()
                && !player.hasDisconnected()
                && player.getVehicle() == this
                && position().distanceToSqr(anchor) < 0.01
                && hasPassenger(player)
                && table.getBlockPos().equals(getTablePos())
                && table.ownsSeat(player.getUUID(), getSeatIndex());
    }

    public boolean holds(ServerPlayer player) {
        return holds(player, table);
    }

    public StarlampSeatEntity(EntityType<? extends StarlampSeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static StarlampSeatEntity createAtSeat(Level level, BlockPos tablePos, int seatIndex) {
        StarlampSeatEntity seat =
                new StarlampSeatEntity(StarlampRegistry.STARLAMP_SEAT_ENTITY.get(), level);
        int normalized = Math.floorMod(seatIndex, 4);
        seat.entityData.set(DATA_TABLE_POS, tablePos.immutable());
        seat.entityData.set(DATA_SEAT_INDEX, normalized);
        Vec3 pos = seatWorldPos(tablePos, normalized);
        float yaw = seatFacingYaw(normalized);
        seat.setPos(pos.x, pos.y, pos.z);
        seat.setYRot(yaw);
        seat.setXRot(34.0f);
        return seat;
    }

    public static Vec3 seatWorldPos(BlockPos tablePos, int seatIndex) {
        double cx = tablePos.getX() + 0.5;
        double cy = tablePos.getY() + SEAT_Y_OFFSET;
        double cz = tablePos.getZ() + 0.5;
        return switch (Math.floorMod(seatIndex, 4)) {
            case 0 -> new Vec3(cx, cy, cz - CHAIR_DIST); // North chair
            case 1 -> new Vec3(cx + CHAIR_DIST, cy, cz); // East chair
            case 2 -> new Vec3(cx, cy, cz + CHAIR_DIST); // South chair
            default -> new Vec3(cx - CHAIR_DIST, cy, cz); // West chair
        };
    }

    /** Yaw facing inward toward the center of the card table. */
    public static float seatFacingYaw(int seatIndex) {
        return switch (Math.floorMod(seatIndex, 4)) {
            case 0 -> 0.0f; // North chair looks South (+Z)
            case 1 -> 90.0f; // East chair looks West (-X)
            case 2 -> 180.0f; // South chair looks North (-Z)
            default -> -90.0f; // West chair looks East (+X)
        };
    }

    public BlockPos getTablePos() {
        return entityData.get(DATA_TABLE_POS);
    }

    public int getSeatIndex() {
        return Math.floorMod(entityData.get(DATA_SEAT_INDEX), 4);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TABLE_POS, BlockPos.ZERO);
        this.entityData.define(DATA_SEAT_INDEX, 0);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("TableX")) {
            this.entityData.set(
                    DATA_TABLE_POS,
                    new BlockPos(tag.getInt("TableX"), tag.getInt("TableY"), tag.getInt("TableZ")));
        }
        this.entityData.set(DATA_SEAT_INDEX, Math.floorMod(tag.getInt("SeatIndex"), 4));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        BlockPos pos = getTablePos();
        tag.putInt("TableX", pos.getX());
        tag.putInt("TableY", pos.getY());
        tag.putInt("TableZ", pos.getZ());
        tag.putInt("SeatIndex", getSeatIndex());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (!(getFirstPassenger() instanceof ServerPlayer player) || !holds(player)) {
                discard();
            }
        }
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.0;
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            StarlampCardTableBlockEntity previous = table;
            table = null;
            if (previous != null
                    && !previous.isRemoved()
                    && passenger instanceof ServerPlayer sp
                    && previous.ownsSeat(sp.getUUID(), getSeatIndex())) {
                previous.handlePlayerStandUp(sp.getUUID());
            }
            discard();
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        BlockPos tablePos = getTablePos();
        double cx = tablePos.getX() + 0.5;
        double cz = tablePos.getZ() + 0.5;
        double dist = 1.85;
        return switch (getSeatIndex()) {
            case 0 -> new Vec3(cx, tablePos.getY() + 0.1, cz - dist);
            case 1 -> new Vec3(cx + dist, tablePos.getY() + 0.1, cz);
            case 2 -> new Vec3(cx, tablePos.getY() + 0.1, cz + dist);
            default -> new Vec3(cx - dist, tablePos.getY() + 0.1, cz);
        };
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return false;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
