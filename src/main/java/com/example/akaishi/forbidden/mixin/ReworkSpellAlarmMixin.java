package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkRestraint;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventDispatcher;
import net.minecraft.world.level.gameevent.GameEventListenerRegistry;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameEventDispatcher.class)
public abstract class ReworkSpellAlarmMixin {
    @Redirect(method = "post", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gameevent/GameEventListenerRegistry;visitInRangeListeners(Lnet/minecraft/world/level/gameevent/GameEvent;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEvent$Context;Lnet/minecraft/world/level/gameevent/GameEventListenerRegistry$ListenerVisitor;)Z"))
    private boolean forbidden_hex$restrainAlarm(GameEventListenerRegistry registry, GameEvent event, Vec3 origin,
                                               GameEvent.Context context, GameEventListenerRegistry.ListenerVisitor visitor) {
        double radiusSquared = ReworkRestraint.alarmRadiusSquared(event, context);
        if (!Double.isFinite(radiusSquared)) return registry.visitInRangeListeners(event, origin, context, visitor);
        boolean[] visited = {false};
        registry.visitInRangeListeners(event, origin, context, (listener, position) -> {
            if (origin.distanceToSqr(position) <= radiusSquared) {
                visited[0] = true;
                visitor.visit(listener, position);
            }
        });
        return visited[0];
    }
}
