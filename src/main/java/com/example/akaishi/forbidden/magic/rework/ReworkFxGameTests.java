package com.example.akaishi.forbidden.magic.rework;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkFxGameTests {
    @GameTest(template="brewing_empty")
    public static void terminal_receipt_keeps_only_finished_feedback(GameTestHelper helper) {
        for (var stop : ReworkCastSessions.Stop.values()) {
            var event = new ReworkCastFx(UUID.randomUUID(), 4, ReworkCastFx.Phase.STOP, 23, 7,
                    InteractionHand.OFF_HAND, new Vec3(1,2,3), new Vec3(5,6,7), 12, 1, .25f, 121, (short)stop.ordinal());
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                event.encode(buffer);
                helper.assertTrue(buffer.readableBytes()==97 && event.equals(ReworkCastFx.decode(buffer)),"Terminal packet layout");
                helper.assertTrue(!event.retainsAfterStop(ReworkCastFx.Phase.CHARGE),"Charge survived STOP");
                helper.assertTrue(event.retainsAfterStop(ReworkCastFx.Phase.FAIL),"Lost failure tail");
                helper.assertTrue(event.retainsAfterStop(ReworkCastFx.Phase.PULSE)==(stop==ReworkCastSessions.Stop.COMPLETE),"Late pulse after cancellation");
                buffer.clear();
                event.encode(buffer);
                buffer.writeByte(0);
                helper.assertTrue(ReworkCastFx.decode(buffer)==null,"Accepted trailing bytes");
            } finally {
                buffer.release();
            }
        }
        helper.succeed();
    }
}
