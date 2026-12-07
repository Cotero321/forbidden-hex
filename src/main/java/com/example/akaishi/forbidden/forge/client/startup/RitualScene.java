package com.example.akaishi.forbidden.forge.client.startup;

/** Positions are in the approved 480 x 270 pixel composition, UVs in the 512 x 1024 atlas. */
public final class RitualScene {
    public interface Canvas {
        void blit(int destX, int destY, int texU, int texV, int width, int height, int alpha);

        void fill(int destX, int destY, int width, int height, int rgb, int alpha);
    }

    private static final double TWO_PI = Math.PI * 2.0;

    private static final int[][] FLAMES = {
            {29, 151}, {35, 155}, {39, 145}, {120, 153}, {127, 150},
            {352, 152}, {360, 155}, {433, 149}, {440, 143}, {445, 154}
    };

    private static final int[][] CANDLE_PATCHES = {
            {0, 108, 0, 712, 96, 120},
            {84, 108, 100, 712, 96, 112},
            {300, 108, 200, 712, 96, 112},
            {384, 108, 300, 712, 96, 120}
    };

    private static final int[][] SEAL_SECTORS = {
            {213, 9, 0, 512, 56, 28},
            {263, 25, 64, 512, 36, 24},
            {296, 77, 128, 512, 28, 44},
            {263, 115, 192, 512, 45, 45},
            {212, 148, 256, 512, 56, 28},
            {173, 115, 320, 512, 45, 45},
            {157, 78, 384, 512, 28, 42},
            {180, 25, 448, 512, 38, 26}
    };

    private static final int[][] VOICES = {
            {111, 91}, {371, 119}, {114, 124}, {368, 80}, {109, 91}, {377, 132},
            {110, 128}, {370, 98}, {108, 106}, {359, 125}, {365, 106}
    };

    private static final int[][][] ZH_SLICES = {
            {{40, 12}, {52, 12}, {64, 10}, {76, 12}},
            {{40, 12}, {52, 12}, {64, 12}, {76, 12}},
            {{40, 12}, {52, 12}, {64, 12}, {76, 12}},
            {{40, 12}, {52, 12}, {64, 12}, {76, 12}},
            {{34, 12}, {46, 12}, {58, 12}, {70, 12}, {82, 10}},
            {{40, 12}, {52, 12}, {64, 12}, {76, 12}},
            {{46, 12}, {58, 12}, {70, 12}},
            {{34, 12}, {46, 10}, {58, 12}, {70, 11}, {82, 12}},
            {{28, 12}, {40, 12}, {52, 12}, {64, 12}, {76, 12}, {88, 12}},
            {{40, 12}, {52, 12}, {64, 12}, {76, 12}},
            {{28, 12}, {40, 12}, {52, 11}, {64, 12}, {76, 12}, {88, 12}}
    };

    private static final int[][][] EN_SLICES = {
            {{15, 9}, {24, 5}, {29, 8}, {41, 8}, {49, 7}, {56, 7}, {67, 8}, {75, 6}, {81, 7}, {88, 6}, {98, 5}, {103, 5}, {108, 6}},
            {{25, 5}, {30, 5}, {39, 6}, {45, 6}, {51, 11}, {62, 6}, {68, 11}, {79, 7}, {86, 6}, {92, 6}, {98, 6}},
            {{4, 8}, {12, 8}, {20, 6}, {30, 6}, {36, 8}, {44, 6}, {50, 6}, {60, 7}, {67, 6}, {77, 5}, {82, 8}, {90, 6}, {100, 6}, {106, 7}, {113, 11}},
            {{19, 12}, {31, 8}, {39, 7}, {50, 10}, {60, 8}, {68, 5}, {73, 6}, {79, 7}, {86, 6}, {92, 6}, {98, 6}, {104, 6}},
            {{15, 9}, {24, 7}, {31, 7}, {42, 8}, {50, 6}, {56, 7}, {63, 6}, {69, 8}, {81, 5}, {86, 5}, {95, 5}, {100, 7}, {107, 7}},
            {{29, 8}, {37, 7}, {44, 11}, {55, 6}, {65, 6}, {71, 4}, {75, 7}, {82, 6}, {88, 6}, {94, 6}},
            {{37, 5}, {42, 5}, {51, 4}, {55, 5}, {60, 6}, {66, 5}, {71, 6}, {77, 8}, {85, 6}},
            {{4, 10}, {14, 8}, {26, 6}, {32, 6}, {38, 8}, {46, 7}, {57, 5}, {62, 8}, {74, 5}, {79, 8}, {87, 6}, {97, 7}, {104, 7}, {111, 8}, {119, 6}},
            {{5, 9}, {14, 6}, {23, 7}, {30, 6}, {36, 5}, {44, 5}, {49, 7}, {56, 6}, {62, 6}, {68, 7}, {78, 4}, {82, 5}, {87, 5}, {95, 7}, {102, 6}, {108, 10}, {118, 6}},
            {{37, 5}, {42, 5}, {51, 5}, {56, 6}, {66, 8}, {74, 6}, {80, 6}, {86, 6}},
            {{8, 8}, {16, 7}, {23, 6}, {32, 6}, {38, 5}, {43, 5}, {48, 6}, {54, 5}, {59, 4}, {63, 7}, {70, 6}, {79, 4}, {83, 5}, {91, 10}, {101, 6}, {107, 7}, {114, 6}}
    };

