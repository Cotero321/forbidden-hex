package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.ssakuracotero.umbralib.api.client.swing.WeaponSwingAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtils;

import java.util.Arrays;

/**
 * 手持秘典第一人称：左手托住书脊，右手辅助翻页，书画成 GeckoLib 立体模型（不弹 GUI）。
 *
 * <p>书沿用原版地图的抬起与挥手位移。左手跟随书脊骨骼，右手跟随翻页纸的外侧下角，
 * 两只手都使用原版玩家渲染器的皮肤与袖套。
 *
 * <p><b>书页正文</b>：GeckoLib 画书时在 {@code pages_left} / {@code pages_right} 两根骨骼处记下矩阵（不在模型的
 * 绘制缓冲里插画文字，免得打断批次），书画完后再按 {@link CodexHeldPages} 的排版把文字贴到页堆最高一层的顶面上。
 * 画布只由骨骼局部坐标定出（+x = 书的右方，+z = 页面下方），不参考相机，文字钉在纸面上随骨骼一起动；
 * {@code pages_left} 固定画左页内容、{@code pages_right} 固定画右页内容。
 *
 * <p>资源缺失（geo 未放入资源目录）时返回 {@code false}，原版照常绘制，不会因缺模型崩溃。
 */
final class CodexHeldBookRenderer {

    static final ResourceLocation GEO = new ResourceLocation(AkaishiMod.MOD_ID, "geo/item/forbidden_codex_book.geo.json");
    static final ResourceLocation ANIMATION =
            new ResourceLocation(AkaishiMod.MOD_ID, "animations/item/forbidden_codex_book.animation.json");
    static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/item/forbidden_codex_book.png");

    // ===== 书在"地图平面"上的摆位（待调手感值，须进游戏看） =====
    /** 原版地图在这一层宽 0.76 格；书模型宽约 16.2 像素 ≈ 1.01 格。0.72 → 0.95：放大到能读字 */
    private static final float BOOK_SCALE = 0.88f;
    /** 让书页正面朝向镜头：模型 +Y（书页朝上）转到 +Z（朝镜头），书头（书签垂下的一侧）朝下 */
    private static final float BOOK_PITCH = 90f;
    /** 沿地图平面上下微调（正值往上） */
    private static final float BOOK_LIFT = 0.02f;
    /**
     * 视角曲线：俯仰角（度，正值 = 低头）→ 托书高度（格，叠在原版 0.04 之上）、后仰角（度）、向镜头靠近量（格），
     * 关键帧之间线性插值，两端外取端点值。抬头超过 5° 书与双手沉出视野、整只手不画；平视只在快捷栏上方露出书顶；
     * 低头 10°–30° 书抬起并转向镜头；30° 以下为阅读位，书最高、最正、略近。数值为待调手感值，须进游戏看
     */
    private static final float[] CURVE_PITCH = {-5f, 0f, 10f, 30f, 50f};
    /** 2026-11-27 实机：低头 40° 时书顶出屏、标题贴上沿，阅读位两帧各压低 0.06（待复核） */
    private static final float[] CURVE_LIFT = {-1.10f, -0.50f, -0.40f, 0.00f, 0.01f};
    private static final float[] CURVE_TILT = {-65f, -53f, -40f, -6f, 0f};
    private static final float[] CURVE_NEAR = {0f, 0f, 0f, 0.05f, 0.07f};
    /** 抬书进度：低头 {@link #RISE_FROM}° → {@link #RISE_TO}° 记 0 → 1（smoothstep） */
    private static final float RISE_FROM = 10f;
    private static final float RISE_TO = 30f;
    /** 鼠标拖页只在书抬起时接管。 */
    static final float SWIPE_RISE = 0.8f;
    /** 最近一帧的抬书进度与是否画了字，只供开发期实机复核读取 */
    private static float lastRise;
    private static boolean lastText;
    /** 沿视线微调（正值靠近镜头）：书有厚度，略往后放免得封面压到手 */
    private static final float BOOK_DEPTH = -0.04f;

    // ===== 书页正文 =====
    /** 文字浮在页堆最高处上方的距离（格），压住纸面又看不出悬空 */
    private static final float TEXT_LIFT = 0.02f / 16f;
    /** 画布在页面里留的边：横向（含书沟）/ 纵向，按页面尺寸的比例 */
    private static final float MARGIN_U = 0.09f;
    private static final float MARGIN_V = 0.05f;
    private static final float MIN_FACING = 0.001f;

