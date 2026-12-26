/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.mixin;

import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Skip optional integrations before Mixin tries to resolve an absent third-party class. */
public final class StarlampMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        LoadingModList mods = LoadingModList.get();
        if (mods == null) return true;
        if (mixin.endsWith(".BackpackMagnetMixin"))
            return mods.getModFileById("sophisticatedcore") != null;
        if (mixin.endsWith(".CleaverCollectionMixin"))
            return mods.getModFileById("bielgg_spells") != null;
        if (mixin.endsWith(".MiniHudOverlayMixin")) return mods.getModFileById("bocchud") != null;
        return true;
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> mine, Set<String> other) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) {}

    @Override
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
}