    private static final float[] STAGES = {0.0f, 0.18f, 0.36f, 0.56f, 0.76f, 0.96f};

    private static final double[][] EMBERS = {
            {34, 145, 12.0, 0.0},
            {124, 148, 14.0, 1.3},
            {356, 149, 13.0, 2.7},
            {438, 143, 15.0, 4.1},
            {184, 128, 11.0, 0.9},
            {298, 125, 11.0, 3.2}
    };

    private final long startNanos = System.nanoTime();
    private double lastTime = -1.0;
    private double beatPhase;
    private double veinTravel;
    private int stage;
    private int previousStage = -1;
    private double stageChanged;
    private float furthest;
    private float shown;
    private boolean climaxLatched;
    private double climaxAt = -1.0;

    public void draw(Canvas canvas, float progress, boolean chinese) {
        draw(canvas, progress, chinese, false);
    }

    public synchronized void draw(Canvas canvas, float progress, boolean chinese, boolean completed) {
        double elapsed = (System.nanoTime() - startNanos) * 1.0e-9;
        double delta = lastTime < 0.0 ? 0.0 : Math.max(0.0, Math.min(0.1, elapsed - lastTime));
        lastTime = elapsed;

        if (completed && !climaxLatched) {
            climaxLatched = true;
            climaxAt = elapsed;
        }
        boolean inClimax = climaxLatched;
        float clampedProgress = inClimax ? 1.0f : clamp01(progress);
        furthest = Math.max(furthest, clampedProgress);

        if (delta > 0.0) {
            float gap = furthest - shown;
            if (gap > 0.0f) {
                float pursuitRate = inClimax ? Math.max(3.2f, gap * 7.5f) : Math.max(0.28f, gap * 2.6f);
                shown = Math.min(furthest, shown + (float) (pursuitRate * delta));
            }
            double bpm = 46.0 + shown * 26.0 + (inClimax ? 8.0 : 0.0);
            beatPhase = (beatPhase + delta * bpm / 60.0) % 1.0;
            veinTravel += delta * (74.0 + shown * 38.0);
        } else if (inClimax && shown < 1.0f && climaxAt >= 0.0 && elapsed - climaxAt > 0.16) {
            shown = 1.0f;
        }

        double climaxAge = inClimax && climaxAt >= 0.0 ? Math.max(0.0, elapsed - climaxAt) : 0.0;
        double hush = inClimax
                ? smoothstep(climaxAge / 0.14) * (1.0 - smoothstep((climaxAge - 0.14) / 0.12))
                : 0.0;
        double awaken = inClimax ? smoothstep((climaxAge - 0.18) / 0.30) : 0.0;
        double introLift = smoothstep((elapsed - 0.12) / 0.72);
        double flameLift = smoothstep(elapsed / 0.28);
        double beat = heartbeat(beatPhase);
        int tick = (int) (elapsed * 5.0);

        canvas.blit(0, 0, 0, 0, 480, 270, 255);

        for (int patchIndex = 0; patchIndex < CANDLE_PATCHES.length; patchIndex++) {
            int[] patch = CANDLE_PATCHES[patchIndex];
            double flicker = 0.34
                    + 0.22 * Math.sin(elapsed * (4.1 + patchIndex * 0.7) + patchIndex * 1.9)
                    + 0.14 * Math.sin(elapsed * (9.3 + patchIndex * 1.1) + patchIndex * 3.1);
            int patchAlpha = opacity((flicker + shown * 0.12) * (1.0 - 0.35 * hush) * introLift);
            if (patchAlpha > 0) {
                canvas.blit(patch[0], patch[1], patch[2], patch[3], patch[4], patch[5], patchAlpha);
            }
        }

        for (int sectorIndex = 0; sectorIndex < SEAL_SECTORS.length; sectorIndex++) {
            int[] sector = SEAL_SECTORS[sectorIndex];
            double reveal = smoothstep(shown * 8.4 - sectorIndex * 0.92);
            if (reveal <= 0.0) continue;
            int sectorAlpha = opacity(reveal * (0.72 + 0.28 * beat + 0.22 * awaken));
            if (sectorAlpha > 0) {
                canvas.blit(sector[0], sector[1], sector[2], sector[3], sector[4], sector[5], sectorAlpha);
            }
        }

        double hexReveal = smoothstep((shown - 0.28) / 0.52);
        if (hexReveal > 0.0 || awaken > 0.0) {
            int hexAlpha = opacity(hexReveal * (0.45 + 0.35 * beat) + awaken * 0.35);
            if (hexAlpha > 0) {
                canvas.blit(176, 28, 0, 580, 128, 128, hexAlpha);
            }
        }

        int warmRimAlpha = opacity((0.36 + 0.18 * Math.sin(elapsed * 5.2) + 0.12 * Math.sin(elapsed * 11.7))
                * (1.0 - 0.30 * hush));
        if (warmRimAlpha > 0) {
            canvas.blit(168, 40, 132, 580, 144, 104, warmRimAlpha);
        }

        int crimsonRimAlpha = opacity(smoothstep((shown - 0.22) / 0.65) * (0.28 + 0.42 * beat) + awaken * 0.42);
        if (crimsonRimAlpha > 0) {
            canvas.blit(168, 40, 280, 580, 144, 104, crimsonRimAlpha);
        }

        int normalBrandAlpha = opacity((0.20 + 0.45 * shown) * (0.45 + 0.55 * beat) * (1.0 - awaken * 0.60));
        if (normalBrandAlpha > 0) {
            canvas.blit(231, 64, 292, 304, 12, 16, normalBrandAlpha);
        }
        if (awaken > 0.0) {
            int climaxBrandAlpha = opacity(awaken * (0.85 + 0.15 * beat));
            if (climaxBrandAlpha > 0) {
                canvas.blit(231, 64, 308, 304, 12, 16, climaxBrandAlpha);
            }
        }

        int wakeEyeAlpha = opacity(smoothstep((shown - 0.36) / 0.46) * (0.35 + 0.45 * beat) * (1.0 - awaken * 0.50));
        if (wakeEyeAlpha > 0) {
            canvas.blit(210, 79, 324, 304, 60, 14, wakeEyeAlpha);
        }
        if (awaken > 0.0) {
            int climaxEyeAlpha = opacity(awaken * (0.90 + 0.10 * beat));
            if (climaxEyeAlpha > 0) {
                canvas.blit(210, 79, 388, 304, 60, 14, climaxEyeAlpha);
            }
        }

        double sweepCycle = (elapsed * 0.42) % 3.2;
        if (sweepCycle < 1.35) {
            int bandStart = (int) Math.round((sweepCycle / 1.35) * 236.0) - 32;
            for (int strip = 0; strip < 32; strip += 2) {
                int localX = bandStart + strip;
                if (localX < 0 || localX >= 204) continue;
                int stripWidth = Math.min(2, 204 - localX);
                double centerOffset = Math.abs(strip - 15.0) / 16.0;
                int stripAlpha = opacity((1.0 - centerOffset * centerOffset) * (0.55 + 0.25 * shown));
                if (stripAlpha > 0) {
                    canvas.blit(139 + localX, 173, 292 + localX, 324, stripWidth, 26, stripAlpha);
                }
            }
        }
        if (awaken > 0.0) {
            int holdSheenAlpha = opacity(awaken * 0.42);
            if (holdSheenAlpha > 0) {
                canvas.blit(139, 173, 292, 324, 204, 26, holdSheenAlpha);
            }
        }

        int nextStage = stage;
        while (nextStage + 1 < STAGES.length && shown >= STAGES[nextStage + 1]) {
            nextStage++;
        }
        if (inClimax && climaxAge >= 0.16) {
            nextStage = STAGES.length - 1;
        }
        if (nextStage != stage) {
            previousStage = stage;
            stage = nextStage;
            stageChanged = elapsed;
        }
        int captionX = chinese ? 176 : 160;
        int captionU = chinese ? 0 : 128;
        int captionWidth = chinese ? 128 : 160;
        double stageBlend = previousStage < 0 ? 1.0 : smoothstep((elapsed - stageChanged) / 0.35);
        if (previousStage >= 0 && stageBlend < 1.0) {
            int prevAlpha = opacity(1.0 - stageBlend);
            if (prevAlpha > 0) {
                canvas.blit(captionX, 217, captionU, 288 + previousStage * 16, captionWidth, 16, prevAlpha);
            }
        }
        int captionAlpha = opacity(stageBlend);
        if (captionAlpha > 0) {
            canvas.blit(captionX, 217, captionU, 288 + stage * 16, captionWidth, 16, captionAlpha);
        }

        double whisperTime = elapsed - 1.05;
        if (whisperTime >= 0.0) {
            double regularScale = inClimax ? (1.0 - smoothstep(climaxAge / 0.25)) : 1.0;
            if (regularScale > 0.01) {
                double slotDuration = 2.65;
                int turn = (int) Math.floor(whisperTime / slotDuration);
                int available = Math.min(10, 2 + stage * 2);
                int maxBack = stage >= 3 ? 1 : 0;
                double life = 2.15 + stage * 0.12;
                for (int back = 0; back <= maxBack && turn >= back; back++) {
                    int slot = turn - back;
                    double age = whisperTime - slot * slotDuration;
                    if (age < 0.0 || age > life) continue;
                    int voice = slot % available;
                    drawWhisperByChar(canvas, chinese, voice, age, life, false, regularScale);
                }
            }
        }
        if (inClimax && climaxAge >= 0.14) {
            drawWhisperByChar(canvas, chinese, 10, climaxAge - 0.14, 10.0, true, 1.0);
        }

        int grownEnd = Math.round(216.0f * shown);
        int forkWidth = Math.min(17, Math.min((int) (grownEnd * 0.73f), (int) ((216 - grownEnd) * 1.4f)));
        int bodyWidth = forkWidth < 4 ? grownEnd : grownEnd - forkWidth;
        if (bodyWidth > 0) {
            canvas.blit(132, 241, 0, 272, bodyWidth, 11, 255);
            double waveSpan = bodyWidth + 48.0;
            double waveHead = (veinTravel % waveSpan) - 24.0;
            for (int sliceX = 0; sliceX < bodyWidth; sliceX += 2) {
                double dist = Math.abs(sliceX - waveHead);
                double wave = dist < 22.0 ? Math.pow(1.0 - dist / 22.0, 1.7) : 0.0;
                int veinAlpha = opacity(wave * 0.78 + beat * 0.34 + awaken * 0.35);
                if (veinAlpha > 10) {
                    int segWidth = Math.min(2, bodyWidth - sliceX);
                    canvas.blit(132 + sliceX, 241, 292 + sliceX, 288, segWidth, 11, veinAlpha);
                }
            }
        }
        if (forkWidth >= 4) {
            int forkFrame = (tick % 6 == 1 || tick % 6 == 2) ? 1 : 0;
            canvas.blit(132 + bodyWidth, 241, 220 + forkFrame * 20, 272, forkWidth + 1, 11, 255);
        }
        if (awaken > 0.0 || shown > 0.92f) {
            int capAlpha = opacity(awaken * 0.90 + smoothstep((shown - 0.92) / 0.08) * 0.35);
            if (capAlpha > 0) {
                canvas.blit(112, 238, 432, 580, 24, 16, capAlpha);
                canvas.blit(344, 238, 460, 580, 24, 16, capAlpha);
            }
        }

        if (introLift < 0.999) {
            int veilAlpha = opacity((1.0 - introLift) * 0.88);
            if (veilAlpha > 0) {
                canvas.fill(0, 0, 480, 270, 0x000000, veilAlpha);
            }
        }
        if (hush > 0.01) {
            int hushAlpha = opacity(hush * 0.24);
            if (hushAlpha > 0) {
                canvas.fill(0, 0, 480, 270, 0x09050b, hushAlpha);
            }
        }

        int flameAlpha = opacity(flameLift);
        if (flameAlpha > 0) {
            for (int flameIndex = 0; flameIndex < FLAMES.length; flameIndex++) {
                int[] pos = FLAMES[flameIndex];
                canvas.blit(pos[0] - 2, pos[1] - 4, 264 + 5 * ((tick + 2 * flameIndex) % 8), 272, 5, 6, flameAlpha);
            }
        }

        int emberCount = Math.min(EMBERS.length, 2 + (int) (shown * 4.0f));
        for (int emberIndex = 0; emberIndex < emberCount; emberIndex++) {
            double[] ember = EMBERS[emberIndex];
            double cycle = ((elapsed * ember[2] / 34.0 + ember[3]) % 1.0 + 1.0) % 1.0;
            int emberX = (int) Math.round(ember[0] + Math.sin(cycle * TWO_PI + ember[3]) * 2.5);
            int emberY = (int) Math.round(ember[1] - cycle * 34.0);
            int emberAlpha = opacity(Math.min(cycle * 4.0, (1.0 - cycle) * 3.0) * (0.65 + 0.35 * awaken) * introLift);
            if (emberAlpha > 0) {
                int emberColor = cycle < 0.35 ? 0xffe3a3 : 0xe37752;
                canvas.fill(emberX, emberY, 1, 1, emberColor, emberAlpha);
            }
        }
    }

