package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import com.example.akaishi.forbidden.sound.composer.InkAcousticProfile;
import com.example.akaishi.forbidden.sound.composer.ModAudioCatalog;
import com.example.akaishi.forbidden.sound.composer.SoundCuePlan;
import com.example.akaishi.forbidden.sound.composer.SoundLayer;
import com.example.akaishi.forbidden.sound.composer.SoundPriority;
import com.example.akaishi.forbidden.sound.composer.WordAudioMixConfig;
import com.example.akaishi.forbidden.sound.composer.WordSpellAudioComposer;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 开发期客户端音效编排试听命令（{@code /fh_audio_preview}）：
 * 不改动任何服务端状态，用于在游戏内快速试听不同「墨 + 投送 + 效果 + 修饰词」的实时分层混音，
 * 以及试听本 Mod 全部已注册音效（词魔法、远古法术、BOSS、仪式、设备、UI、氛围）。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class ClientAudioPreviewCommand {
    private static final SuggestionProvider<CommandSourceStack> SUGGEST_INKS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(MagicInkTable.order(), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_DELIVERIES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(List.of("project", "channel", "attach", "place", "sweep", "orbit",
                    "self", "front", "self_pulse"), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_EFFECTS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(WordSoundCatalog.WORD_CUES.stream()
                    .filter(c -> !List.of("project", "channel", "attach", "place", "sweep", "orbit").contains(c))
                    .toList(), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_MODIFIERS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(List.of("none", "restrain", "weight", "expand", "focus",
                    "haste", "quick", "linger", "sustain", "delay", "echo", "ramp", "charge", "fork",
                    "scatter", "breach", "pierce", "steady", "reach", "guide", "fall", "rise", "vortex",
                    "curtain", "ring", "line", "wave", "dome", "rain", "chain"), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_SOURCES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(List.of("white", "life", "dark", "san", "neutral"), builder);

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ALL_SOUNDS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(ModAudioCatalog.all().stream()
                    .map(ResourceLocation::getPath)
                    .toList(), builder);

    private ClientAudioPreviewCommand() { }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        event.getDispatcher().register(Commands.literal("fh_audio_preview")
                .then(Commands.literal("status").executes(ctx -> {
                    say("[AudioPreview] " + SpellSoundHandler.INSTANCE.diagnostics());
                    return 1;
                }))
                .then(Commands.literal("mix").executes(ctx -> {
                    var cfg = WordAudioMixConfig.current();
                    var dyn = cfg.dynamics();
                    say(String.format(Locale.ROOT,
                            "[AudioPreview] word_mix schema=%d source=%s base=(word=%.2f phase=%.2f sec=%.2f self=%.2f erode=%.2f) dist=(def=%.0f rest=%.0f reach=%.0f) dyn=(crowd=%s duck=%dt amb=%.2f norm=%.2f imp=%.2f) sources=%d textures=%d",
                            cfg.schema(), cfg.loadedFromJson() ? "word_mix.json" : "defaults",
                            cfg.wordBaseVolume(), cfg.phaseBaseVolume(), cfg.secondaryVolumeScale(),
                            cfg.selfCastVolumeScale(), cfg.erosionTickVolumeScale(),
                            cfg.defaultMaxDistance(), cfg.restrainedMaxDistance(), cfg.reachMaxDistance(),
                            dyn.crowdAttenuateEnabled() ? "on" : "off", dyn.duckWindowTicks(),
                            dyn.duckAmbientScale(), dyn.duckNormalScale(), dyn.duckImportantScale(),
                            cfg.sources().size(), cfg.inkTextureSounds().size()));
                    return 1;
                }))
                .then(Commands.literal("sources").executes(ctx -> {
                    say("[AudioPreview] 四源声学档案:");
                    for (var entry : WordAudioMixConfig.current().sources().values()) {
                        say(String.format(Locale.ROOT, "  %s (%s): pitch=%.2f vol=%.2f jitterScale=%.2f stagger=%+dt — %s",
                                entry.sourceId(), entry.label(), entry.pitchMul(), entry.volumeMul(),
                                entry.jitterScale(), entry.staggerDelta(), entry.note()));
                    }
                    return 1;
                }))
                .then(Commands.literal("catalog").executes(ctx -> {
                    say("[AudioPreview] 全模组音效目录共 " + ModAudioCatalog.all().size() + " 条:");
                    for (var entry : ModAudioCatalog.groups().entrySet()) {
                        say("  " + entry.getKey().label() + " (" + entry.getKey().name() + "): " + entry.getValue().size());
                    }
                    return 1;
                }))
                .then(Commands.literal("inks").executes(ctx -> {
                    for (InkAcousticProfile p : InkAcousticProfile.all().values()) {
                        say(String.format(Locale.ROOT, "  %s (%s): pitch=%.2f jitter=±%.3f vol=%.2f stagger=%+dt — %s",
                                p.inkId(), p.label(), p.pitchBase(), p.pitchJitter(), p.volumeScale(),
                                p.staggerOffsetTicks(), p.characterNote()));
                    }
                    return 1;
                }))
                .then(Commands.literal("play")
                        .then(Commands.argument("sound", StringArgumentType.string()).suggests(SUGGEST_ALL_SOUNDS)
                                .executes(ctx -> previewAny(StringArgumentType.getString(ctx, "sound"), 1.0f, 0.8f))
                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(0.5f, 2.0f))
                                        .executes(ctx -> previewAny(
                                                StringArgumentType.getString(ctx, "sound"),
                                                FloatArgumentType.getFloat(ctx, "pitch"), 0.8f))
                                        .then(Commands.argument("volume", FloatArgumentType.floatArg(0.05f, 2.0f))
                                                .executes(ctx -> previewAny(
                                                        StringArgumentType.getString(ctx, "sound"),
                                                        FloatArgumentType.getFloat(ctx, "pitch"),
                                                        FloatArgumentType.getFloat(ctx, "volume")))))))
                .then(Commands.literal("crowd")
                        .executes(ctx -> previewCrowd("chi", "blast", 5))
                        .then(Commands.argument("ink", StringArgumentType.word()).suggests(SUGGEST_INKS)
                                .then(Commands.argument("effect", StringArgumentType.word()).suggests(SUGGEST_EFFECTS)
                                        .executes(ctx -> previewCrowd(
                                                StringArgumentType.getString(ctx, "ink"),
                                                StringArgumentType.getString(ctx, "effect"), 5))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(2, 8))
                                                .executes(ctx -> previewCrowd(
                                                        StringArgumentType.getString(ctx, "ink"),
                                                        StringArgumentType.getString(ctx, "effect"),
                                                        IntegerArgumentType.getInteger(ctx, "count")))))))
                .then(Commands.literal("word")
                        .then(Commands.argument("ink", StringArgumentType.word()).suggests(SUGGEST_INKS)
                                .then(Commands.argument("delivery", StringArgumentType.word()).suggests(SUGGEST_DELIVERIES)
                                        .then(Commands.argument("effect", StringArgumentType.word()).suggests(SUGGEST_EFFECTS)
                                                .executes(ctx -> previewWord(
                                                        StringArgumentType.getString(ctx, "ink"),
                                                        StringArgumentType.getString(ctx, "delivery"),
                                                        StringArgumentType.getString(ctx, "effect"),
                                                        "none", "neutral"))
                                                .then(Commands.argument("modifier", StringArgumentType.word()).suggests(SUGGEST_MODIFIERS)
                                                        .executes(ctx -> previewWord(
                                                                StringArgumentType.getString(ctx, "ink"),
                                                                StringArgumentType.getString(ctx, "delivery"),
                                                                StringArgumentType.getString(ctx, "effect"),
                                                                StringArgumentType.getString(ctx, "modifier"),
                                                                "neutral"))
                                                        .then(Commands.argument("source", StringArgumentType.word()).suggests(SUGGEST_SOURCES)
                                                                .executes(ctx -> previewWord(
                                                                        StringArgumentType.getString(ctx, "ink"),
                                                                        StringArgumentType.getString(ctx, "delivery"),
                                                                        StringArgumentType.getString(ctx, "effect"),
                                                                        StringArgumentType.getString(ctx, "modifier"),
                                                                        StringArgumentType.getString(ctx, "source"))))))))));
    }

    private static int previewAny(String soundArg, float pitch, float volume) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        ResourceLocation id;
        try {
            id = SoundLayer.parseId(soundArg);
        } catch (IllegalArgumentException invalid) {
            say("[AudioPreview] 无效音效 ID: " + soundArg);
            return 0;
        }
        if (!BuiltInRegistries.SOUND_EVENT.containsKey(id)) {
            say("[AudioPreview] 未注册音效: " + id);
            return 0;
        }
        Vec3 at = mc.player.getEyePosition().add(mc.player.getLookAngle().scale(2.0));
        boolean ui = id.getPath().startsWith("ui.");
        SoundLayer layer = ui
                ? SoundLayer.ui(id).pitch(pitch).volume(volume).build()
                : SoundLayer.of(id, SoundSource.PLAYERS, at)
                        .pitch(pitch).volume(volume).pitchJitter(0f).volumeJitter(0f)
                        .priority(SoundPriority.CRITICAL).maxDistance(32f).build();
        SpellSoundHandler.INSTANCE.playPlan(SoundCuePlan.of(layer));
        say(String.format(Locale.ROOT, "[AudioPreview] 播放 %s (pitch=%.2f, vol=%.2f%s)",
                id, pitch, volume, ui ? ", UI" : ""));
        return 1;
    }

    private static int previewWord(String ink, String deliveryCue, String effectCue, String modifierCue, String sourceCue) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;

        String deliveryLower = deliveryCue.toLowerCase(Locale.ROOT);
        String deliveryLabel;
        ReworkWordCatalog.Word deliveryWord = switch (deliveryLower) {
            case "self" -> { deliveryLabel = ReworkWordCatalog.MainDelivery.SELF.label(); yield null; }
            case "front" -> { deliveryLabel = ReworkWordCatalog.MainDelivery.FRONT.label(); yield null; }
            case "self_pulse" -> { deliveryLabel = ReworkWordCatalog.MainDelivery.SELF_PULSE.label(); yield null; }
            default -> {
                var w = ReworkWordCatalog.byId("forbidden_hex:word_" + deliveryLower);
                deliveryLabel = w != null ? w.label() : null;
                yield w;
            }
        };
        ReworkWordCatalog.Word effectWord = ReworkWordCatalog.byId("forbidden_hex:word_" + effectCue.toLowerCase(Locale.ROOT));
        if (deliveryLabel == null || effectWord == null) {
            say("[AudioPreview] 未知词名: delivery=" + deliveryCue + ", effect=" + effectCue);
            return 0;
        }
        ReworkWordCatalog.Word modWord = "none".equalsIgnoreCase(modifierCue)
                ? null : ReworkWordCatalog.byId("forbidden_hex:word_" + modifierCue.toLowerCase(Locale.ROOT));
        String sourceId = "neutral".equalsIgnoreCase(sourceCue) ? "preview" : sourceCue.toLowerCase(Locale.ROOT);

        List<ReworkFxDescriptor.WordCue> words = new ArrayList<>();
        if (deliveryWord != null) words.add(ReworkFxDescriptor.wordCue(deliveryWord));
        words.add(ReworkFxDescriptor.wordCue(effectWord));
        if (modWord != null) words.add(ReworkFxDescriptor.wordCue(modWord));

        var effect = new ReworkFxDescriptor.Effect(
                effectWord.id(), effectWord.traits().layer(), ink, ReworkFxDescriptor.texture(ink),
                ReworkFxDescriptor.darkBody(ink), 0, null, null, effectWord.durationTicks());
        var descriptor = new ReworkFxDescriptor(
                sourceId, "preview_tip", "preview_handle", "preview_core", deliveryLabel,
                List.of(), List.of(), List.of(), List.of(effect), effectWord.windupTicks(),
                words, Map.of(effectWord.id(), ink), false);

        Vec3 origin = mc.player.getEyePosition();
        Vec3 contact = origin.add(mc.player.getLookAngle().scale(3.0));
        UUID session = UUID.randomUUID();
        long tick = mc.level.getGameTime();

        var charge = new ReworkCastFx(session, 1, ReworkCastFx.Phase.CHARGE, tick, mc.player.getId(),
                InteractionHand.MAIN_HAND, origin, contact, -1, 0, 0.5f, 0, (short) 0);
        var commit = new ReworkCastFx(session, 2, ReworkCastFx.Phase.COMMIT, tick + 6, mc.player.getId(),
                InteractionHand.MAIN_HAND, origin, contact, -1, 0, 1.0f, 0, (short) 0);
        var hit = new ReworkCastFx(session, 3, ReworkCastFx.Phase.HIT, tick + 12, mc.player.getId(),
                InteractionHand.MAIN_HAND, origin, contact, -1, 0, 1.0f, 0, (short) 0);

        SoundCuePlan combined = SoundCuePlan.builder()
                .addAll(WordSpellAudioComposer.composeCast(charge, descriptor, true).plan())
                .addAll(WordSpellAudioComposer.composeCast(commit, descriptor, true).plan().shiftedBy(6))
                .addAll(WordSpellAudioComposer.composeCast(hit, descriptor, true).plan().shiftedBy(12))
                .build();

        SpellSoundHandler.INSTANCE.playPlan(combined);
        InkAcousticProfile profile = InkAcousticProfile.of(ink);
        WordAudioMixConfig.SourceRule srcRule = WordAudioMixConfig.current().source(sourceId);
        say(String.format(Locale.ROOT, "[AudioPreview] 源=%s(%s) 墨=%s(%s) %s+%s%s → %d 层:",
                srcRule.label(), srcRule.sourceId(), profile.label(), profile.inkId(), deliveryLabel, effectWord.label(),
                modWord != null ? "+" + modWord.label() : "", combined.size()));
        for (SoundLayer layer : combined.layers()) {
            say(String.format(Locale.ROOT, "  +%dt %-28s vol=%.2f pitch=%.2f±%.2f dist=%.0f [%s]",
                    layer.delayTicks(), layer.eventId(), layer.volume(), layer.pitch(), layer.pitchJitter(),
                    layer.maxDistance(), layer.priority()));
        }
        return 1;
    }

    private static int previewCrowd(String ink, String effectCue, int count) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        ReworkWordCatalog.Word effectWord = ReworkWordCatalog.byId("forbidden_hex:word_" + effectCue.toLowerCase(Locale.ROOT));
        if (effectWord == null) {
            say("[AudioPreview] 未知效果词: " + effectCue);
            return 0;
        }
        List<ReworkFxDescriptor.WordCue> words = List.of(
                ReworkFxDescriptor.wordCue(ReworkWordCatalog.WordKey.PLACE.word()),
                ReworkFxDescriptor.wordCue(ReworkWordCatalog.WordKey.VOLUME.word()),
                ReworkFxDescriptor.wordCue(effectWord));
        var effect = new ReworkFxDescriptor.Effect(
                effectWord.id(), effectWord.traits().layer(), ink, ReworkFxDescriptor.texture(ink),
                ReworkFxDescriptor.darkBody(ink), 0, null, null, effectWord.durationTicks());
        var descriptor = new ReworkFxDescriptor(
                MagicSource.DARK.id(), "preview_tip", "preview_handle", "preview_core",
                ReworkWordCatalog.WordKey.PLACE.label(),
                List.of(), List.of(), List.of(), List.of(effect), effectWord.windupTicks(),
                words, Map.of(effectWord.id(), ink), false);

        Vec3 base = mc.player.getEyePosition().add(mc.player.getLookAngle().scale(3.5));
        UUID session = UUID.randomUUID();
        long tick = mc.level.getGameTime();
        SoundCuePlan.Builder plan = SoundCuePlan.builder();
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / count;
            Vec3 hitPos = base.add(Math.cos(angle) * 1.4, 0, Math.sin(angle) * 1.4);
            var hit = new ReworkCastFx(session, i + 1, ReworkCastFx.Phase.HIT, tick, mc.player.getId(),
                    InteractionHand.MAIN_HAND, base, hitPos, 1000 + i, 0, 1.0f, 0, (short) 0);
            plan.addAll(WordSpellAudioComposer.composeCast(hit, descriptor, true).plan());
        }
        // 第 2 tick 注入 CRITICAL 破盾音验证 Ducking 闪避穿透
        plan.add(SoundLayer.builder(WordSoundCatalog.event("ward_break"), base)
                .volume(0.55f).pitch(0.95f).delay(2).priority(SoundPriority.CRITICAL).build());
        SpellSoundHandler.INSTANCE.playPlan(plan.build());
        say(String.format(Locale.ROOT, "[AudioPreview] 群伤压限+Ducking试听: 墨=%s 效果=%s 同tick命中=%d +2t破盾CRITICAL | %s",
                ink, effectWord.label(), count, SpellSoundHandler.INSTANCE.diagnostics()));
        return 1;
    }

    private static void say(String message) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal(message), false);
    }
}
