/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.block;

import cn.pixelmc.starlampcards.entity.StarlampSeatEntity;
import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import cn.pixelmc.starlampcards.game.StarlampCard;
import cn.pixelmc.starlampcards.game.StarlampCard.CardColor;
import cn.pixelmc.starlampcards.game.StarlampCard.CardKind;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine;
import cn.pixelmc.starlampcards.game.StarlampMatchEngine.MatchPhase;
import cn.pixelmc.starlampcards.network.StarlampNetwork;
import cn.pixelmc.starlampcards.network.StarlampNetwork.ActionType;
import cn.pixelmc.starlampcards.network.TableSnapshot;
import cn.pixelmc.starlampcards.registry.StarlampRegistry;
import cn.pixelmc.starlampcards.stats.StarlampManagerBridge;
import cn.pixelmc.starlampcards.stats.StarlampWinStats;
import net.minecraftforge.common.util.FakePlayer;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Authoritative BlockEntity for the 3x3 Starlamp Card Table. Owns the StarlampMatchEngine on the
 * server and mirrors the public 3D tabletop discard card to all nearby clients so the flat 3D
 * discard pile renders natively on the table center!
 */
public final class StarlampCardTableBlockEntity extends BlockEntity {
    private final StarlampMatchEngine engine = new StarlampMatchEngine();

    // Client-side lightweight public state for 3D BlockEntityRenderer (visible to seated &
    // bystanders!)
    private MatchPhase clientPhase = MatchPhase.LOBBY;
    @Nullable private StarlampCard clientTopDiscard = null;
    @Nullable private CardColor clientTopWildColor = null;
    private int clientDiscardCount = 0;
    private final boolean[] clientSeatOccupied = new boolean[StarlampMatchEngine.MAX_SEATS];
    private final boolean[] clientSeatAi = new boolean[StarlampMatchEngine.MAX_SEATS];
    private final int[] clientSeatAvatarVariant = new int[StarlampMatchEngine.MAX_SEATS];
    private final int[] clientSeatCardCount = new int[StarlampMatchEngine.MAX_SEATS];
    private int clientActiveSeat = 0;
    private int clientLastActionSeq = 0;
    private long clientDealStartNs;

    /** Only a public countdown is shared. No private hand or extra packet is needed. */
    private void syncOpening(int ticksLeft) {
        if (ticksLeft <= 0) {
            clientDealStartNs = 0;
        } else if (clientDealStartNs == 0) {
            clientDealStartNs =
                    System.nanoTime()
                            - (StarlampMatchEngine.OPENING_DEAL_TICKS - ticksLeft) * 50_000_000L;
        }
    }

    public float clientDealSeconds(long now) {
        return clientDealStartNs == 0 ? -1f : Math.max(0f, (now - clientDealStartNs) * 1e-9f);
    }

    private int clientLastActionSeat = -1;
    private int clientLastActionType = StarlampMatchEngine.ACTION_NONE;
    @Nullable private StarlampCard clientLastActionCard = null;

    public StarlampCardTableBlockEntity(BlockPos pos, BlockState state) {
        super(StarlampRegistry.STARLAMP_CARD_TABLE_BE.get(), pos, state);
    }

    public static void serverTick(
            Level level, BlockPos pos, BlockState state, StarlampCardTableBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        // Clean up any disconnected human seats safely
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            StarlampMatchEngine.Seat s = be.engine.seat(i);
            if (s.occupied && !s.isAi && s.playerUuid != null) {
                ServerPlayer sp = serverLevel.getServer().getPlayerList().getPlayer(s.playerUuid);
                if (sp == null || sp.hasDisconnected() || !sp.isAlive() || !be.isMounted(sp)) {
                    be.engine.leaveHuman(s.playerUuid);
                } else if (sp.getVehicle() instanceof StarlampSeatEntity seat
                        && seat.takeFirstScreen(serverLevel.getServer().getTickCount())) {
                    be.openScreen(sp, i);
                }
            }
        }