    private static GeoObjectRenderer<CodexHeldBook> renderer;
    /** Blend in the viewport fit as the player raises the book into reading position. */
    private static float readingFit;
    private static Matrix4f paperCorrection;
    private static Matrix4f inversePaperCorrection;
    /** 本帧书脊的姿势与法线，已去掉合书时书脊自身的横向缩放。 */
    private static PoseStack.Pose spinePose;
    /** 本帧两页画布矩阵（相机空间）：0 = pages_left 骨骼，1 = pages_right 骨骼；null = 本帧没捕到 */
    private static final Matrix4f[] PAGE = new Matrix4f[2];
    private static final Matrix4f[] LOCAL = new Matrix4f[2];
    private static final Matrix4f[] PAGE_POSE = new Matrix4f[2];
    /** 几何来自烘焙模型，仅在换模型或资源重载时重算。 */
    private static final GeoBone[] GEOMETRY_BONES = new GeoBone[4];
    private static final PaperBounds[] GEOMETRY = new PaperBounds[4];
    private static final Matrix4f[] CANVAS = new Matrix4f[2];
    /** 本帧翻页纸两段的骨骼矩阵：0 = flip_page（靠书沟），1 = flip_page_tip（页角）；null = 本帧未画 */
    private static final Matrix4f[] SHEET = new Matrix4f[2];
    private static final float SHEET_GAP = 0.035f / 16f;
    private static final float TURN_LIFT = 0.26f / 16f;

    private record PaperBounds(float minX, float maxX, float bottomY, float topY, float minZ, float maxZ) {
        float innerX() {
            return Math.abs(minX) < Math.abs(maxX) ? minX : maxX;
        }

        float outerX() {
            return Math.abs(minX) < Math.abs(maxX) ? maxX : minX;
        }

        float halfThickness() {
            return (topY - bottomY) / 2;
        }
    }

    private CodexHeldBookRenderer() {
    }

