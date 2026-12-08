package com.example.akaishi.forbidden.forge.client.codex;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A resource-pack page in paper coordinates. Each element draws into the existing folded vector page. */
final class CodexComposedPage {
    @FunctionalInterface
    interface ImageResolver {
        CodexPageImage load(ResourceLocation texture) throws IOException;
    }

    private interface Element {
        void draw(CodexHeldPages.Page page);
    }

    private final ResourceLocation chapter;
    private final int stage;
    private final int order;
    private final List<Element> elements;

    private CodexComposedPage(ResourceLocation chapter, int stage, int order, List<Element> elements) {
        this.chapter = chapter;
        this.stage = stage;
        this.order = order;
        this.elements = List.copyOf(elements);
    }

    ResourceLocation chapter() { return chapter; }
    int stage() { return stage; }
    int order() { return order; }

    void draw(CodexHeldPages.Page page) {
        for (var element : elements) element.draw(page);
    }

    static CodexComposedPage parse(JsonObject json, ImageResolver images) throws IOException {
        var chapter = id(json, "chapter");
        int stage = integer(json, "stage");
        if (stage < 1) throw new JsonParseException("stage must be at least 1");
        int order = json.has("order") ? integer(json, "order") : 0;
        var array = GsonHelper.getAsJsonArray(json, "elements");
        if (array.isEmpty() || array.size() > 64) throw new JsonParseException("expected 1 to 64 elements");
        var elements = new ArrayList<Element>(array.size());
        for (int i = 0; i < array.size(); i++) {
            try {
                elements.add(element(GsonHelper.convertToJsonObject(array.get(i), "element"), images));
            } catch (JsonParseException | IOException e) {
                throw new JsonParseException("elements[" + i + "]: " + e.getMessage(), e);
            }
        }
        return new CodexComposedPage(chapter, stage, order, elements);
    }

    private static Element element(JsonObject json, ImageResolver images) throws IOException {
        var box = new Box(number(json, "x"), number(json, "y"), number(json, "width"), number(json, "height"));
        var gate = json.has("requires_item") ? stack(json, "requires_item") : ItemStack.EMPTY;
        Element body = switch (string(json, "type")) {
            case "text" -> {
                if (json.has("text") == json.has("translate")) {
                    throw new JsonParseException("text elements require exactly one of text or translate");
                }
                Component value = json.has("text") ? Component.literal(string(json, "text"))
                        : Component.translatable(string(json, "translate"));
                float scale = json.has("scale") ? number(json, "scale") : 0.7f;
                if (scale <= 0) throw new JsonParseException("scale must be positive");
                String align = json.has("align") ? string(json, "align") : "left";
                float alignment = switch (align) {
                    case "left" -> 0;
                    case "center" -> 0.5f;
                    case "right" -> 1;
                    default -> throw new JsonParseException("unknown text alignment " + align);
                };
                yield new Text(box, value.copy().withStyle(ChatFormatting.BOLD), scale, alignment);
            }
            case "item" -> {
                var item = stack(json, "item");
                int count = json.has("count") ? integer(json, "count") : 1;
                if (count < 1 || count > item.getMaxStackSize()) {
                    throw new JsonParseException("count must be in 1.." + item.getMaxStackSize() + " for " + item);
                }
                item.setCount(count);
                Component caption = count == 1 ? null : Component.literal(Integer.toString(count)).withStyle(ChatFormatting.BOLD);
                yield page -> drawItem(page, box, item, caption);
            }
            case "image" -> {
                var texture = id(json, "texture");
                if (!texture.getPath().endsWith(".png")) throw new JsonParseException("texture must name a PNG file");
                var image = images.load(texture);
                yield page -> image.draw(page, box.x, box.y, box.width, box.height);
            }
            default -> throw new JsonParseException("unknown element type " + json.get("type"));
        };
        if (gate.isEmpty()) return body;
        return page -> {
            if (readable(gate)) body.draw(page);
        };
    }

