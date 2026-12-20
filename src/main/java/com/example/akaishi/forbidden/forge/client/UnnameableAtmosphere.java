package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.forge.client.hud.WandCoreSelector;
import com.example.akaishi.forbidden.unnameable.UnnameableUneaseModel.Stage;
import com.example.akaishi.forbidden.sanity.ClientSanityVision;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.emission.EmissionSchedule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Drives the local envelope and the mutually exclusive peripheral and footsteps events. */
public final class UnnameableAtmosphere {
    public static final UnnameableAtmosphere INSTANCE = new UnnameableAtmosphere();
    private static final int COOLDOWN = 90 * 20;

    private long seed;
    private long clock;
    private long nextCheck;
    private long peripheralReady;
    private long echoReady;
    private Stage scheduledStage;
    private float gain = 1f;
    private float entry;
    private boolean active;
    private boolean safe;
    private int side;
    private int tint;
    private long peripheralStart;
    private int peripheralLength;
    private int previousTurn;
    private float previousYaw;
    private boolean turnReady;
    private long lastTurn;
    private double worldFov;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void rememberWorldFov(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov()) {
            worldFov = event.getFOV();
        }
    }

    private UnnameableAtmosphere() {}

    public static float soundGain(SoundSource source) {
        return source == SoundSource.AMBIENT || source == SoundSource.WEATHER ? INSTANCE.gain : 1f;
    }

    static boolean blocked(Minecraft minecraft) {
        return minecraft.screen != null || WandCoreSelector.isOpen();
    }

    void reset() {
        seed = clock = nextCheck = peripheralReady = echoReady = lastTurn = 0;
        scheduledStage = null;
        previousTurn = side = 0;
        turnReady = active = safe = false;
        entry = 0;
        worldFov = 0;
        gain = 1;
        UnnameableFootsteps.reset();
    }

    void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!player.isAlive()) {
            reset();
            UnnameableClientExposure.reset();
            return;
        }
        if (clock == 0) {
            seed = player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits();
        }
        clock++;
        active = UnnameableClientExposure.amplifier(player) >= 0;
        safe = active && (UnnameableClientExposure.resolved().combatSafe()
                || !minecraft.level.getEntitiesOfClass(AgaitolosEntity.class,
                        player.getBoundingBox().inflate(64), AgaitolosEntity::isAlive).isEmpty()
                || minecraft.gui.getBossOverlay().shouldDarkenScreen()
                || minecraft.gui.getBossOverlay().shouldPlayMusic());
        entry = Mth.clamp(entry + (active ? 1f / 40 : -1f / 80), 0, 1);
        float limit = safe ? .13f : .30f;
        float target = active ? 1 - limit * entry * UnnameableClientExposure.unease() : 1f;
        gain = Mth.approach(gain, target, active ? .0075f : .004f);

        float yaw = player.getYRot();
        float delta = Mth.wrapDegrees(yaw - previousYaw);
        if (turnReady && Math.abs(delta) >= .85f) {
            lastTurn = clock;
            previousTurn = delta > 0 ? 1 : -1;
        }
        turnReady = true;
        previousYaw = yaw;

        if (!active || safe || blocked(minecraft) || minecraft.getCameraEntity() != player
                || !minecraft.options.getCameraType().isFirstPerson()) {
            cancel(minecraft);
            return;
        }

        boolean busy = UnnameableFootsteps.tick(minecraft, clock);
        if (side != 0 && clock - peripheralStart >= peripheralLength) {
            side = 0;
        }
        Stage stage = UnnameableClientExposure.stage();
        if (scheduledStage != stage) {
            schedule(stage);
        }
        if (nextCheck == 0 || clock < nextCheck || busy || side != 0) {
            return;
        }

        boolean echo = stage.ordinal() >= Stage.ERODING.ordinal() && clock >= echoReady
                && sample(1) < .60 && UnnameableFootsteps.queue(clock, sample(2), sample(3), sample(4));
        if (echo) {
            echoReady = clock + COOLDOWN;
        } else if (clock >= peripheralReady && peripheralScale(minecraft) > 0f) {
            // Let an anomaly sit at the edge of a real turn. A missed window does not accumulate.
            if (lastTurn == 0 || clock - lastTurn > 4) {
                if (clock < nextCheck + 80) {
                    return;
                }
            } else {
                side = previousTurn;
                tint = UnnameableClientExposure.resolved().tint();
                peripheralStart = clock;
                peripheralLength = 10 + (int) (sample(5) * 7);
                peripheralReady = clock + COOLDOWN;
            }
        }
        schedule(stage);
    }

    private void cancel(Minecraft minecraft) {
        side = 0;
        nextCheck = 0;
        scheduledStage = null;
        lastTurn = 0;
        UnnameableFootsteps.cancel(minecraft, !active);
    }

    private void schedule(Stage stage) {
        scheduledStage = stage;
        nextCheck = switch (stage) {
            case LATENT -> 0;
            case SEEPING -> clock + 800 + (long) (sample(0) * 601);
            case ERODING -> clock + 360 + (long) (sample(0) * 341);
            case SATURATED -> clock + 200 + (long) (sample(0) * 201);
        };
    }

    private double sample(long channel) {
        return EmissionSchedule.eventSample(seed, 0, clock, channel);
    }

    private static float peripheralScale(Minecraft minecraft) {
        var settings = VisualLibrary.settings();
        return settings.postEffects()
                ? (float) settings.postStrength() * minecraft.options.screenEffectScale().get().floatValue()
                : 0f;
    }

    @SubscribeEvent
    public void beforeHud(RenderGuiEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (blocked(minecraft) || minecraft.options.hideGui || minecraft.player == null) {
            return;
        }
        var graphics = event.getGuiGraphics();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        if (peripheralScale(minecraft) > 0f) {
            drawSanityFallback(graphics, width, height);
        }
        if (side == 0 || !active || safe
                || !minecraft.player.isAlive()
                || UnnameableClientExposure.amplifier(minecraft.player) < 0
                || !minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        float partial = minecraft.isPaused() ? 0 : event.getPartialTick();
        float age = (clock - peripheralStart + partial) / peripheralLength;
        float envelope = Mth.clamp(age / .20f, 0, 1) * Mth.clamp((1 - age) / .80f, 0, 1);
        float strength = envelope * peripheralScale(minecraft) * (.48f + .52f * UnnameableClientExposure.unease());
        if (strength <= 0) {
            return;
        }
        // Forge submits this after the final world image and before all HUD overlays.
        // Draw only within the outermost 10%, also checking the actual camera projection.
        double tanHorizontal = Math.tan(Math.toRadians(worldFov / 2d))
                * event.getWindow().getWidth() / event.getWindow().getHeight();
        int available = (int) (width * Math.min(.10, .5 - .5 * Math.tan(Math.toRadians(17.5)) / tanHorizontal));
        if (!(worldFov > 0 && worldFov < 180) || available < 4) {
            return;
        }
        int rgb = tint == 0 ? 0x151821 : 0x121417
                + (((tint >> 16 & 255) / 8) << 16) + (((tint >> 8 & 255) / 8) << 8) + (tint & 255) / 8;
        int center = height / 2;
        for (int band = 0; band < 8; band++) {
            int outer = available * band / 8;
            int inner = available * (band + 1) / 8;
            float edge = 1f - (band + .5f) / 8f;
            int color = (int) (102 * strength * edge * edge) << 24 | rgb;
            int x0 = side < 0 ? outer : width - inner;
            int x1 = side < 0 ? inner : width - outer;
            int span = (int) (height * (.35f - .16f * band / 8f));
            graphics.fillGradient(x0, center - span, x1, center, rgb, color);
            graphics.fillGradient(x0, center, x1, center + span, color, rgb);
        }
    }

    private static void drawSanityFallback(GuiGraphics graphics, int screenWidth, int screenHeight) {
        if (!ForbiddenPostEffects.sanityPostActive() && ClientSanityVision.active()) {
            float gray = ClientSanityVision.gray();
            float blood = ClientSanityVision.blood();
            int red = Math.round(45f + 64f * blood);
            int green = Math.round(88f - 42f * blood);
            int blue = Math.round(105f - 19f * blood);
            int tint = (red << 16) | (green << 8) | blue;
            int band = Math.max(4, Math.round(Math.min(screenWidth, screenHeight) * 0.07f));
            int extent = Math.min(band * 2, Math.min(screenWidth, screenHeight) / 2);
            for (int inset = 0; inset < extent; inset++) {
                float falloff = 1f - (float) inset / Math.max(1, extent);
                int alpha = Math.round(150f * gray * falloff * falloff);
                if (alpha == 0) continue;
                int color = (alpha << 24) | tint;
                graphics.fill(inset, inset, screenWidth - inset, inset + 1, color);
                graphics.fill(inset, screenHeight - inset - 1, screenWidth - inset, screenHeight - inset, color);
                graphics.fill(inset, inset + 1, inset + 1, screenHeight - inset - 1, color);
                graphics.fill(screenWidth - inset - 1, inset + 1, screenWidth - inset, screenHeight - inset - 1, color);
            }
        }
    }
}
