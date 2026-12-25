/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.stats;

import net.minecraft.server.MinecraftServer;

import java.util.Map;
import java.util.UUID;

/** Read-only real-human match win totals for the current save. Call on the server thread. */
public final class StarlampStatsApi {
    private StarlampStatsApi() {}

    public static int getHumanWinCount(MinecraftServer server, UUID playerUuid) {
        return StarlampWinStats.get(server).count(playerUuid);
    }

    /** Immutable snapshot of real-human win counts; opponent identities are never exposed. */
    public static Map<UUID, Integer> getAllHumanWinCounts(MinecraftServer server) {
        return StarlampWinStats.get(server).snapshot();
    }
}