    private static String string(JsonObject json, String key) {
        var value = json.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) {
            throw new JsonParseException("expected a nonempty string for " + key);
        }
        return value.getAsString();
    }

    private static ResourceLocation id(JsonObject json, String key) {
        String name = string(json, key);
        var id = ResourceLocation.tryParse(name);
        if (id == null || name.indexOf(':') <= 0 || id.getPath().isEmpty()) {
            throw new JsonParseException("expected a namespaced resource id for " + key + ": " + name);
        }
        return id;
    }

    private static ItemStack stack(JsonObject json, String key) {
        var id = id(json, key);
        var item = BuiltInRegistries.ITEM.getOptional(id).filter(value -> value != Items.AIR)
                .orElseThrow(() -> new JsonParseException("invalid item for " + key + ": " + id));
        return new ItemStack(item);
    }

    private static float number(JsonObject json, String key) {
        float value = GsonHelper.getAsFloat(json, key);
        if (!Float.isFinite(value)) throw new JsonParseException("expected a finite number for " + key);
        return value;
    }

    private static int integer(JsonObject json, String key) {
        JsonElement value = json.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                return value.getAsBigDecimal().intValueExact();
            } catch (ArithmeticException | NumberFormatException ignored) {
                // Fractional values and numbers outside the signed 32-bit range cannot be indices.
            }
        }
        throw new JsonParseException("expected an integer for " + key);
    }

    private record Box(float x, float y, float width, float height) {
        Box {
            if (x < 0 || y < 0 || width <= 0 || height <= 0
                    || x + width > CodexHeldPages.W || y + height > CodexHeldPages.FOOT - 2) {
                throw new JsonParseException("element must fit the 80 by 126 content area");
            }
        }
    }

    private static boolean readable(ItemStack stack) {
        return CodexIdentification.identified(stack) && CodexGuideReferences.visible(stack)
                && !CodexGuideReferences.masked(stack);
    }

    private static void drawItem(CodexHeldPages.Page page, Box box, ItemStack stack, Component caption) {
        float size = Math.min(box.width, box.height);
        float cx = box.x + box.width / 2, cy = box.y + box.height / 2;
        if (!readable(stack)) {
            var unknown = Component.literal("?").withStyle(ChatFormatting.BOLD);
            float scale = Math.min(size / 9, 0.7f);
            page.line(unknown.getVisualOrderText(), cx - page.width(unknown, scale) / 2, cy - 4 * scale,
                    scale, CodexHeldPages.INK);
            return;
        }
        page.recipeSlot(stack, cx, cy, size, size);
        if (caption != null) {
            float scale = Math.min(0.65f, Math.min(size / 16, size / Math.max(1, page.font().width(caption))));
            page.line(caption.getVisualOrderText(), cx + size / 2 - page.width(caption, scale),
                    cy + size / 2 - 8 * scale, scale, CodexHeldPages.INK);
        }
    }

    private static final class Text implements Element {
        private record Line(FormattedCharSequence text, float width) {}

        private final Box box;
        private final Component value;
        private final float requestedScale;
        private final float alignment;
        private Language language;
        private Font font;
        private List<Line> lines;
        private float scale;

        Text(Box box, Component value, float requestedScale, float alignment) {
            this.box = box;
            this.value = value;
            this.requestedScale = requestedScale;
            this.alignment = alignment;
        }

        @Override
        public void draw(CodexHeldPages.Page page) {
            if (font != page.font() || language != Language.getInstance()) {
                font = page.font();
                language = Language.getInstance();
                layout();
            }
            float y = box.y;
            for (var line : lines) {
                float x = box.x + (box.width - line.width * scale) * alignment;
                page.line(line.text, x, y, scale, CodexHeldPages.INK);
                y += font.lineHeight * scale;
            }
        }

        private void layout() {
            scale = Math.min(requestedScale, box.height / font.lineHeight);
            var wrapped = split(scale);
            if (wrapped.size() * font.lineHeight * scale > box.height) {
                float lower = box.height / (wrapped.size() * font.lineHeight);
                float upper = scale;
                // Smaller type can fit more words per line. Reflow to find the largest legible size.
                for (int i = 0; i < 8; i++) {
                    float trial = (lower + upper) / 2;
                    if (split(trial).size() * font.lineHeight * trial <= box.height) lower = trial;
                    else upper = trial;
                }
                scale = lower;
                wrapped = split(scale);
            }
            lines = new ArrayList<>(wrapped.size());
            for (var seq : wrapped) {
                // Page.line advances one rounded cell per glyph, including when a pack has fractional advances.
                float[] width = {0};
                seq.accept((index, style, cp) -> {
                    width[0] += font.width(FormattedCharSequence.codepoint(cp, style));
                    return true;
                });
                lines.add(new Line(seq, width[0]));
                scale = Math.min(scale, box.width / Math.max(1, width[0]));
            }
        }

        private List<FormattedCharSequence> split(float scale) {
            return font.split(value, Math.max(1, (int) (box.width / scale)));
        }
    }
}
