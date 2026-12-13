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
                for (var phase : new ReworkCastFx.Phase[] {ReworkCastFx.Phase.TRACE, ReworkCastFx.Phase.LINK,
                        ReworkCastFx.Phase.SCREEN_RIPPLE})
                    helper.assertTrue(event.retainsAfterStop(phase) == (stop == ReworkCastSessions.Stop.COMPLETE),
                            "Historical stroke retention after " + stop);
                for (var phase : new ReworkCastFx.Phase[] {ReworkCastFx.Phase.ORBIT, ReworkCastFx.Phase.ARM,
                        ReworkCastFx.Phase.ECHO, ReworkCastFx.Phase.HOLD, ReworkCastFx.Phase.SCREEN})
                    helper.assertTrue(!event.retainsAfterStop(phase), "Live state survived STOP " + phase);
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

    @GameTest(template="brewing_empty")
    public static void visual_receipts_validate_and_round_trip(GameTestHelper helper) {
        for (var phase : ReworkCastFx.Phase.values()) {
            if (!phase.visualOnly()) continue;
            short reason = (short) (phase == ReworkCastFx.Phase.ORBIT ? 7 : phase == ReworkCastFx.Phase.SCREEN ? 80 : 0);
            int target = switch (phase) {
                case EROSION -> 12;
                case TRACE -> ReworkCastFx.PROJECT_OUTLET_TRACE;
                default -> -1;
            };
            var event = new ReworkCastFx(UUID.randomUUID(), 1, phase, 23, 7,
                    InteractionHand.MAIN_HAND, Vec3.ZERO, new Vec3(1, 0, 0), target, 0, 0, 0, reason);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                event.encode(buffer);
                helper.assertTrue(buffer.readableBytes() == 97 && event.equals(ReworkCastFx.decode(buffer)),
                        "Visual packet round trip " + phase);
                buffer.clear();
                var invalid = new ReworkCastFx(event.session(), 1, phase, 23, 7, event.hand(),
                        Vec3.ZERO, new Vec3(Double.NaN, 0, 0), target, 0, 0, 0, reason);
                invalid.encode(buffer);
                helper.assertTrue(ReworkCastFx.decode(buffer) == null, "Accepted nonfinite " + phase);
            } finally {
                buffer.release();
            }
        }
        helper.succeed();
    }
}
