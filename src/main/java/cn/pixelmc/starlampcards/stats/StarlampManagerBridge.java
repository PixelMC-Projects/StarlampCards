/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.stats;

import com.google.gson.JsonParser;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraftforge.event.TickEvent;

/** Optional Manager API. Loading a world without Manager leaves local scoring intact. */
public final class StarlampManagerBridge {
    private record Access(Method scope, Method available, Method report) {}

    private static final Access ACCESS = lookup();

    private StarlampManagerBridge() {}

    private static Access lookup() {
        try {
            Class<?> api = Class.forName("com.pixelmc.pixelmcmanager.api.PlayerHubRankingsPlusApi");
            return new Access(
                    api.getMethod("starlampInstance"),
                    api.getMethod("available"),
                    api.getMethod("reportStarlampWin", UUID.class, UUID.class, int.class));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    public static String scope() {
        if (ACCESS == null) return "";
        try {
            return (String) ACCESS.scope.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return "";
        }
    }

    public static boolean acknowledges(StarlampWinStats.Report game, String raw) {
        if (raw == null || raw.length() > 4096) return false;
        try {
            var j = JsonParser.parseString(raw).getAsJsonObject();
            return game.match().toString().equals(j.get("matchId").getAsString())
                    && game.winner().toString().equals(j.get("winnerUuid").getAsString())
                    && j.getAsJsonPrimitive("recorded").isBoolean()
                    && j.getAsJsonPrimitive("wins").isNumber()
                    && j.get("wins").getAsBigDecimal().longValueExact() > 0;
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static CompletableFuture<Boolean> send(StarlampWinStats.Report game) {
        try {
            if (ACCESS != null
                    && game.scope().equals(scope())
                    && ACCESS.report.invoke(null, game.match(), game.winner(), game.humans())
                            instanceof CompletableFuture<?> f) {
                return f.thenApply(raw -> raw instanceof String s && acknowledges(game, s))
                        .orTimeout(12, java.util.concurrent.TimeUnit.SECONDS);
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
        }
        return CompletableFuture.completedFuture(false);
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (ACCESS == null || event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        String scope = scope();
        if (scope.isBlank()) return;
        try {
            if (!Boolean.TRUE.equals(ACCESS.available.invoke(null))) return;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return;
        }
        StarlampWinStats.get(server)
                .deliver(
                        scope,
                        Integer.toUnsignedLong(server.getTickCount()),
                        StarlampManagerBridge::send);
    }
}
