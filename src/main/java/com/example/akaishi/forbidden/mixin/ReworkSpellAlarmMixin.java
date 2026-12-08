package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkRestraint;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventDispatcher;
import net.minecraft.world.level.gameevent.GameEventListenerRegistry;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameEventDispatcher.class)
public abstract class ReworkSpellAlarmMixin {
    @WrapOperation(method = "post", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gameevent/GameEventListenerRegistry;visitInRangeListeners(Lnet/minecraft/world/level/gameevent/GameEvent;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEvent$Context;Lnet/minecraft/world/level/gameevent/GameEventListenerRegistry$ListenerVisitor;)Z"))
    private boolean forbidden_hex$restrainAlarm(GameEventListenerRegistry registry, GameEvent event, Vec3 origin,
                                               GameEvent.Context context, GameEventListenerRegistry.ListenerVisitor visitor,
                                               Operation<Boolean> original) {
        double radiusSquared = ReworkRestraint.alarmRadiusSquared(event, context);
        if (!Double.isFinite(radiusSquared)) return original.call(registry, event, origin, context, visitor);
        boolean[] visited = {false};
        GameEventListenerRegistry.ListenerVisitor restricted = (listener, position) -> {
            if (origin.distanceToSqr(position) <= radiusSquared) {
                visited[0] = true;
                visitor.visit(listener, position);
            }
        };
        boolean dispatched = original.call(registry, event, origin, context, restricted);
        return dispatched && visited[0];
    }
}
