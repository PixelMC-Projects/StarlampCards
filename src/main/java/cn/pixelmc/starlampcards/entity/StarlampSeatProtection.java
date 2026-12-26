/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.entity;

import cn.pixelmc.starlampcards.StarlampCardsMod;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.server.commands.DamageCommand;
import net.minecraft.server.commands.KillCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-only rules for human occupants. No persistent player flags or inventory locks. */
@Mod.EventBusSubscriber(modid = StarlampCardsMod.MOD_ID)
public final class StarlampSeatProtection {
    private static final StackWalker CALLERS =
            StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private StarlampSeatProtection() {}

    public static boolean seated(Object entity) {
        return entity instanceof ServerPlayer player
                && player.getVehicle() instanceof StarlampSeatEntity seat
                && seat.holds(player);
    }

    // Inspect only an actual attempt to hurt a seated player. Damage types are insufficient:
    // /damage may select any type, and a boss can deal generic_kill or out_of_world itself.
    // No per-thread marker to leak through an exception or into the next tick.
    public static boolean inCommand() {
        return CALLERS.walk(
                frames ->
                        frames.anyMatch(
                                frame -> {
                                    Class<?> owner = frame.getDeclaringClass();
                                    return owner == CommandDispatcher.class
                                            || owner == KillCommand.class
                                            || owner == DamageCommand.class;
                                }));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (seated(event.getEntity()) && !inCommand()) event.setCanceled(true);
    }

    // Direct calls to actuallyHurt skip the attack event. Stop them here, before damage
    // reaches armor durability or absorption, without freezing legitimate effect changes.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingHurtEvent event) {
        if (seated(event.getEntity()) && !inCommand()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (seated(event.getEntity()) && !inCommand()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPickup(EntityItemPickupEvent event) {
        if (seated(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onXp(PlayerXpEvent.PickupXp event) {
        if (seated(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTarget(LivingChangeTargetEvent event) {
        // Read the final proposed target after redirects by other mods. Cancellation preserves
        // an unrelated current target and never passes null to StartAttacking's memory accessor.
        if (seated(event.getNewTarget())) event.setCanceled(true);
    }

    /** One local query on a successful mount, never on screen reopen, sync, or server tick. */
    public static void dropExistingTargets(ServerPlayer player) {
        for (Mob mob :
                player.serverLevel()
                        .getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(128.0))) {
            dropTarget(mob, player);
        }
    }

    /** Mobs in dormant chunks can reappear with a target from before the player sat down. */
    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Mob mob
                && event.getEntity() instanceof ServerPlayer player
                && seated(player)) dropTarget(mob, player);
    }

    private static void dropTarget(Mob mob, ServerPlayer player) {
        // The wither tracks each head independently of its ordinary mob target.
        if (mob instanceof WitherBoss wither) {
            for (int head = 0; head < 3; head++) {
                if (wither.getAlternativeTarget(head) == player.getId())
                    wither.setAlternativeTarget(head, 0);
            }
        }
        var brain = mob.getBrain();
        boolean chasing = mob.getTarget() == player;
        boolean remembered =
                brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                        && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player;
        if (remembered) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        if (chasing) mob.setTarget(null);
        if ((chasing || remembered) && mob.getTarget() == null) mob.getNavigation().stop();
    }
}