    private static void drawWhisperByChar(Canvas canvas, boolean chinese, int voice, double age,
                                          double life, boolean locked, double scaleAlpha) {
        int tile = chinese ? voice : voice + VOICES.length;
        int tileU = (tile % 4) * 128;
        int tileV = 388 + (tile / 4) * 20;
        int baseX = VOICES[voice][0] - 64;
        int baseY = VOICES[voice][1] - 3;
        int[][] slices = chinese ? ZH_SLICES[voice] : EN_SLICES[voice];
        int charCount = slices.length;
        double stagger = charCount > 1 ? Math.min(0.11, 0.56 / charCount) : 0.0;
        double fadeIn = locked ? 0.20 : 0.24;
        double fadeOut = 0.30;

        for (int charIndex = 0; charIndex < charCount; charIndex++) {
            int sliceOffset = slices[charIndex][0];
            int sliceWidth = slices[charIndex][1];
            double charAlpha;
            if (locked) {
                double lockedStagger = charCount > 1 ? Math.min(0.065, 0.38 / charCount) : 0.0;
                charAlpha = smoothstep((age - charIndex * lockedStagger) / fadeIn);
            } else {
                double inAlpha = smoothstep((age - charIndex * stagger) / fadeIn);
                double outStart = life - fadeOut - (charCount - 1 - charIndex) * stagger * 0.65;
                double outAlpha = 1.0 - smoothstep((age - outStart) / fadeOut);
                charAlpha = Math.min(inAlpha, outAlpha);
            }
            int finalAlpha = opacity(charAlpha * scaleAlpha);
            if (finalAlpha > 0) {
                canvas.blit(baseX + sliceOffset, baseY, tileU + sliceOffset, tileV, sliceWidth, 20, finalAlpha);
            }
        }
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static double smoothstep(double value) {
        double clamped = Math.max(0.0, Math.min(1.0, value));
        return clamped * clamped * (3.0 - 2.0 * clamped);
    }

    private static double heartbeat(double phase) {
        double lubDelta = (phase - 0.12) / 0.045;
        double dubDelta = (phase - 0.27) / 0.055;
        double lub = Math.exp(-(lubDelta * lubDelta));
        double dub = 0.68 * Math.exp(-(dubDelta * dubDelta));
        return Math.min(1.0, lub + dub);
    }

    private static int opacity(double value) {
        return (int) Math.round(255.0 * Math.max(0.0, Math.min(1.0, value)));
    }
}