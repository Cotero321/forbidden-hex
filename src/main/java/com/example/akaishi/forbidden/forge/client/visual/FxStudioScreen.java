package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.function.Supplier;

/** Native, transparent timeline. No extra world render and no custom input capture outside this screen. */
final class FxStudioScreen extends Screen {
    private static final String[] LAYERS = {"iris", "heart", "wake", "impact", "shards", "veil", "lights"};
    private static final String[] ROWS = {"tint", "size", "lift", "gain", "crest", "fall", "seed"};
    private static final int CYAN = 0xff86ecea, GOLD = 0xffffd88a, PANEL = 0xd9121929;
    private int side, row, trackY, controls;
    private boolean dragging, detached;
    private int draggingKey = -1;
    private double curveDragY;
    private float curveDragValue;
    private String message = "";

    FxStudioScreen() { super(label("title")); }
    private static Component label(String id) { return Component.translatable("gui.forbidden_hex.studio." + id); }
    @Override public boolean isPauseScreen() { return false; }

    private void control(int x, int y, int w, int h, Supplier<Component> title, Runnable action) {
        Button button = Button.builder(title.get(), b -> {
            action.run();
            refresh();
        }).bounds(x, y, w, h).build();
        addRenderableWidget(button);
        labels.put(button, title);
    }

    private final java.util.Map<Button, Supplier<Component>> labels = new java.util.LinkedHashMap<>();

    private void refresh() {
        labels.forEach((b, value) -> b.setMessage(Component.literal(
                GuiPrimitives.clip(font, value.get().getString(), b.getWidth() - 4))));
    }

    @Override protected void init() {
        labels.clear();
        side = Math.min(108, Math.max(76, width / 5));
        controls = height - 22;
        trackY = controls - 24;
        row = Math.min(20, (trackY - 41) / 8);
        if (FxStudio.tideEditable()) {
            for (int i = 0; i < LAYERS.length; i++) {
                int id = i;
                int top = 34 + i * row;
                control(7, top, side - 8, row - 1,
                        () -> Component.literal(FxStudio.preset.visible(id) ? "+ " : "- ").append(label(LAYERS[id])),
                        () -> FxStudio.replace(FxStudio.preset.mask(hasShiftDown() ? 1 << id :
                                FxStudio.preset.layers() ^ (1 << id))));
            }
            int y = 34 + 7 * row, half = (side - 10) / 2;
            control(7, y, half, row, () -> label("undo"), FxStudio::undo);
            control(9 + half, y, half, row, () -> label("reset"), FxStudio::resetEditor);
            control(width - side - 1, y, half, row, () -> label("load"), () -> file(false));
            control(width - side + 1 + half, y, half, row, () -> label("save"), () -> file(true));
        }
        if (FxStudio.editable()) {
            var parameters = FxStudio.parameters();
            int y = 34;
            for (var parameter : parameters) {
                String id = parameter.id();
                control(width - side - 1, y, 14, row - 1, () -> Component.literal("-"),
                        () -> FxStudio.adjust(id, -1));
                control(width - 21, y, 14, row - 1, () -> Component.literal("+"),
                        () -> FxStudio.adjust(id, 1));
                y += row;
            }
            if (!FxStudio.tideEditable()) {
                int half = (side - 10) / 2;
                control(7, y, half, row, () -> label("undo"), FxStudio::undo);
                control(9 + half, y, half, row, () -> label("reset"), FxStudio::resetEditor);
            }
        }
        int bw = (width - 12) / 8;
        control(6, controls, bw - 1, 18, () -> label(FxStudio.playing ? "pause" : "play"),
                () -> FxStudio.play(!FxStudio.playing));
        control(6 + bw, controls, bw - 1, 18, () -> Component.literal("-1"), () -> FxStudio.seek(FxStudio.time() - 1));
        control(6 + 2 * bw, controls, bw - 1, 18, () -> Component.literal("+1"), () -> FxStudio.seek(FxStudio.time() + 1));
        control(6 + 3 * bw, controls, bw - 1, 18, () -> Component.literal(FxStudio.speed + "x"),
                FxStudio::nextSpeed);
        control(6 + 4 * bw, controls, bw - 1, 18, () -> label(FxStudio.loop ? "loop" : "once"),
                () -> FxStudio.loop = !FxStudio.loop);
        control(6 + 5 * bw, controls, bw - 1, 18, () -> label("trace"), () -> PostComposite.diagnostics(true));
        control(6 + 6 * bw, controls, bw - 1, 18, () -> label("view"), () -> {
            detached = true;
            minecraft.setScreen(null);
        });
        control(6 + 7 * bw, controls, bw - 1, 18, () -> label("stop"), this::onClose);
        refresh();
    }

    private void file(boolean save) {
        try {
            if (save) FxStudio.preset.save();
            else FxStudio.replace(TidePreset.load());
            message = label(save ? "saved" : "loaded").getString();
        } catch (IOException | RuntimeException failure) {
            message = label("error").getString();
        }
    }

    @Override public void removed() {
        if (!detached) FxStudio.stop();
    }

    @Override public void tick() {
        if (!FxStudio.active()) onClose();
        else refresh();
    }

