package com.example.akaishi.forbidden.action.client.render;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 动作框架接入本体 {@link VisualPipeline} 的唯一世界空间渲染宿主。
 *
 * <p>彻底取代旧 Ulib {@code WeaponSwingAnimation#renderWorld} 的独立 {@code AFTER_PARTICLES} 事件监听，
 * 自动获得光影后加载（{@code AFTER_LEVEL}）、LEQUAL 深度测试、状态恢复与 {@code RenderTrace} 诊断。
 */
public final class ActionWorldPass {
    public static final ResourceLocation PASS_ID = new ResourceLocation(AkaishiMod.MOD_ID, "action_world_fx");

    public interface Drawer {
        boolean ready();

        void draw(VisualPipelineFrame frame, VisualRenderGraph.PassContext<VisualPipelineFrame> pass);
    }

    private static final List<Drawer> DRAWERS = new CopyOnWriteArrayList<>();
    private static boolean registered;

    private ActionWorldPass() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        VisualPipeline.registerWorldGraphPass(PASS_ID, ActionWorldPass::anyReady, ActionWorldPass::drawAll);
    }

    public static void addDrawer(Drawer drawer) {
        Objects.requireNonNull(drawer, "drawer");
        if (!DRAWERS.contains(drawer)) {
            DRAWERS.add(drawer);
        }
    }

    private static boolean anyReady() {
        for (Drawer drawer : DRAWERS) {
            if (drawer.ready()) {
                return true;
            }
        }
        return false;
    }

    private static void drawAll(VisualPipelineFrame frame, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        for (Drawer drawer : DRAWERS) {
            if (drawer.ready()) {
                drawer.draw(frame, pass);
            }
        }
    }
}
