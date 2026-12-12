/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.network;

import cn.pixelmc.starlampcards.StarlampCardsMod;
import cn.pixelmc.starlampcards.block.StarlampCardTableBlockEntity;
import cn.pixelmc.starlampcards.client.StarlampClientState;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** Forge SimpleChannel networking for Starlamp Cards (S2C snapshots + C2S player actions). */
public final class StarlampNetwork {
    private static final String PROTOCOL = "3";
    public static final SimpleChannel CHANNEL =
            NetworkRegistry.newSimpleChannel(
                    new ResourceLocation(StarlampCardsMod.MOD_ID, "main"),
                    () -> PROTOCOL,
                    PROTOCOL::equals,
                    PROTOCOL::equals);

    public enum ActionType {
        ADD_AI,
        REMOVE_AI,
        START_MATCH,
        PLAY_CARD,
        PICK_COLOR,
        SEND_BUBBLE,
        CONFIRM_BUFFER,
        REMATCH,
        LEAVE_TABLE
    }

    private StarlampNetwork() {}

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(S2CTableSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CTableSyncPacket::encode)
                .decoder(S2CTableSyncPacket::decode)
                .consumerMainThread(S2CTableSyncPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2STableActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2STableActionPacket::encode)
                .decoder(C2STableActionPacket::decode)
                .consumerMainThread(C2STableActionPacket::handle)
                .add();
    }

    public static void sendToPlayer(
            ServerPlayer player, TableSnapshot snapshot, boolean openScreen) {
        CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CTableSyncPacket(snapshot, openScreen));
    }

    public static void sendActionToServer(
            BlockPos tablePos, ActionType type, int arg0, String text) {
        CHANNEL.sendToServer(
                new C2STableActionPacket(tablePos, type, arg0, text == null ? "" : text));
    }

    public record S2CTableSyncPacket(TableSnapshot snapshot, boolean openScreen) {
        public static void encode(S2CTableSyncPacket msg, FriendlyByteBuf buf) {
            msg.snapshot.encode(buf);
            buf.writeBoolean(msg.openScreen);
        }

        public static S2CTableSyncPacket decode(FriendlyByteBuf buf) {
            return new S2CTableSyncPacket(TableSnapshot.decode(buf), buf.readBoolean());
        }

        public static void handle(S2CTableSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
            DistExecutor.unsafeRunWhenOn(
                    Dist.CLIENT,
                    () -> () -> StarlampClientState.handleServerSync(msg.snapshot, msg.openScreen));
            ctx.get().setPacketHandled(true);
        }
    }

    public record C2STableActionPacket(
            BlockPos tablePos, ActionType action, int arg0, String text) {
        public static void encode(C2STableActionPacket msg, FriendlyByteBuf buf) {
            buf.writeBlockPos(msg.tablePos);
            buf.writeEnum(msg.action);
            buf.writeVarInt(msg.arg0);
            buf.writeUtf(msg.text, 32);
        }

        public static C2STableActionPacket decode(FriendlyByteBuf buf) {
            return new C2STableActionPacket(
                    buf.readBlockPos(),
                    buf.readEnum(ActionType.class),
                    buf.readVarInt(),
                    buf.readUtf(32));
        }

        public static void handle(C2STableActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null && player.level().isLoaded(msg.tablePos)) {
                if (player.distanceToSqr(
                                msg.tablePos.getX() + 0.5,
                                msg.tablePos.getY() + 0.5,
                                msg.tablePos.getZ() + 0.5)
                        <= 64.0) {
                    if (player.level().getBlockEntity(msg.tablePos)
                            instanceof StarlampCardTableBlockEntity be) {
                        be.handleClientAction(player, msg.action, msg.arg0, msg.text);
                    }
                }
            }
            ctx.get().setPacketHandled(true);
        }
    }
}
