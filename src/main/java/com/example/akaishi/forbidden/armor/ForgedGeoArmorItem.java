package com.example.akaishi.forbidden.armor;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;

public class ForgedGeoArmorItem extends ForgedArmorItem implements GeoItem {
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    ForgedGeoArmorItem(ArmorStyle style, ArmorPart part) {
        super(style, part);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                consumer.accept(com.example.akaishi.forbidden.forge.armor.client.ForgedArmorRenderer.createItemExtension()));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // The armor follows the wearer's existing humanoid pose.
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }
}