        be.engine.tick();
        be.handleCompletedMatchIfAny(serverLevel);
        if (be.engine.consumeDirty()) {
            be.broadcastFullSync(serverLevel);
        }
    }

    public void handlePlayerInteract(ServerPlayer player, int preferredSeat) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        // A forced ride can bypass another mod's dismount veto and strand a passenger.
        if (isRemoved()
                || player.level() != serverLevel
                || !player.isAlive()
                || player.hasDisconnected()
                || player.isSpectator()
                || (player.isPassenger() && !isMounted(player))
                || player instanceof FakePlayer
                || !player.getUUID().equals(player.getGameProfile().getId())) {
            return;
        }
        UUID uuid = player.getUUID();
        int existing = engine.seatOfPlayer(uuid);
        if (existing >= 0) {
            if (!ensureSeatedEntity(serverLevel, player, existing)) return;
            if (player.getVehicle() instanceof StarlampSeatEntity seat
                    && !seat.firstScreenPending()) {
                openScreen(player, existing);
            }
            return;
        }

        if (engine.phase() != MatchPhase.LOBBY) {
            player.displayClientMessage(
                    Component.translatable("message.starlampcards.match_in_progress"), true);
            return;
        }

        int assigned = engine.joinHuman(uuid, player.getGameProfile().getName(), preferredSeat);
        if (assigned < 0) {
            player.displayClientMessage(
                    Component.translatable("message.starlampcards.table_full"), true);
            return;
        }

        if (!ensureSeatedEntity(serverLevel, player, assigned)) return;
        if (engine.consumeDirty()) broadcastFullSync(serverLevel);
    }

    private void openScreen(ServerPlayer player, int seat) {
        StarlampNetwork.sendToPlayer(
                player, TableSnapshot.fromEngine(worldPosition, engine, seat), true);
    }

    public boolean ownsSeat(UUID player, int seatIndex) {
        return seatIndex >= 0
                && seatIndex < StarlampMatchEngine.MAX_SEATS
                && engine.seatOfPlayer(player) == seatIndex;
    }

    private boolean isMounted(ServerPlayer player) {
        return player.getVehicle() instanceof StarlampSeatEntity seat && seat.holds(player, this);
    }

    private boolean ensureSeatedEntity(
            ServerLevel serverLevel, ServerPlayer player, int seatIndex) {
        if (isMounted(player)) return true;
        StarlampSeatEntity seatEntity =
                StarlampSeatEntity.createAtSeat(serverLevel, worldPosition, seatIndex);
        // Other mods may veto spawning a vehicle or mounting it. Roll back the reservation
        // without opening the screen or affecting an unrelated ride.
        if (serverLevel.addFreshEntity(seatEntity) && player.startRiding(seatEntity, true)) {
            seatEntity.bind(this);
        }
        if (!seatEntity.holds(player, this)) {
            seatEntity.discard();
            if (ownsSeat(player.getUUID(), seatIndex)) handlePlayerStandUp(player.getUUID());
            return false;
        }
        StarlampSeatProtection.dropExistingTargets(player);
        float yaw = StarlampSeatEntity.seatFacingYaw(seatIndex);
        player.setYRot(yaw);
        player.setYBodyRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(35.0f);
        return true;
    }

    public void handlePlayerStandUp(UUID playerUuid) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        engine.leaveHuman(playerUuid);
        broadcastFullSync(serverLevel);
    }

    public void handleClientAction(ServerPlayer player, ActionType action, int arg0, String text) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        int seat = engine.seatOfPlayer(player.getUUID());
        if (seat < 0 || !isMounted(player)) return;

        switch (action) {
            case ADD_AI -> engine.addAiAtSeat(seat, arg0);
            case REMOVE_AI -> engine.removeAiAtSeat(seat, arg0);
            case START_MATCH -> {
                if (!engine.startMatch(seat)) {
                    player.displayClientMessage(
                            Component.translatable("message.starlampcards.need_two_players"), true);
                }
            }
            case PLAY_CARD -> {
                if (engine.playCard(seat, arg0)) {
                    player.swing(InteractionHand.MAIN_HAND, true);
                }
            }
            case PICK_COLOR -> {
                if (arg0 >= 0
                        && arg0 < CardColor.SUITS.length
                        && engine.pickWildColor(seat, CardColor.SUITS[arg0])) {
                    player.swing(InteractionHand.MAIN_HAND, true);
                }
            }
            case SEND_BUBBLE -> engine.sendQuickBubble(seat, text);
            case CONFIRM_BUFFER -> engine.confirmPendingBuffer(seat);
            case REMATCH -> engine.startMatch(seat);
            case LEAVE_TABLE -> player.stopRiding();
        }
        handleCompletedMatchIfAny(serverLevel);
        if (engine.consumeDirty()) {
            broadcastFullSync(serverLevel);
        }
    }

    private void handleCompletedMatchIfAny(ServerLevel serverLevel) {
        StarlampMatchEngine.MatchOutcome outcome = engine.consumeCompletedMatch();
        if (outcome == null || !outcome.qualifiedRealHumanWin() || outcome.winnerUuid() == null) {
            return;
        }
        StarlampWinStats.get(serverLevel.getServer())
                .recordHumanWin(
                        outcome.matchId(),
                        outcome.winnerUuid(),
                        outcome.finishingHumanCount(),
                        StarlampManagerBridge.scope());
    }

    public void evictAllPlayers() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            StarlampMatchEngine.Seat s = engine.seat(i);
            if (s.occupied && !s.isAi && s.playerUuid != null) {
                ServerPlayer sp = serverLevel.getServer().getPlayerList().getPlayer(s.playerUuid);
                if (sp != null && isMounted(sp)) {
                    sp.stopRiding();
                }
            }
        }
        engine.resetToEmptyLobby();
        syncPublicWorldBlockData(serverLevel);
    }

    private void broadcastFullSync(ServerLevel serverLevel) {
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            StarlampMatchEngine.Seat s = engine.seat(i);
            if (s.occupied && !s.isAi && s.playerUuid != null) {
                ServerPlayer sp = serverLevel.getServer().getPlayerList().getPlayer(s.playerUuid);
                if (sp != null
                        && sp.getVehicle() instanceof StarlampSeatEntity seat
                        && !seat.firstScreenPending()
                        && seat.holds(sp, this)) {
                    StarlampNetwork.sendToPlayer(
                            sp, TableSnapshot.fromEngine(worldPosition, engine, i), false);
                }
            }
        }
        syncPublicWorldBlockData(serverLevel);
    }

    private void syncPublicWorldBlockData(ServerLevel serverLevel) {
        setChanged();
        serverLevel.sendBlockUpdated(
                worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // -------------------------------------------------------------------------
    // Public Client BlockEntity Sync for 3D BlockEntityRenderer
    // -------------------------------------------------------------------------

    public MatchPhase getClientPhase() {
        return clientPhase;
    }

    @Nullable
    public StarlampCard getClientTopDiscard() {
        return clientTopDiscard;
    }

    @Nullable
    public CardColor getClientTopWildColor() {
        return clientTopWildColor;
    }

    public int getClientDiscardCount() {
        return clientDiscardCount;
    }

    public boolean isClientSeatOccupied(int seat) {
        return seat >= 0 && seat < StarlampMatchEngine.MAX_SEATS && clientSeatOccupied[seat];
    }

    public boolean isClientSeatAi(int seat) {
        return seat >= 0 && seat < StarlampMatchEngine.MAX_SEATS && clientSeatAi[seat];
    }

    public int getClientSeatAvatarVariant(int seat) {
        return (seat >= 0 && seat < StarlampMatchEngine.MAX_SEATS)
                ? clientSeatAvatarVariant[seat]
                : 0;
    }

    public int getClientSeatCardCount(int seat) {
        return (seat >= 0 && seat < StarlampMatchEngine.MAX_SEATS) ? clientSeatCardCount[seat] : 0;
    }

    public int getClientActiveSeat() {
        return clientActiveSeat;
    }

    public int getClientLastActionSeq() {
        return clientLastActionSeq;
    }

    public int getClientLastActionSeat() {
        return clientLastActionSeat;
    }

    public int getClientLastActionType() {
        return clientLastActionType;
    }

    @Nullable
    public StarlampCard getClientLastActionCard() {
        return clientLastActionCard;
    }

    public void applyClientSnapshotForRender(TableSnapshot snap) {
        this.clientPhase = snap.phase();
        syncOpening(
                StarlampMatchEngine.openingDeal(
                                snap.phase(),
                                snap.bufferKind(),
                                snap.totalRounds(),
                                snap.phaseTotalTicks())
                        ? snap.phaseTimerTicks()
                        : 0);
        this.clientTopDiscard = snap.topDiscard();
        this.clientTopWildColor = snap.topWildDisplayColor();
        this.clientDiscardCount = snap.totalRounds();
        this.clientActiveSeat = snap.activeSeat();
        this.clientLastActionSeq = snap.lastActionSeq();
        this.clientLastActionSeat = snap.lastActionSeat();
        this.clientLastActionType = snap.lastActionType();
        this.clientLastActionCard = snap.lastActionCard();
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            if (i < snap.seats().size()) {
                TableSnapshot.PublicSeat ps = snap.seats().get(i);
                this.clientSeatOccupied[i] = ps.occupied();
                this.clientSeatAi[i] = ps.isAi();
                this.clientSeatAvatarVariant[i] = ps.avatarVariant();
                this.clientSeatCardCount[i] = ps.cardCount();
            } else {
                this.clientSeatOccupied[i] = false;
                this.clientSeatAi[i] = false;
                this.clientSeatAvatarVariant[i] = i;
                this.clientSeatCardCount[i] = 0;
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Phase", engine.phase().ordinal());
        if (StarlampMatchEngine.openingDeal(
                engine.phase(),
                engine.bufferKind(),
                engine.totalRounds(),
                engine.phaseTotalTicks())) {
            tag.putInt("DealLeft", engine.phaseTimerTicks());
        }
        tag.putInt("Rounds", engine.totalRounds());
        tag.putInt("ActiveSeat", engine.activeSeat());
        StarlampCard top = engine.topDiscard();
        if (top != null) {
            tag.putBoolean("HasTop", true);
            tag.putInt("TopCol", top.color().ordinal());
            tag.putInt("TopKind", top.kind().ordinal());
            tag.putInt("TopNum", top.number());
        }
        CardColor wc = engine.topWildDisplayColor();
        tag.putInt("TopWildCol", wc == null ? -1 : wc.ordinal());

        int occupiedMask = 0;
        int aiMask = 0;
        int[] variants = new int[StarlampMatchEngine.MAX_SEATS];
        int[] counts = new int[StarlampMatchEngine.MAX_SEATS];
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            StarlampMatchEngine.Seat s = engine.seat(i);
            if (s.occupied) occupiedMask |= (1 << i);
            if (s.isAi) aiMask |= (1 << i);
            variants[i] = s.avatarVariant;
            counts[i] = s.hand.size();
        }
        tag.putInt("SeatOccMask", occupiedMask);
        tag.putInt("SeatAiMask", aiMask);
        tag.putIntArray("SeatVariants", variants);
        tag.putIntArray("SeatCounts", counts);

        tag.putInt("ActSeq", engine.lastActionSeq());
        tag.putInt("ActSeat", engine.lastActionSeat());
        tag.putInt("ActType", engine.lastActionType());
        StarlampCard actCard = engine.lastActionCard();
        if (actCard != null) {
            tag.putBoolean("HasActCard", true);
            tag.putInt("ActCol", actCard.color().ordinal());
            tag.putInt("ActKind", actCard.kind().ordinal());
            tag.putInt("ActNum", actCard.number());
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        syncOpening(tag.getInt("DealLeft"));
        int phaseOrd = tag.getInt("Phase");
        MatchPhase[] phases = MatchPhase.values();
        this.clientPhase =
                (phaseOrd >= 0 && phaseOrd < phases.length) ? phases[phaseOrd] : MatchPhase.LOBBY;
        this.clientDiscardCount = tag.getInt("Rounds");
        this.clientActiveSeat = tag.getInt("ActiveSeat");
        if (tag.getBoolean("HasTop")) {
            this.clientTopDiscard = decodeCardFromTag(tag, "TopCol", "TopKind", "TopNum");
        } else {
            this.clientTopDiscard = null;
        }
        int wco = tag.getInt("TopWildCol");
        CardColor[] cols = CardColor.values();
        this.clientTopWildColor = (wco >= 0 && wco < cols.length) ? cols[wco] : null;

        int occupiedMask = tag.getInt("SeatOccMask");
        int aiMask = tag.getInt("SeatAiMask");
        int[] variants = tag.getIntArray("SeatVariants");
        int[] counts = tag.getIntArray("SeatCounts");
        for (int i = 0; i < StarlampMatchEngine.MAX_SEATS; i++) {
            this.clientSeatOccupied[i] = (occupiedMask & (1 << i)) != 0;
            this.clientSeatAi[i] = (aiMask & (1 << i)) != 0;
            this.clientSeatAvatarVariant[i] = (i < variants.length) ? variants[i] : i;
            this.clientSeatCardCount[i] = (i < counts.length) ? counts[i] : 0;
        }

        this.clientLastActionSeq = tag.getInt("ActSeq");
        this.clientLastActionSeat = tag.getInt("ActSeat");
        this.clientLastActionType = tag.getInt("ActType");
        if (tag.getBoolean("HasActCard")) {
            this.clientLastActionCard = decodeCardFromTag(tag, "ActCol", "ActKind", "ActNum");
        } else {
            this.clientLastActionCard = null;
        }
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag);
        }
    }

    @Nullable
    private static StarlampCard decodeCardFromTag(
            CompoundTag tag, String colKey, String kindKey, String numKey) {
        CardColor[] cols = CardColor.values();
        CardKind[] kinds = CardKind.values();
        int co = tag.getInt(colKey);
        int ko = tag.getInt(kindKey);
        int num = tag.getInt(numKey);
        if (co >= 0 && co < cols.length && ko >= 0 && ko < kinds.length) {
            return new StarlampCard(cols[co], kinds[ko], num);
        }
        return null;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(
                worldPosition.getX() - 1.8,
                worldPosition.getY(),
                worldPosition.getZ() - 1.8,
                worldPosition.getX() + 2.8,
                worldPosition.getY() + 2.5,
                worldPosition.getZ() + 2.8);
    }
}
