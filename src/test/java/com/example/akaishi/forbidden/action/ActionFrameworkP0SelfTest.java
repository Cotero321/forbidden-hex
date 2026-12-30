package com.example.akaishi.forbidden.action;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.client.cue.ActionCueFeedback;
import com.example.akaishi.forbidden.action.client.pose.ActionPoseEvents;
import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.example.akaishi.forbidden.action.client.pose.PoseLayer;
import com.example.akaishi.forbidden.action.client.render.ActionAnchorSnapshot;
import com.example.akaishi.forbidden.action.client.render.ForgedWeaponWorldFx;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.core.ActionTimelineProfile;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure-CPU + ASM bytecode standalone self-test for the 3 Action Framework P0 fixes:
 * <ol>
 *   <li>{@link ActionNetwork#playerController} live-resolves ServerPlayer across dimension change & respawn
 *       (never captures stale ServerPlayer in sync lambda);</li>
 *   <li>{@link ActionPoseEvents} calls unified {@code resetClientActionState()} on dimension/world change,
 *       resetting {@link ActionPosePipeline}, {@link ActionAnchorSnapshot} (decoupled from {@link ForgedWeaponWorldFx}),
 *       and {@link ForgedWeaponWorldFx};</li>
 *   <li>{@link com.example.akaishi.forbidden.action.net.ActionLifecycleEvents} wires {@link ActionInterruptPolicy#ON_MOVE}
 *       horizontal movement interrupt detection with zero idle overhead.</li>
 * </ol>
 */
public final class ActionFrameworkP0SelfTest {
    private ActionFrameworkP0SelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path classesRoot = args.length > 0
                ? Path.of(args[0])
                : Path.of("build", "classes", "java", "main");
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled classes directory not found: " + classesRoot.toAbsolutePath());
        }

        testLiveSyncTargetResolution();
        testMovementInterruptLogic();
        testItemSwapIdentityAndHotbarSlotLogic();
        testClientResetAndAnchorDecoupling();
        testUnifiedActionCueOrchestration();
        verifyBytecodeContracts(classesRoot);
        System.out.println("ActionFrameworkP0SelfTest: live player sync resolution, ON_MOVE re-latch, ON_ITEM_SWAP identity/slot detection, unified ActionCue orchestration, client dimension reset & probe cleanup, and ASM bytecode checks passed");
    }

    private record FakePlayerRef(int entityId, String dim, boolean removed) {
    }

    private static void testLiveSyncTargetResolution() {
        UUID playerId = UUID.randomUUID();
        FakePlayerRef oldOverworld = new FakePlayerRef(10, "minecraft:overworld", true);
        FakePlayerRef newEmber = new FakePlayerRef(42, "forbidden_hex:ember", false);
        Map<UUID, FakePlayerRef> onlinePlayers = new HashMap<>();
        onlinePlayers.put(playerId, newEmber);

        // 1. After respawn / dimension change, server lookup must override stale fallback
        FakePlayerRef resolved = ActionNetwork.resolveSyncTarget(
                playerId, onlinePlayers::get, oldOverworld, FakePlayerRef::removed);
        assertTrue(resolved == newEmber, "Must resolve new live player across dimension/respawn, got " + resolved);

        // 2. FakePlayer / test entity absent from online list falls back to live bound ref
        FakePlayerRef fakeLive = new FakePlayerRef(77, "minecraft:overworld", false);
        FakePlayerRef fallbackResolved = ActionNetwork.resolveSyncTarget(
                UUID.randomUUID(), onlinePlayers::get, fakeLive, FakePlayerRef::removed);
        assertTrue(fallbackResolved == fakeLive, "Must fall back to non-removed entity when absent from online list");

        // 3. If both online lookup and fallback are removed/absent, must return null (no stale broadcast)
        FakePlayerRef deadResolved = ActionNetwork.resolveSyncTarget(
                UUID.randomUUID(), onlinePlayers::get, oldOverworld, FakePlayerRef::removed);
        assertTrue(deadResolved == null, "Removed fallback must not be returned when player is offline");

        // 4. Online entry marked removed also falls back safely
        onlinePlayers.put(playerId, oldOverworld);
        FakePlayerRef removedOnlineFallback = ActionNetwork.resolveSyncTarget(
                playerId, onlinePlayers::get, fakeLive, FakePlayerRef::removed);
        assertTrue(removedOnlineFallback == fakeLive, "Removed online lookup must fall back to live ref");
    }

    private static void testMovementInterruptLogic() {
        ActionSpec moveInterruptSpec = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_p0_channel_move"), ActionChannel.UPPER_BODY, 40)
                .priority(500)
                .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT | ActionInterruptPolicy.ON_MOVE)
                .build();
        ActionSpec faceSpec = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_p0_face_steady"), ActionChannel.FACE, 40)
                .priority(300)
                .interruptFlags(ActionInterruptPolicy.ON_HIGHER_PRIORITY)
                .build();
        ActionSpec combatSpec = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_p0_combat_no_move"), ActionChannel.MAIN_HAND, 20)
                .priority(400)
                .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT)
                .build();

        ActionController controller = new ActionController();
        assertTrue(!controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, 100L),
                "Idle controller must report no ON_MOVE active");

        // Non-ON_MOVE combat action is ignored by ON_MOVE check & interrupt
        assertTrue(controller.tryStart(combatSpec, 100L, 1.0, 0), "Combat action should start");
        assertTrue(!controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, 105L),
                "DEFAULT_COMBAT action must not match ON_MOVE");
        controller.interruptBy(ActionInterruptPolicy.ON_MOVE);
        assertTrue(controller.isBusy(ActionChannel.MAIN_HAND), "DEFAULT_COMBAT action must survive ON_MOVE");
        controller.clearAll();

        // ON_MOVE UPPER_BODY + non-ON_MOVE FACE: ON_MOVE cancels only UPPER_BODY
        assertTrue(controller.tryStart(moveInterruptSpec, 200L, 1.0, 0), "ON_MOVE action should start");
        assertTrue(controller.tryStart(faceSpec, 200L, 1.0, 0), "FACE action should coexist");
        assertTrue(controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, 210L),
                "Active ON_MOVE action must be detected");
        assertTrue(!controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, 240L),
                "Expired ON_MOVE action must not report active");

        controller.interruptBy(ActionInterruptPolicy.ON_MOVE);
        assertTrue(!controller.isBusy(ActionChannel.UPPER_BODY), "ON_MOVE action must be cancelled");
        assertTrue(controller.isBusy(ActionChannel.FACE), "Non-ON_MOVE FACE channel must stay active");

        // Horizontal movement threshold checks
        assertTrue(!ActionNetwork.exceedsMoveInterruptThreshold(10.0, -4.0, 10.0, -4.0),
                "Zero displacement must not trigger ON_MOVE");
        assertTrue(!ActionNetwork.exceedsMoveInterruptThreshold(10.0, -4.0, 10.055, -4.0),
                "Sub-threshold micro-jitter (0.055) must not trigger ON_MOVE");
        assertTrue(!ActionNetwork.exceedsMoveInterruptThreshold(Double.NaN, 0.0, 5.0, 0.0),
                "Non-finite anchor must not trigger ON_MOVE");
        assertTrue(ActionNetwork.exceedsMoveInterruptThreshold(10.0, -4.0, 10.065, -4.0),
                "1-tick sneak displacement (0.065) must trigger ON_MOVE");
        assertTrue(ActionNetwork.exceedsMoveInterruptThreshold(0.0, 0.0, 0.05, 0.05),
                "Diagonal displacement (~0.0707) must trigger ON_MOVE");

        // Consecutive ON_MOVE actions on same channel must re-latch move anchor (sub-threshold drift must not carry over)
        ActionSpec chainMoveSpec = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_p0_chain_move"), ActionChannel.UPPER_BODY, 20)
                .priority(500)
                .cancelWindow(4, 20)
                .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT | ActionInterruptPolicy.ON_MOVE)
                .build();
        double[] playerPos = {10.0, -4.0};
        double[] latchedAnchor = {Double.NaN, Double.NaN};
        ActionController chained = new ActionController();
        chained.setSyncListener((ch, inst) -> {
            if (inst != null && ActionInterruptPolicy.has(inst.spec().interruptFlags(), ActionInterruptPolicy.ON_MOVE)) {
                latchedAnchor[0] = playerPos[0];
                latchedAnchor[1] = playerPos[1];
            } else if (!chained.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, 310L)) {
                latchedAnchor[0] = Double.NaN;
                latchedAnchor[1] = Double.NaN;
            }
        });
        assertTrue(chained.tryStart(chainMoveSpec, 300L, 1.0, 0), "First ON_MOVE action starts");
        assertTrue(latchedAnchor[0] == 10.0, "Initial anchor latched at 10.0");
        playerPos[0] = 10.045; // Sub-threshold drift during Action 1 (< 0.06)
        assertTrue(!ActionNetwork.exceedsMoveInterruptThreshold(latchedAnchor[0], latchedAnchor[1], playerPos[0], playerPos[1]),
                "0.045 drift within Action 1 must not interrupt");
        // Chain Action 2 inside cancelWindow: syncListener fires with non-null inst directly (no null in between)
        assertTrue(chained.tryStart(chainMoveSpec, 306L, 1.0, 0), "Second ON_MOVE action chains in cancel window");
        assertTrue(latchedAnchor[0] == 10.045, "Chained ON_MOVE action must re-latch fresh anchor at 10.045");
        playerPos[0] = 10.085; // Only 0.040 from Action 2 start, even though 0.085 from Action 1 start
        assertTrue(!ActionNetwork.exceedsMoveInterruptThreshold(latchedAnchor[0], latchedAnchor[1], playerPos[0], playerPos[1]),
                "Re-latched Action 2 must tolerate 0.040 drift without stale carry-over");
    }

    private static void testItemSwapIdentityAndHotbarSlotLogic() {
        // 1. Hotbar slot index switch (catches swapping between two identical items in different slots)
        assertTrue(!ActionNetwork.hasHotbarSlotChanged(-1, 0), "Unlatched slot must not trigger swap");
        assertTrue(!ActionNetwork.hasHotbarSlotChanged(2, 2), "Same hotbar slot must not trigger swap");
        assertTrue(ActionNetwork.hasHotbarSlotChanged(0, 1), "Switching hotbar slot 0 -> 1 must trigger ON_ITEM_SWAP");

        // 2. NBT identity comparison ignoring only durability Damage changes
        CompoundTag freshTag = new CompoundTag();
        freshTag.putString("ForgedArchetype", "greatsword");
        freshTag.putInt("Damage", 4);

        CompoundTag durabilityDamaged = freshTag.copy();
        durabilityDamaged.putInt("Damage", 5);
        assertTrue(ActionNetwork.areItemTagsEquivalentIgnoringDamage(freshTag, durabilityDamaged),
                "Durability loss mid-combo must NOT falsely trigger ON_ITEM_SWAP");

        CompoundTag uninitializedDurability = new CompoundTag();
        uninitializedDurability.putInt("Damage", 1);
        assertTrue(ActionNetwork.areItemTagsEquivalentIgnoringDamage(null, uninitializedDurability),
                "First point of durability damage on tagless item must NOT trigger ON_ITEM_SWAP");

        CompoundTag differentWeaponSameItem = freshTag.copy();
        differentWeaponSameItem.putString("ForgedArchetype", "katana");
        assertTrue(!ActionNetwork.areItemTagsEquivalentIgnoringDamage(freshTag, differentWeaponSameItem),
                "Swapping two same-Item weapons with different NBT must trigger ON_ITEM_SWAP");
        assertTrue(!ActionNetwork.areItemTagsEquivalentIgnoringDamage(freshTag, null),
                "Swapping tagged weapon to untagged same-Item weapon must trigger ON_ITEM_SWAP");
    }

    private static void testClientResetAndAnchorDecoupling() {
        ActionAnchorSnapshot.clear();
        UUID entityId = UUID.randomUUID();
        ActionAnchorSnapshot.capture(entityId, "test_generic_anchor", new Matrix4f(),
                Vec3.ZERO, new Vec3(0.0, 0.0, 1.5), 100L, 0.5f, 1.0f);
        assertTrue(ActionAnchorSnapshot.hasAnchor("test_generic_anchor"), "Snapshot should be captured");

        // ForgedWeaponWorldFx.clear() must NOT clear shared ActionAnchorSnapshot anymore
        ForgedWeaponWorldFx.clear();
        assertTrue(ActionAnchorSnapshot.hasAnchor("test_generic_anchor"),
                "ForgedWeaponWorldFx.clear() must be decoupled from ActionAnchorSnapshot");

        // ActionPoseEvents.resetClientActionState() must reset registered PoseLayers AND clear ActionAnchorSnapshot
        AtomicInteger resets = new AtomicInteger();
        PoseLayer probeLayer = new PoseLayer() {
            @Override
            public void reset() {
                resets.incrementAndGet();
            }
        };
        ActionPosePipeline.registerGlobal(probeLayer);
        try {
            ActionPoseEvents.resetClientActionState();
            assertTrue(resets.get() == 1, "resetClientActionState must invoke PoseLayer.reset(), count=" + resets.get());
            assertTrue(ActionAnchorSnapshot.isEmpty(), "resetClientActionState must clear ActionAnchorSnapshot");
        } finally {
            assertTrue(ActionPosePipeline.unregisterGlobal(probeLayer),
                    "unregisterGlobal must remove test probe layer cleanly");
        }
        ActionPoseEvents.resetClientActionState();
        assertTrue(resets.get() == 1, "Unregistered probe layer must not remain polluted in ActionPosePipeline");
    }

    private static void testUnifiedActionCueOrchestration() {
        ResourceLocation vfxId = new ResourceLocation(AkaishiMod.MOD_ID, "word_force_shockwave");
        ResourceLocation sfxId = new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos.sfx.shift_arrive");
        // Out-of-order cue registration must be canonically sorted by tick in ActionSpec
        ActionSpec spec = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_cue_orchestration"), ActionChannel.FULL_BODY, 24)
                .impacts(12)
                .cue(ActionCue.cameraImpulse(12, 0.30f, 16f))
                .cue(ActionCue.visualEffect(0, vfxId, ActionCue.Anchor.FEET, 1.5f, 0f, 1f, 0x9BE8FF, 0xFFFFFF, 16, 0.5f))
                .cue(ActionCue.hitstop(12, 3, 0.2f))
                .cue(ActionCue.gpuParticles(6, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.FORWARD,
                        2f, 0.3f, 96, 4.5f, 0.9f, 0xFFE3B8, 0xE06F3A, 20))
                .cue(ActionCue.sound(12, sfxId, 0.9f, 1.1f))
                .build();
        assertTrue(spec.cueCount() == 5, "Expected 5 cues, got " + spec.cueCount());
        assertTrue(spec.cue(0).tick() == 0 && spec.cue(1).tick() == 6 && spec.cue(2).tick() == 12,
                "Cues must be sorted by tick");

        // Reject cue tick exceeding action duration
        boolean rejected = false;
        try {
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_cue_overflow"), ActionChannel.MAIN_HAND, 10)
                    .cue(ActionCue.hitstop(11, 2, 0.2f))
                    .build();
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        assertTrue(rejected, "Cue tick > duration must be rejected");

        // Half-open cuesBetween traversal guarantees each cue fires once across stepped playback
        int firedTotal = 0;
        float prev = -1f;
        for (float t = 0f; t <= 24f; t += 2.5f) {
            var due = ActionTimelineProfile.cuesBetween(spec, prev, t);
            firedTotal += due.size();
            prev = t;
        }
        assertTrue(firedTotal == 5, "Each cue must fire exactly once across timeline, got " + firedTotal);
        assertTrue(ActionTimelineProfile.cuesBetween(spec, 12f, 12f).isEmpty(), "Zero-width step must not re-fire");
        assertTrue(ActionTimelineProfile.formatDiagnostics(spec, 12f, 100, 0).contains("cues=5"),
                "Diagnostics line must report cue count");

        // Pure-Java ImpulseChannel & HitstopChannel bounds + cooldown + expiry
        var impulse = new ActionCueFeedback.ImpulseChannel();
        assertTrue(impulse.trigger(100L, 5.0f, 6), "Impulse should trigger and clamp to MAX_IMPULSE_DEGREES");
        assertTrue(!impulse.trigger(101L, 0.2f, 6), "Weaker impulse during cooldown must be suppressed");
        for (double t = 99d; t <= 110d; t += 0.25d) {
            float val = impulse.sample(t);
            assertTrue(Float.isFinite(val) && Math.abs(val) <= ActionCueFeedback.MAX_IMPULSE_DEGREES + 1e-5f,
                    "Impulse sample out of bounds: " + val);
            if (t < 100d || t >= 106d) assertTrue(val == 0f, "Impulse leaked outside window at t=" + t);
        }
        assertTrue(ActionCueFeedback.distanceAttenuatedStrength(0.4f, 0d, 12d) > 0.39f
                        && ActionCueFeedback.distanceAttenuatedStrength(0.4f, 144d, 12d) == 0f,
                "Distance attenuation contract mismatch");

        var hitstop = new ActionCueFeedback.HitstopChannel();
        assertTrue(hitstop.trigger(200L, 3, 0.15f), "Hitstop should trigger");
        assertTrue(hitstop.active(200.5d) && hitstop.timeScale(200.0d) < 0.2f && hitstop.timeScale(203.0d) == 1f,
                "Hitstop timeScale envelope mismatch");
        hitstop.clear();
        assertTrue(!hitstop.active(200.5d) && hitstop.timeScale(200.5d) == 1f, "Hitstop clear must restore 1.0");
    }

    private static void verifyBytecodeContracts(Path classesRoot) throws IOException {
        // 1. ActionNetwork synthetic lambdas must NOT capture ServerPlayer parameter
        Path actionNetworkClass = classesRoot.resolve("com/example/akaishi/forbidden/action/net/ActionNetwork.class");
        assertTrue(Files.isRegularFile(actionNetworkClass), "Missing ActionNetwork.class");
        try (InputStream in = Files.newInputStream(actionNetworkClass)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    if (name.startsWith("lambda$playerController$")) {
                        assertTrue(!descriptor.contains("Lnet/minecraft/server/level/ServerPlayer;"),
                                "ActionNetwork.playerController lambda must NOT capture stale ServerPlayer: "
                                        + name + descriptor);
                    }
                    return null;
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }

        // 2. ActionLifecycleEvents.onPlayerTick must invoke tickServerPlayer + checkServerPlayerMovementInterrupt
        Map<String, Set<String>> lifecycleCalls = collectMethodCalls(
                classesRoot.resolve("com/example/akaishi/forbidden/action/net/ActionLifecycleEvents.class"));
        Set<String> onPlayerTickCalls = lifecycleCalls.getOrDefault("onPlayerTick", Set.of());
        assertTrue(onPlayerTickCalls.contains("com/example/akaishi/forbidden/action/net/ActionNetwork#tickServerPlayer"),
                "onPlayerTick must call ActionNetwork.tickServerPlayer");
        assertTrue(onPlayerTickCalls.contains("com/example/akaishi/forbidden/action/net/ActionNetwork#checkServerPlayerHotbarSwap"),
                "onPlayerTick must call ActionNetwork.checkServerPlayerHotbarSwap");
        assertTrue(onPlayerTickCalls.contains("com/example/akaishi/forbidden/action/net/ActionNetwork#checkServerPlayerMovementInterrupt"),
                "onPlayerTick must call ActionNetwork.checkServerPlayerMovementInterrupt");
        Set<String> onEquipCalls = lifecycleCalls.getOrDefault("onEquipmentChange", Set.of());
        assertTrue(onEquipCalls.contains("com/example/akaishi/forbidden/action/net/ActionNetwork#isSameEquippedItemIdentity"),
                "onEquipmentChange must call ActionNetwork.isSameEquippedItemIdentity");

        // 3. ActionPoseEvents.onClientTick & onLoggingOut must call resetClientActionState; resetClientActionState calls all 3
        Map<String, Set<String>> poseEventCalls = collectMethodCalls(
                classesRoot.resolve("com/example/akaishi/forbidden/action/client/pose/ActionPoseEvents.class"));
        assertTrue(poseEventCalls.getOrDefault("onClientTick", Set.of())
                        .contains("com/example/akaishi/forbidden/action/client/pose/ActionPoseEvents#resetClientActionState"),
                "ActionPoseEvents.onClientTick must call resetClientActionState on level change");
        assertTrue(poseEventCalls.getOrDefault("onLoggingOut", Set.of())
                        .contains("com/example/akaishi/forbidden/action/client/pose/ActionPoseEvents#resetClientActionState"),
                "ActionPoseEvents.onLoggingOut must call resetClientActionState");
        Set<String> resetCalls = poseEventCalls.getOrDefault("resetClientActionState", Set.of());
        assertTrue(resetCalls.contains("com/example/akaishi/forbidden/action/client/pose/ActionPosePipeline#resetAll"),
                "resetClientActionState must call ActionPosePipeline.resetAll");
        assertTrue(resetCalls.contains("com/example/akaishi/forbidden/action/client/render/ActionAnchorSnapshot#clear"),
                "resetClientActionState must call ActionAnchorSnapshot.clear");
        assertTrue(resetCalls.contains("com/example/akaishi/forbidden/action/client/render/ForgedWeaponWorldFx#clear"),
                "resetClientActionState must call ForgedWeaponWorldFx.clear");
        assertTrue(resetCalls.contains("com/example/akaishi/forbidden/action/client/cue/ActionCueDispatcher#clear"),
                "resetClientActionState must call ActionCueDispatcher.clear");
        assertTrue(resetCalls.contains("com/example/akaishi/forbidden/action/client/cue/ActionCueFeedback#clear"),
                "resetClientActionState must call ActionCueFeedback.clear");
        assertTrue(poseEventCalls.getOrDefault("onClientTick", Set.of())
                        .contains("com/example/akaishi/forbidden/action/client/cue/ActionCueDispatcher#tick"),
                "ActionPoseEvents.onClientTick must advance ActionCueDispatcher.tick");
        assertTrue(poseEventCalls.getOrDefault("onComputeCameraAngles", Set.of())
                        .contains("com/example/akaishi/forbidden/action/client/cue/ActionCueFeedback#applyCamera"),
                "ActionPoseEvents.onComputeCameraAngles must apply ActionCueFeedback.applyCamera");

        // 4. ForgedWeaponWorldFx.clear must NOT call ActionAnchorSnapshot.clear
        Map<String, Set<String>> fxCalls = collectMethodCalls(
                classesRoot.resolve("com/example/akaishi/forbidden/action/client/render/ForgedWeaponWorldFx.class"));
        assertTrue(!fxCalls.getOrDefault("clear", Set.of())
                        .contains("com/example/akaishi/forbidden/action/client/render/ActionAnchorSnapshot#clear"),
                "ForgedWeaponWorldFx.clear must no longer own ActionAnchorSnapshot.clear");

        // 5. All entity & weapon ActionSpec hosts must wire ActionCue orchestration in <clinit>
        for (String animClass : java.util.List.of(
                "com/example/akaishi/forbidden/boss/agaitolos/AgaitolosAnimations",
                "com/example/akaishi/forbidden/boss/chimera/ChimeraAnimations",
                "com/example/akaishi/forbidden/familiar/entity/FamiliarAnimations",
                "com/example/akaishi/forbidden/sanity/shadow/ShadowAnimations",
                "com/example/akaishi/forbidden/weapon/ForgedWeaponActions$Template")) {
            Map<String, Set<String>> calls = collectMethodCalls(classesRoot.resolve(animClass + ".class"));
            Set<String> clinit = calls.getOrDefault("<clinit>", Set.of());
            assertTrue(clinit.contains("com/example/akaishi/forbidden/action/core/ActionSpec$Builder#cue"),
                    animClass + " must wire unified ActionCue orchestration");
        }
    }

    private static Map<String, Set<String>> collectMethodCalls(Path classFile) throws IOException {
        assertTrue(Files.isRegularFile(classFile), "Missing class file: " + classFile);
        Map<String, Set<String>> calls = new HashMap<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    Set<String> targets = calls.computeIfAbsent(name, ignored -> new HashSet<>());
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName,
                                                    String mDesc, boolean isInterface) {
                            targets.add(owner + "#" + mName);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return calls;
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }
}
