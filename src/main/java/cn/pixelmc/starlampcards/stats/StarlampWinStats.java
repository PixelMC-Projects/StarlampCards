/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.stats;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld-persisted real-human match win ledger for Starlamp Cards (idempotent by {@code
 * matchId}). Works standalone without PixelMC Manager.
 */
public final class StarlampWinStats extends SavedData {
    private static final String DATA_NAME = "starlampcards_human_wins";
    private final Map<UUID, Integer> winCounts = new HashMap<>();
    private final Set<UUID> recordedMatches = new HashSet<>();

    public static StarlampWinStats get(MinecraftServer server) {
        if (!server.isSameThread()) {
            throw new IllegalStateException("Read StarlampCards win stats on the server thread");
        }
        return server.overworld()
                .getDataStorage()
                .computeIfAbsent(StarlampWinStats::load, StarlampWinStats::new, DATA_NAME);
    }

    // Only unacknowledged reports carry a winner. Once acknowledged we retain just the
    // existing local deduplication id and aggregate. All mutations run on the world thread.
    public record Report(UUID match, UUID winner, int humans, String scope) {}

    private final java.util.LinkedHashMap<UUID, Report> pending = new java.util.LinkedHashMap<>();
    private java.util.concurrent.CompletableFuture<Boolean> receipt;
    private Report sending;
    private long nextTry;
    private int failures;

    public boolean recordHumanWin(UUID match, UUID winner, int humans, String scope) {
        if (humans < 2 || humans > 4 || !recordWin(match, winner)) return false;
        if (scope != null && !scope.isBlank() && scope.length() <= 64)
            pending.put(match, new Report(match, winner, humans, scope));
        return true;
    }

    public int pendingReports() {
        return pending.size();
    }

    /** One in-flight result per world. Never join a network operation on the tick thread. */
    public void deliver(
            String scope,
            long tick,
            java.util.function.Function<Report, java.util.concurrent.CompletableFuture<Boolean>>
                    send) {
        if (sending != null) {
            if (receipt != null && !receipt.isDone()) return;
            boolean ack = false;
            try {
                ack = receipt != null && Boolean.TRUE.equals(receipt.getNow(false));
            } catch (RuntimeException ignored) {
            }
            var prior = sending;
            sending = null;
            receipt = null;
            if (ack) {
                pending.remove(prior.match());
                setDirty();
                failures = 0;
                nextTry = 0;
            } else {
                // Let later games through even if the first report awaits player admission.
                pending.remove(prior.match());
                pending.put(prior.match(), prior);
                nextTry = tick + Math.min(6000L, 100L << Math.min(6, failures++));
            }
        }
        if (tick < nextTry || scope == null || scope.isEmpty() || pending.isEmpty()) return;
        for (var candidate : pending.values()) {
            if (!scope.equals(candidate.scope())) continue;
            sending = candidate;
            try {
                receipt = send.apply(candidate);
            } catch (RuntimeException | LinkageError ignored) {
                receipt = null;
            }
            return;
        }
    }

    public boolean recordWin(UUID matchId, UUID winnerUuid) {
        if (matchId == null || winnerUuid == null) {
            return false;
        }
        if (!recordedMatches.add(matchId)) {
            return false;
        }
        int prev = winCounts.getOrDefault(winnerUuid, 0);
        if (prev < Integer.MAX_VALUE) {
            winCounts.put(winnerUuid, prev + 1);
        }
        setDirty();
        return true;
    }

    public int count(UUID playerUuid) {
        return playerUuid == null ? 0 : winCounts.getOrDefault(playerUuid, 0);
    }

    public Map<UUID, Integer> snapshot() {
        return Map.copyOf(winCounts);
    }

    public static StarlampWinStats load(CompoundTag root) {
        StarlampWinStats stats = new StarlampWinStats();
        for (Tag entry : root.getList("WinCounts", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            int count = row.getInt("Count");
            if (row.hasUUID("Winner") && count > 0) {
                stats.winCounts.put(row.getUUID("Winner"), count);
            }
        }
        for (Tag entry : root.getList("Matches", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (row.hasUUID("MatchId")) {
                stats.recordedMatches.add(row.getUUID("MatchId"));
            }
        }
        for (Tag entry : root.getList("PendingReports", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (!row.hasUUID("MatchId") || !row.hasUUID("Winner")) continue;
            UUID mid = row.getUUID("MatchId");
            int humans = row.getInt("Humans");
            String scope = row.getString("Scope");
            if (!stats.recordedMatches.contains(mid)
                    || scope.isBlank()
                    || scope.length() > 64
                    || humans < 2
                    || humans > 4) continue;
            stats.pending.putIfAbsent(mid, new Report(mid, row.getUUID("Winner"), humans, scope));
        }
        return stats;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        root.putInt("Version", 2);
        ListTag outbox = new ListTag();
        for (Report game : pending.values()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("MatchId", game.match());
            row.putUUID("Winner", game.winner());
            row.putInt("Humans", game.humans());
            row.putString("Scope", game.scope());
            outbox.add(row);
        }
        root.put("PendingReports", outbox);
        ListTag counts = new ListTag();
        winCounts.forEach(
                (winner, count) -> {
                    CompoundTag row = new CompoundTag();
                    row.putUUID("Winner", winner);
                    row.putInt("Count", count);
                    counts.add(row);
                });
        root.put("WinCounts", counts);
        ListTag matches = new ListTag();
        for (UUID mid : recordedMatches) {
            CompoundTag row = new CompoundTag();
            row.putUUID("MatchId", mid);
            matches.add(row);
        }
        root.put("Matches", matches);
        return root;
    }
}