    /** UmbralLib 第一人称阶段：{@code true} = 这只手已由本类处理（或刻意隐藏），跳过原版 */
    static boolean firstPerson(WeaponSwingAnimation.FirstPerson view) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null || view.player() != player) {
            return false;
        }
        if (!CodexHeldBook.shown()) {
            return view.hand() == CodexHeldBook.bookHand(player) && CodexHeldAfterWorld.capture(view, false);
        }
        if (!modelReady()) {
            return false;
        }
        InteractionHand bookHand = CodexHeldBook.bookHand(player);
        if (bookHand == null) {
            return false;
        }
        // 两只手都用于阅读，阅读期间隐藏另一只手的物品
        if (view.hand() != bookHand) {
            return true;
        }
        if (CodexHeldAfterWorld.capture(view, true)) {
            return true;
        }
        drawFirstPerson(view);
        return true;
    }

    static void drawFirstPerson(WeaponSwingAnimation.FirstPerson view) {
        PoseStack pose = view.pose();
        pose.pushPose();
        try {
            draw(Minecraft.getInstance(), (LocalPlayer) view.player(), view, pose);
        } finally {
            pose.popPose();
        }
    }

    private static void draw(Minecraft client, LocalPlayer player, WeaponSwingAnimation.FirstPerson view, PoseStack pose) {
        CodexHeldBook book = CodexHeldBook.INSTANCE;
        MultiBufferSource buffers = view.buffers();
        int light = view.packedLight();
        float swing = view.swingProgress();
        float root = Mth.sqrt(swing);
        float pitch = player.getViewXRot(view.partialTick());
        lastRise = rise(pitch);
        lastText = false;
        // 抬头越过曲线起点：书与双手已沉到视野下方，整只手都不画（仍返回已处理，原版也不画）
        if (pitch <= CURVE_PITCH[0]) {
            if (CodexHeldBook.isReading(player)) {
                CodexHeldMiniature.render(client, view, CURVE_PITCH[0] - pitch);
            }
            return;
        }
        // —— 与原版 renderTwoHandedMap 相同的挥手推移 ——
        pose.translate(0.0F, 0.2F * Mth.sin(swing * Mth.PI) / 2.0F, -0.4F * Mth.sin(root * Mth.PI));
        // 原版随俯仰的压低 / 后仰换成本类的视角曲线（不再调 calculateMapTilt）
        pose.translate(0.0F, 0.04F + curve(CURVE_LIFT, pitch) + view.equipProgress() * -1.2F,
                -0.72F + curve(CURVE_NEAR, pitch));
        pose.mulPose(Axis.XP.rotationDegrees(curve(CURVE_TILT, pitch)));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(root * Mth.PI) * 20.0F));
        // —— 原版此处画地图平面；改画书模型 ——
        // 拒绝进入时书沿纸面横向一抖（不抖时为 0）
        pose.translate(CodexHeldBook.shake(view.partialTick()), BOOK_LIFT, BOOK_DEPTH);
        pose.mulPose(Axis.XP.rotationDegrees(BOOK_PITCH));
        // Keep the material grid and black ink readable when this instruction spread is open in low light.
        boolean instructionSpread = CodexSourceAltarPage.isOpen(CodexHeldBook.view());
        int pageLight = instructionSpread ? LightTexture.FULL_BRIGHT : light;
        // Retain the lowering at the horizon, but clear the HUD as soon as the book is raised to read.
        float reading = Mth.clamp(pitch / 6f, 0, 1);
        readingFit = reading * reading * (3 - 2 * reading);
        try {
            drawModel(book, pose, buffers, pageLight, BOOK_SCALE);
        } finally {
            readingFit = 0;
        }
        boolean canHover = CodexHeldBook.isReading(player) && book.openness(view.partialTick()) >= 0.99f
                && !book.turning(view.partialTick());
        CodexHeldVectorText.Frame vector = CodexHeldVectorText.begin(client, canHover);
        if (spinePose != null && !player.isInvisible()
                && client.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer playerRenderer) {
            drawSupportingHand(pose, buffers, light, player, playerRenderer, spinePose);
            drawTurningHand(pose, buffers, light, player, playerRenderer, book, view.partialTick(), vector);
        }
        lastText = facing(PAGE[0]) != null || facing(PAGE[1]) != null;
        drawText(client, buffers, pageLight, view.partialTick(), player.getName().getString(), vector);
    }

    static boolean modelReady() {
        return GeckoLibCache.getBakedModels().containsKey(GEO);
    }

    static void drawModel(CodexHeldBook book, PoseStack pose, MultiBufferSource buffers, int light, float scale) {
        pose.pushPose();
        try {
            pose.scale(scale, scale, scale);
            renderModel(book, pose, buffers, light);
        } finally {
            pose.popPose();
        }
    }

    private static void renderModel(CodexHeldBook book, PoseStack pose, MultiBufferSource buffers, int light) {
        // GeoObjectRenderer#preRender 会先平移 (0.5, 0.51, 0.5)（按方块中心摆放），这里抵消，让书脊落在原点
        pose.translate(-0.5F, -0.51F, -0.5F);
        Arrays.fill(PAGE, null);
        Arrays.fill(LOCAL, null);
        Arrays.fill(PAGE_POSE, null);
        Arrays.fill(SHEET, null);
        spinePose = null;
        paperCorrection = null;
        inversePaperCorrection = null;
        GeoObjectRenderer<CodexHeldBook> bookRenderer = renderer();
        RenderType bookType = bookRenderer.getGeoModel().getRenderType(book, EnergyGeometry.WHITE);
        // GeckoLib 4.4.9 switches to the level buffer when no vertex consumer is supplied.
        // Keep the book and its support hand in the same first-person depth pass.
        bookRenderer.render(pose, book, buffers, bookType, buffers.getBuffer(bookType), light);
    }

    static void drawText(Minecraft client, MultiBufferSource buffers, int light, float partialTick, String owner,
            CodexHeldVectorText.Frame vector) {
        if (vector != null) {
            for (int i = 0; i < SHEET.length; i++) {
                if (SHEET[i] != null) {
                    PaperBounds paper = GEOMETRY[i + 2];
                    if (paper == null) {
                        continue;
                    }
                    vector.occludeWithPaper(SHEET[i], paper.minX(), paper.maxX(), paper.topY(),
                            paper.minZ(), paper.maxZ());
                    vector.occludeWithPaper(SHEET[i], paper.minX(), paper.maxX(), paper.bottomY(),
                            paper.minZ(), paper.maxZ());
                }
            }
        }
        drawPages(client, buffers, light, partialTick, owner, vector);
        if (vector != null) {
            vector.endPaperMask();
        }
        drawSheet(client, buffers, light, owner, vector);
    }

    private static void drawSupportingHand(PoseStack pose, MultiBufferSource buffers, int light,
            LocalPlayer player, PlayerRenderer playerRenderer, PoseStack.Pose spine) {
        pose.pushPose();
        try {
            pose.last().pose().set(spine.pose());
            pose.last().normal().set(spine.normal());
            // 书脊下表面约 -0.25 像素，长到书脚 5.9 像素。掌心压在书脚内侧，前臂从左下方伸入。
            pose.translate(-0.6f / 16, -2.15f / 16, 5f / 16);
            pose.mulPose(Axis.YP.rotationDegrees(-27));
            pose.mulPose(Axis.XP.rotationDegrees(-78));
            boolean slim = "slim".equals(player.getModelName());
            // 把原版手臂末端（含肩部偏移）对准上述掌心位置。
            pose.translate(-(slim ? 5.5f : 6f) / 16, -(slim ? 12.5f : 12f) / 16, 0);
            playerRenderer.renderLeftHand(pose, buffers, light, player);
        } finally {
            pose.popPose();
        }
    }

    private static void drawTurningHand(PoseStack pose, MultiBufferSource buffers, int light, LocalPlayer player,
            PlayerRenderer renderer, CodexHeldBook book, float partialTick, CodexHeldVectorText.Frame vector) {
        Matrix4f restPage = PAGE_POSE[1];
        PaperBounds right = GEOMETRY[1];
        if (restPage == null || right == null) {
            return;
        }
        Vector3f rest = beforePaperCorrection(restPage).transformPosition(new Vector3f(right.outerX() * 0.82f,
                right.topY() + 2.15f / 16f, right.maxZ() + 0.85f / 16f));
        Vector3f grip = rest;
        if (book.turning(partialTick) && SHEET[1] != null && GEOMETRY[3] != null) {
            PaperBounds tip = GEOMETRY[3];
            Vector3f edge = beforePaperCorrection(SHEET[1]).transformPosition(new Vector3f(tip.outerX(),
                    (tip.bottomY() + tip.topY()) * 0.5f, tip.maxZ() - 1.65f / 16f));
            // Offset the palm centre from the corner by less than half its width.
            edge.z += 0.055f;
            grip = rest.lerp(edge, CodexBookArms.pageContact(book, partialTick));
        } else {
            float cover = 1f - book.openness(partialTick);
            grip.lerp(beforePaperCorrection(spinePose.pose()).transformPosition(new Vector3f(0.16f, 0.04f, 0.43f)), cover * cover);
        }
        // Direct the forearm toward the lower right of the frame. Keep it out of the near plane
        // while the page rotates its outer edge toward the camera.
        Vector3f approach = new Vector3f(0.52f, -0.90f, grip.z + 0.10f);
        Quaternionf rotation = new Quaternionf().rotationTo(0, 1, 0,
                grip.x - approach.x, grip.y - approach.y, grip.z - approach.z);
        boolean slim = "slim".equals(player.getModelName());
        pose.pushPose();
        try {
            pose.last().pose().translation(grip).rotate(rotation);
            applyPaperCorrection(pose.last().pose());
            pose.last().normal().rotation(rotation);
            pose.scale(0.66f, 0.66f, 0.66f);
            pose.translate((slim ? 5.5f : 6f) / 16f, -(slim ? 11.5f : 11f) / 16f, 0);
            renderer.renderRightHand(pose, buffers, light, player);
            if (vector != null) {
                float y = (slim ? 2.5f : 2f) / 16f;
                float x = (slim ? -7f : -8f) / 16f;
                vector.occludeWithArm(pose.last().pose(), x, -4f / 16f, y - 2f / 16f, y + 10f / 16f,
                        -2f / 16f, 2f / 16f);
            }
        } finally {
            pose.popPose();
        }
    }

    // ===== 视角曲线 =====

    /** 曲线在俯仰 {@code pitch}（度，正值 = 低头）处的值：关键帧 {@link #CURVE_PITCH} 之间线性插值，两端取端点值 */
    static float curve(float[] values, float pitch) {
        int last = CURVE_PITCH.length - 1;
        if (pitch <= CURVE_PITCH[0]) {
            return values[0];
        }
        if (pitch >= CURVE_PITCH[last]) {
            return values[last];
        }
        for (int i = 1; i <= last; i++) {
            if (pitch <= CURVE_PITCH[i]) {
                float t = (pitch - CURVE_PITCH[i - 1]) / (CURVE_PITCH[i] - CURVE_PITCH[i - 1]);
                return Mth.lerp(t, values[i - 1], values[i]);
            }
        }
        return values[last];
    }

    /** 抬书进度：低头 {@link #RISE_FROM}° 以上记 0、{@link #RISE_TO}° 以下记 1，中间 smoothstep */
    static float rise(float pitch) {
        float t = Mth.clamp((pitch - RISE_FROM) / (RISE_TO - RISE_FROM), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** 最近一帧的抬书进度（开发期实机复核读取） */
    static float lastRise() {
        return lastRise;
    }

    /** 最近一帧是否画了书页正文（开发期实机复核读取） */
    static boolean lastText() {
        return lastText;
    }

    static boolean lastTurningSheet() {
        return SHEET[0] != null && SHEET[1] != null;
    }

    // ===== 书页正文 =====

    /** 在 GeckoLib 画到 pages_left / pages_right 时记下骨骼矩阵（只记，不画） */
    private static void capture(PoseStack pose, GeoBone bone) {
        if ("spine".equals(bone.getName())) {
            pose.pushPose();
            RenderUtils.prepMatrixForBone(pose, bone);
            pose.scale(1f / bone.getScaleX(), 1f, 1f);
            spinePose = pose.last();
            pose.popPose();
            return;
        }
        int slot = switch (bone.getName()) {
            case "pages_left" -> 0;
            case "pages_right" -> 1;
            case "flip_page" -> 2;
            case "flip_page_tip" -> 3;
            default -> -1;
        };
        if (slot < 0 || bone.isHidden() || bone.getCubes().isEmpty()) {
            return;
        }
        pose.pushPose();
        RenderUtils.prepMatrixForBone(pose, bone);
        Matrix4f boneMatrix = new Matrix4f(pose.last().pose());
        pose.popPose();
        if (slot >= 2) {
            bounds(slot, bone);
            SHEET[slot - 2] = boneMatrix;
            return;
        }
        bounds(slot, bone);
        Matrix4f local = CANVAS[slot];
        PAGE_POSE[slot] = boneMatrix;
        LOCAL[slot] = local;
        PAGE[slot] = local == null ? null : new Matrix4f(boneMatrix).mul(local);
    }

    private static PaperBounds bounds(int slot, GeoBone bone) {
        if (GEOMETRY_BONES[slot] != bone) {
            GEOMETRY_BONES[slot] = bone;
            PaperBounds bounds = paperBounds(bone, slot < 2);
            GEOMETRY[slot] = bounds;
            if (slot < 2) {
                CANVAS[slot] = bounds == null ? null : pageCanvas(bounds);
            }
        }
        return GEOMETRY[slot];
    }

    private static PaperBounds paperBounds(GeoBone bone, boolean topOnly) {
        GeoQuad up = null;
        float topY = -Float.MAX_VALUE;
        float bottomY = Float.MAX_VALUE;
        for (GeoCube cube : bone.getCubes()) {
            for (GeoQuad quad : cube.quads()) {
                if (quad == null || topOnly && quad.direction() != Direction.UP) {
                    continue;
                }
                float y = -Float.MAX_VALUE;
                for (GeoVertex v : quad.vertices()) {
                    y = Math.max(y, v.position().y());
                    bottomY = Math.min(bottomY, v.position().y());
                }
                if (quad.direction() == Direction.UP && y > topY) {
                    topY = y;
                    up = quad;
                }
            }
        }
        if (up == null) {
            return null;
        }
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (GeoVertex v : up.vertices()) {
            minX = Math.min(minX, v.position().x());
            maxX = Math.max(maxX, v.position().x());
            minZ = Math.min(minZ, v.position().z());
            maxZ = Math.max(maxZ, v.position().z());
        }
        return maxX > minX && maxZ > minZ ? new PaperBounds(minX, maxX, bottomY, topY, minZ, maxZ) : null;
    }

    /** 画布 x 沿纸面横向，y 朝书脚，z 沿纸面法线。 */
    private static Matrix4f pageCanvas(PaperBounds bounds) {
        float lenU = bounds.maxX() - bounds.minX();
        float lenV = bounds.maxZ() - bounds.minZ();
        float s = Math.min(lenU * (1 - 2 * MARGIN_U) / CodexHeldPages.W, lenV * (1 - 2 * MARGIN_V) / CodexHeldPages.H);
        float ou = (lenU - CodexHeldPages.W * s) / 2, ov = (lenV - CodexHeldPages.H * s) / 2;
        // 列主序：第 1 列 = 画布 x 轴，第 2 列 = 画布 y 轴，第 3 列 = 法线，第 4 列 = 原点
        return new Matrix4f(
                s, 0, 0, 0,
                0, 0, s, 0,
                0, s, 0, 0,
                bounds.minX() + ou, bounds.topY() + TEXT_LIFT, bounds.minZ() + ov, 1);
    }

    /** 起落点取自两页堆的实际顶面，转动用独立的均匀比例，避免继承页堆的纵向缩放。 */
    private static boolean positionSheet(PoseStack pose, CodexHeldBook book, GeoBone bone, float partialTick) {
        Matrix4f left = PAGE_POSE[0];
        Matrix4f right = PAGE_POSE[1];
        PaperBounds sheet = bounds(2, bone);
        if (left == null || right == null || sheet == null || LOCAL[0] == null || LOCAL[1] == null) {
            return false;
        }
        left = beforePaperCorrection(left);
        right = beforePaperCorrection(right);
        boolean forward = book.forward();
        float time = book.turnProgress(partialTick);
        float eased = time * time * (3 - 2 * time);
        float turn = forward ? eased : 1 - eased;
        PaperBounds leftPage = GEOMETRY[0], rightPage = GEOMETRY[1];
        Vector3f start = right.transformPosition(new Vector3f(rightPage.innerX(), rightPage.topY(), 0));
        Vector3f end = left.transformPosition(new Vector3f(leftPage.innerX(), leftPage.topY(), 0));
        Vector3f rightUp = right.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f leftUp = left.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f across = right.transformDirection(new Vector3f(1, 0, 0));
        float scale = across.length();
        across.div(scale);
        Vector3f target = left.transformDirection(new Vector3f(-1, 0, 0)).normalize();
        Vector3f spine = right.transformDirection(new Vector3f(0, 0, 1)).normalize();
        float angle = (float) Math.atan2(spine.dot(across.cross(target, new Vector3f())), across.dot(target));
        float sweepSign = Math.signum(sheet.outerX() - sheet.innerX());
        if (angle * sweepSign < 0) {
            angle += sweepSign * Mth.TWO_PI;
        }
        float clearance = (sheet.halfThickness() + SHEET_GAP) * scale;
        start.fma(clearance, rightUp);
        end.fma(clearance, leftUp);
        Vector3f hinge = start.lerp(end, turn)
                .fma(Mth.sin(Mth.PI * turn) * TURN_LIFT * scale, rightUp.add(leftUp).normalize());
        Quaternionf rotation = right.getUnnormalizedRotation(new Quaternionf()).normalize().rotateZ(angle * turn);
        pose.last().pose().translation(hinge).rotate(rotation).scale(scale)
                .translate(-sheet.innerX(), -(sheet.topY() + sheet.bottomY()) * 0.5f, 0);
        applyPaperCorrection(pose.last().pose());
        pose.last().normal().rotation(rotation);
        return true;
    }

    private static void drawPages(Minecraft client, MultiBufferSource buffers, int light, float partialTick, String owner,
            CodexHeldVectorText.Frame vector) {
        // 左右页内容固定绑在骨骼上：pages_left 画左页（偶数页），pages_right 画右页；背对镜头的一页只是不画
        Matrix4f left = facing(PAGE[0]);
        Matrix4f right = facing(PAGE[1]);
        if (left != null) {
            CodexHeldPages.Face face = CodexHeldBook.leftFace(partialTick);
            CodexHeldPages.draw(new CodexHeldPages.Page(client.font, buffers, left, light, null, 0,
                    false, true, false, vector, face), face, owner);
        }
        if (right != null) {
            CodexHeldPages.Face face = CodexHeldBook.rightFace(partialTick);
            CodexHeldPages.draw(new CodexHeldPages.Page(client.font, buffers, right, light, null, 0,
                    false, true, false, vector, face), face, owner);
        }
    }

    /** 纸的正反面各继承落在对应页堆时的画布原点、方向与字号。 */
    private static void drawSheet(Minecraft client, MultiBufferSource buffers, int light, String owner,
            CodexHeldVectorText.Frame vector) {
        if (!lastTurningSheet() || LOCAL[0] == null || LOCAL[1] == null || GEOMETRY[3] == null) {
            return;
        }
        PaperBounds paper = GEOMETRY[2];
        PaperBounds left = GEOMETRY[0], right = GEOMETRY[1];
        Matrix4f front = new Matrix4f()
                .translation(paper.innerX() - right.innerX(), paper.topY() - right.topY(), 0).mul(LOCAL[1]);
        Matrix4f back = new Matrix4f()
                .translation(paper.innerX() + left.innerX(), paper.bottomY() + left.topY(), 0)
                .scale(-1, -1, 1).mul(LOCAL[0]);
        sheetFace(client, buffers, light, front, CodexHeldBook.sheetFront(), owner, vector);
        sheetFace(client, buffers, light, back, CodexHeldBook.sheetBack(), owner, vector);
    }

    private static void sheetFace(Minecraft client, MultiBufferSource buffers, int light, Matrix4f local,
            CodexHeldPages.Face page, String owner, CodexHeldVectorText.Frame vector) {
        Matrix4f inner = new Matrix4f(SHEET[0]).mul(local);
        Matrix4f tip = new Matrix4f(SHEET[1]).mul(local);
        boolean innerVisible = facing(inner) != null;
        boolean tipVisible = facing(tip) != null;
        if (!innerVisible && !tipVisible) {
            return;
        }
        PaperBounds edge = GEOMETRY[3];
        float foldU = (edge.innerX() - local.m30()) / local.m00();
        float tipU = (edge.outerX() - local.m30()) / local.m00();
        CodexHeldPages.draw(new CodexHeldPages.Page(client.font, buffers, inner, light, tip, foldU,
                tipU > foldU, innerVisible, tipVisible, vector, page), page, owner);
    }

    /** 页面背向镜头或几乎侧对（翻开 / 合上途中）时不画字 */
    private static Matrix4f facing(Matrix4f page) {
        if (page == null) {
            return null;
        }
        Matrix4f uncorrected = beforePaperCorrection(page);
        Vector3f center = uncorrected.transformPosition(new Vector3f(CodexHeldPages.W / 2, CodexHeldPages.H / 2, 0));
        Vector3f normal = uncorrected.transformDirection(new Vector3f(0, 0, 1)).normalize();
        return normal.dot(center.negate().normalize()) > MIN_FACING ? page : null;
    }

    private static void fitReadingPose(PoseStack pose, GeoBone root, CodexHeldBook book, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        CodexHeldLayout.Paper paper = new CodexHeldLayout.Paper(client);
        pose.pushPose();
        try {
            RenderUtils.prepMatrixForBone(pose, root);
            for (GeoBone cover : root.getChildBones()) {
                for (GeoBone page : cover.getChildBones()) {
                    int slot = switch (page.getName()) {
                        case "pages_left" -> 0;
                        case "pages_right" -> 1;
                        default -> -1;
                    };
                    if (slot < 0 || page.isHidden() || bounds(slot, page) == null) {
                        continue;
                    }
                    pose.pushPose();
                    float saved = page.getScaleY();
                    try {
                        RenderUtils.prepMatrixForBone(pose, cover);
                        page.setScaleY(pageThickness(book, partialTick, slot == 0, saved));
                        RenderUtils.prepMatrixForBone(pose, page);
                        paper.include(new Matrix4f(pose.last().pose()).mul(CANVAS[slot]));
                    } finally {
                        page.setScaleY(saved);
                        pose.popPose();
                    }
                }
            }
        } finally {
            pose.popPose();
        }
        paperCorrection = paper.correction(client, readingFit);
        if (paperCorrection != null) {
            inversePaperCorrection = new Matrix4f(paperCorrection).invert();
            applyPaperCorrection(pose.last().pose());
        }
    }

    // The grip and turning sheet use rigid rotations in the original camera space.
    private static Matrix4f beforePaperCorrection(Matrix4f pose) {
        return inversePaperCorrection == null ? pose : new Matrix4f(inversePaperCorrection).mul(pose);
    }

    private static void applyPaperCorrection(Matrix4f pose) {
        if (paperCorrection != null) {
            paperCorrection.mul(pose, pose);
        }
    }

    private static float pageThickness(CodexHeldBook book, float partialTick, boolean left, float scale) {
        float fill = book.pageBalance(partialTick);
        return scale * Mth.lerp(left ? fill : 1 - fill, 0.86f, 1.14f);
    }

    private static GeoObjectRenderer<CodexHeldBook> renderer() {
        if (renderer == null) {
            renderer = new GeoObjectRenderer<>(new GeoModel<CodexHeldBook>() {
                @Override
                public ResourceLocation getModelResource(CodexHeldBook animatable) {
                    return GEO;
                }

                @Override
                public ResourceLocation getTextureResource(CodexHeldBook animatable) {
                    return EnergyGeometry.WHITE;
                }

                @Override
                public ResourceLocation getAnimationResource(CodexHeldBook animatable) {
                    return ANIMATION;
                }
            }) {
                @Override
                public void createVerticesOfQuad(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer buffer,
                        int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
                    int stock = quad.direction() == Direction.DOWN ? bottomStock : topStock;
                    CodexBookSurface.draw(quad, pose, normal, buffer, packedLight, packedOverlay, red, green, blue, alpha, stock);
                }

                // Recursive bone visits can nest a two-sided sheet inside the right page stack.
                private int topStock = -1;
                private int bottomStock = -1;

                @Override
                public void renderRecursively(PoseStack poseStack, CodexHeldBook animatable, GeoBone bone,
                        RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                        float partialTick, int packedLight, int packedOverlay, float red, float green, float blue,
                        float alpha) {
                    int previousTop = topStock;
                    int previousBottom = bottomStock;
                    topStock = bottomStock = -1;
                    if (animatable == CodexHeldBook.INSTANCE) {
                        switch (bone.getName()) {
                            case "pages_left", "pages_right" -> topStock = bottomStock = stock(
                                    animatable.stackView("pages_left".equals(bone.getName()), partialTick));
                            case "flip_page", "flip_page_tip" -> {
                                topStock = stock(animatable.sheetView(true));
                                bottomStock = stock(animatable.sheetView(false));
                            }
                        }
                    }
                    try {
                        renderBookBone(poseStack, animatable, bone, renderType, bufferSource, buffer,
                                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                    } finally {
                        topStock = previousTop;
                        bottomStock = previousBottom;
                    }
                }

                private int stock(CodexHeldNav.View view) {
                    CodexPaper paper = CodexPaperPreferences.style(view.volume());
                    int wear = CodexPaperPreferences.wear(view.volume());
                    // Age warms the stock itself, including the fore edge and reverse of the turning leaf.
                    int aged = paper.dark ? 0x514139 : 0xB68C59;
                    return net.minecraft.util.FastColor.ARGB32.lerp(wear * 0.13f, paper.paper, aged);
                }

                private void renderBookBone(PoseStack poseStack, CodexHeldBook animatable, GeoBone bone,
                        RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                        float partialTick, int packedLight, int packedOverlay, float red, float green, float blue,
                        float alpha) {
                    String name = bone.getName();
                    if ("book".equals(name) && readingFit > 0 && !isReRender) {
                        poseStack.pushPose();
                        try {
                            fitReadingPose(poseStack, bone, animatable, partialTick);
                            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                                    false, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                        } finally {
                            poseStack.popPose();
                        }
                        return;
                    }
                    if ("flip_page".equals(name)) {
                        if (!animatable.turning(partialTick)) {
                            return;
                        }
                        poseStack.pushPose();
                        try {
                            if (positionSheet(poseStack, animatable, bone, partialTick)) {
                                if (!isReRender) {
                                    capture(poseStack, bone);
                                }
                                super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                                        isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                            }
                        } finally {
                            poseStack.popPose();
                        }
                        return;
                    }
                    if ("flip_page_tip".equals(name)) {
                        float saved = bone.getRotZ();
                        float t = animatable.turnProgress(partialTick);
                        float arch = Mth.sin(Mth.PI * t);
                        bone.setRotZ(saved + (animatable.forward() ? -0.22f : 0.22f) * arch * arch);
                        try {
                            if (!isReRender) {
                                capture(poseStack, bone);
                            }
                            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                                    isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                        } finally {
                            bone.setRotZ(saved);
                        }
                        return;
                    }
                    boolean leftPage = "pages_left".equals(name);
                    if (leftPage || "pages_right".equals(name)) {
                        float saved = bone.getScaleY();
                        bone.setScaleY(pageThickness(animatable, partialTick, leftPage, saved));
                        try {
                            if (!isReRender) {
                                capture(poseStack, bone);
                            }
                            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                                    isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                        } finally {
                            bone.setScaleY(saved);
                        }
                        return;
                    }
                    if (!isReRender) {
                        capture(poseStack, bone);
                    }
                    super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                            partialTick, packedLight, packedOverlay, red, green, blue, alpha);
                }
            };
        }
        return renderer;
    }
}
