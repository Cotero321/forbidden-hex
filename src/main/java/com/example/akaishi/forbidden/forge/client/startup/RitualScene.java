package com.example.akaishi.forbidden.forge.client.startup;

/** Positions are in the approved 480 x 270 pixel composition, UVs in the 512 x 512 atlas. */
public final class RitualScene {
    public interface Canvas {
        void blit(int x, int y, int u, int v, int width, int height, int alpha);
    }

    private static final int[][] FLAMES = {{29,151},{35,155},{39,145},{120,153},{127,150},
            {352,152},{360,155},{433,149},{440,143},{445,154}};
    private static final int[][] SEAL = {{189,43,2,2},{269,28,21,15},{290,121,15,21},{191,142,21,15}};
    private static final int[][] VOICES = {{111,91},{371,119},{114,124},{368,80},{109,91},{377,132},
            {110,128},{370,98},{108,106},{359,125},{365,106}};
    private static final float[] STAGES = {0, .18f, .31f, .48f, .68f, .84f};

    private final long start = System.nanoTime();
    private int stage;
    private double stageChanged;
    private float furthest;

    public void draw(Canvas canvas, float progress, boolean chinese) {
        double time = (System.nanoTime() - start) * 1.0e-9;
        furthest = Math.max(furthest, Math.min(1, progress));
        int tick = (int) (time * 5);
        canvas.blit(0, 0, 0, 0, 480, 270, 255);
        for (int i = 0; i < FLAMES.length; i++) {
            int[] pos = FLAMES[i];
            canvas.blit(pos[0] - 2, pos[1] - 4, 264 + 5 * ((tick + 2 * i) % 8), 272, 5, 6, 255);
        }
        for (int i = 0; i < SEAL.length; i++) {
            int alpha = opacity(4 * furthest - i);
            int[] arc = SEAL[i];
            if (alpha > 0) canvas.blit(arc[0], arc[1], 300 + 32 * i, 288, arc[2], arc[3], alpha);
        }
        int next = stage;
        while (next + 1 < STAGES.length && furthest >= STAGES[next + 1]) next++;
        if (stage != next) {
            stage = next;
            stageChanged = time;
        }
        canvas.blit(chinese ? 176 : 160, 217, chinese ? 0 : 128, 288 + stage * 16,
                chinese ? 128 : 160, 16, stage == 0 ? 255 : opacity(.25 + (time - stageChanged) * 3));
        // Overlapping phrases keep breathing when the loader stalls. More voices join at later stages.
        double beat = time / 2.8;
        int turn = (int) beat;
        int available = Math.min(10, 2 + stage * 2);
        for (int back = 0; back <= 1 + stage / 3 && turn >= back; back++) {
            double age = beat - turn + back;
            double life = 1.5 + stage * .16;
            int voice = (turn - back) % available;
            int alpha = opacity(Math.min(age * 3, (life - age) * 2.3));
            if (alpha > 0 && (furthest < .97f || voice % 2 == 0)) {
                whisper(canvas, chinese, voice, alpha, Math.min(128, (int) (age * 215) + 24));
            }
        }
        if (furthest >= .97f) whisper(canvas, chinese, 10, 255, 128);

        int end = Math.round(216 * furthest);
        int fork = Math.min(17, Math.min((int) (end * .73), (int) ((216 - end) * 1.4)));
        int body = fork < 4 ? end : end - fork;
        if (body > 0) canvas.blit(132, 241, 0, 272, body, 11, 255);
        if (fork >= 4) {
            int frame = tick % 6 == 1 || tick % 6 == 2 ? 1 : 0;
            canvas.blit(132 + body, 241, 220 + frame * 20, 272, fork + 1, 11, 255);
        }
    }

    private static int opacity(double value) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, value)));
    }

    private static void whisper(Canvas canvas, boolean chinese, int voice, int alpha, int width) {
        int tile = chinese ? voice : voice + VOICES.length;
        canvas.blit(VOICES[voice][0] - 64, VOICES[voice][1] - 3,
                tile % 4 * 128, 388 + tile / 4 * 20, width, 20, alpha);
    }
}