    private void text(GuiGraphics g, String value, int x, int y, int w, int color) {
        g.drawString(font, GuiPrimitives.clip(font, value, w), x, y, color);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partialTick) {
        boolean replay = FxStudio.recordingReplay();
        boolean tide = FxStudio.tideEditable();
        g.fill(3, 3, width - 3, 18, PANEL);
        g.fill(3, 3, 5, 18, GOLD);
        String header = replay ? label("replay").getString()
                : tide ? title.getString() : FxStudio.sceneId();
        text(g, header, 9, 6, width / 3, GOLD);
        text(g, ClientVisualBudget.worldCost(), width / 3 + 9, 6, width * 2 / 3 - 15, CYAN);
        TidePreset opts = FxStudio.preset;
        if (FxStudio.editable()) {
            int bottom = 37 + row * Math.max(1, FxStudio.parameters().size());
            if (FxStudio.tideEditable()) {
                g.fill(3, 20, side + 3, bottom, PANEL);
                text(g, label("layers").getString(), 8, 23, side - 6, CYAN);
            }
            g.fill(width - side - 4, 20, width - 3, bottom, PANEL);
            text(g, label("controls").getString(), width - side, 23, side - 5, GOLD);
            var parameters = FxStudio.parameters();
            for (int i = 0; i < parameters.size(); i++) {
                var parameter = parameters.get(i);
                String value = Integer.toString(parameter.value());
                int y = 34 + row * i + (row - 9) / 2;
                text(g, label(parameter.id()).getString(), width - side + 14, y,
                        side - 37 - font.width(value), FxStudio.tideEditable() && i == 0
                                ? 0xff000000 | opts.color() : 0xffdedce7);
                g.drawString(font, value, width - 23 - font.width(value), y, GOLD);
            }
        }
        g.fill(3, trackY - 4, width - 3, height - 2, PANEL);
        int x0 = 8, span = width - 17;
        int timeX = x0 + Math.round(span * FxStudio.time() / FxStudio.duration());
        g.fill(x0, trackY + 16, x0 + span + 1, trackY + 18, 0xff3b5368);
        g.fill(x0, trackY + 16, timeX, trackY + 18, CYAN);
        if (FxStudio.tideEditable()) {
            var curve = opts.energy();
            for (int i = 0; i <= span; i++) {
                float t = i * (float) FxStudio.duration() / span;
                int y = trackY + 14 - Math.round(9 * curve.value(t));
                g.fill(x0 + i, y, x0 + i + 1, y + 1, 0xff90bffc);
            }
            for (var key : curve.keys()) {
                int x = x0 + Math.round(span * key.time() / FxStudio.duration());
                int y = trackY + 14 - Math.round(9 * key.value());
                g.fill(x - 1, y - 1, x + 2, y + 2, GOLD);
            }
        }
        g.fill(timeX - 1, trackY - 1, timeX + 1, trackY + 20, 0xfffff3d1);
        int hoveredKey = FxStudio.tideEditable() ? curveKeyAt(mx, my) : -1;
        String customDiag = !tide && !replay ? FxStudio.sceneDiagnostics() : "";
        String notice = !message.isEmpty() ? message : hoveredKey >= 0
                ? label(hoveredKey == 0 ? "edit_crest" : "edit_fall").getString()
                : !customDiag.isEmpty() ? customDiag
                : label(replay ? "replay" : tide ? "hint" : "action_hint").getString();
        String time = (int) FxStudio.time() + " / " + FxStudio.duration() + " t";
        int w = width - side * 2 - 12;
        String status = GuiPrimitives.clip(font, time + "  " + notice, w);
        g.fill(side + 5, trackY - 18, side + 9 + font.width(status), trackY - 5, 0xfa121929);
        g.drawString(font, status, side + 7, trackY - 16, 0xfff9f5df);
        super.render(g, mx, my, partialTick);
    }

    private void scrub(double x) { FxStudio.seek(Math.round((float) (x - 8) * FxStudio.duration() / (width - 17))); }

    private int curveKeyAt(double x, double y) {
        var keys = FxStudio.preset.energy().keys();
        int best = -1;
        double distance = 100;
        for (int i : new int[]{5, 6}) {
            var key = keys.get(i);
            double keyX = 8 + (width - 17) * key.time() / FxStudio.duration();
            double keyY = trackY + 14 - Math.round(9 * key.value());
            double dx = x - keyX, dy = y - keyY;
            double d = dx * dx + dy * dy;
            if (d < distance) { best = i - 5; distance = d; }
        }
        return best;
    }

    private void dragCurveKey(double y) {
        String id = draggingKey == 0 ? "crest" : "fall";
        FxStudio.set(id, Math.round((curveDragValue - (float) (y - curveDragY) * .01f) * 100));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && y >= trackY - 3 && y < controls && x >= 4 && x < width - 4) {
            if (FxStudio.tideEditable()) {
                int key = curveKeyAt(x, y);
                if (key >= 0) {
                    draggingKey = key;
                    curveDragY = y;
                    curveDragValue = (key == 0 ? FxStudio.preset.crest() : FxStudio.preset.fall()) * .01f;
                    dragCurveKey(y);
                    return true;
                }
            }
            dragging = true;
            scrub(x);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingKey >= 0 && button == 0) { dragCurveKey(y); return true; }
        if (dragging && button == 0) { scrub(x); return true; }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) { dragging = false; draggingKey = -1; }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scancode, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> FxStudio.play(!FxStudio.playing);
            case GLFW.GLFW_KEY_LEFT -> FxStudio.seek(FxStudio.time() - 1);
            case GLFW.GLFW_KEY_RIGHT -> FxStudio.seek(FxStudio.time() + 1);
            case GLFW.GLFW_KEY_HOME -> FxStudio.seek(0);
            default -> { return super.keyPressed(key, scancode, mods); }
        }
        refresh();
        return true;
    }
}
