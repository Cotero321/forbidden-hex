package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.forge.armor.client.ForgedArmorRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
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
        consumer.accept(ForgedArmorRenderer.createItemExtension());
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
