/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import cn.pixelmc.starlampcards.entity.StarlampSeatProtection;
import java.util.Optional;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Brain.class, remap = false)
abstract class AttackMemoryMixin {
    // Some AI, including piglins, write this memory directly without Mob#setTarget.
    @Inject(
            method = {
                "setMemoryInternal(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/util/Optional;)V",
                "m_21941_(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/util/Optional;)V"
            },
            at = @At("HEAD"),
            cancellable = true)
    private void starlamp$skipSeatedTarget(
            MemoryModuleType<?> type,
            Optional<? extends ExpirableValue<?>> memory,
            CallbackInfo ci) {
        if (type == MemoryModuleType.ATTACK_TARGET
                && memory.isPresent()
                && StarlampSeatProtection.seated(memory.get().getValue())) ci.cancel();
    }
}
