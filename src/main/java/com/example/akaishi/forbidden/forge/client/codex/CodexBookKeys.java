package com.example.akaishi.forbidden.forge.client.codex;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * 手持翻开秘典时的翻页键（可在按键设置里改）。默认左右方向键：原版未占用，不与移动、快捷栏冲突。
 * 主要翻页方式是滚轮（见 {@link CodexHeldBook}）；这两个键是备用，走同一条翻页缓冲。
 *
 * <p>未翻开时点击照样被消费掉（见 {@link CodexHeldBook}），免得攒下的点击在下次翻开时一口气翻好几页。
 */
public final class CodexBookKeys {

    private static final String CATEGORY = "key.category.forbidden_hex";

    static final KeyMapping NEXT = new KeyMapping("key.forbidden_hex.codex_page_next",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT, CATEGORY);
    static final KeyMapping PREV = new KeyMapping("key.forbidden_hex.codex_page_prev",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT, CATEGORY);
    /** 目录里选框上移 / 下移（正文里等同翻页）；默认上下方向键，原版未占用 */
    static final KeyMapping UP = new KeyMapping("key.forbidden_hex.codex_select_up",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UP, CATEGORY);
    static final KeyMapping DOWN = new KeyMapping("key.forbidden_hex.codex_select_down",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_DOWN, CATEGORY);
    static final KeyMapping CONTENTS = new KeyMapping("key.forbidden_hex.codex_contents",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_HOME, CATEGORY);
    static final KeyMapping PROJECTION = new KeyMapping("key.forbidden_hex.codex_projection",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    static final KeyMapping STUDY = new KeyMapping("key.forbidden_hex.codex_study",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_ENTER, CATEGORY);

    static final KeyMapping RETURN = new KeyMapping("key.forbidden_hex.codex_link_return",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_BACKSPACE, CATEGORY);
    static final KeyMapping PAPER = new KeyMapping("key.forbidden_hex.codex_paper_style",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);
    static final KeyMapping WEAR = new KeyMapping("key.forbidden_hex.codex_paper_wear",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);

    private CodexBookKeys() {
    }

    /** 键位注册（mod 总线 · {@code RegisterKeyMappingsEvent}，须在模组构造阶段挂监听） */
    public static void registerKeyMapping(RegisterKeyMappingsEvent event) {
        event.register(NEXT);
        event.register(PREV);
        event.register(UP);
        event.register(DOWN);
        event.register(CONTENTS);
        event.register(PROJECTION);
        event.register(STUDY);
        event.register(RETURN);
        event.register(PAPER);
        event.register(WEAR);
    }

    /** 取走本 tick 攒下的全部点击，返回次数 */
    static int drain(KeyMapping mapping) {
        int clicks = 0;
        while (mapping.consumeClick()) {
            clicks++;
        }
        return clicks;
    }
}
