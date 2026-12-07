package com.example.akaishi.forbidden.magic.rework;

import java.util.*;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Anchor;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Audience;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Layer;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Trigger;

/** v3.2语义权威目录；与旧51词显式分版，尚未暗接旧执行器。 */
public final class ReworkWordCatalog {
    public static final int SEMANTIC_VERSION = 3;
    public enum Category { EFFECT, DELIVERY, SHAPE, TIMING, MODIFIER, TARGET }

    public static boolean isTargetWord(String id) {
        Word word = byId(id);
        return word != null && word.category() == Category.TARGET;
    }
    public enum Axis { ATTACK, DEFENSE, UTILITY, NONE }
    public record Word(String id, String label, Category category, Axis axis, String base,
            String unit, int cost, int cooldownTicks, int windupTicks, int durationTicks,
            String defaultDelivery, int unlockTier, String explanation) {
        public boolean effect() { return category == Category.EFFECT; }
        /** 该词的全部附属属性，与本条定义写在同一处。 */
        public Traits traits() { return TRAITS.get(id); }
        public boolean has(Role role) { return traits().roles().contains(role); }
        public WordKey key() { return WordKey.of(label); }
    }
    /** 66 个词（v3_2 的 63 词 + v3_3 指向 3 词）的类型化名字；常量名与 id 后缀一致，label 与词表中文名一致，check() 校验一一对应。 */
    public enum WordKey {
        STRIKE("击"),
        BLAST("爆"),
        ERODE("蚀"),
        BIND("缚"),
        PRESS("压"),
        PULL("牵"),
        PUSH("斥"),
        HEAL("愈"),
        WARD("护"),
        SCREEN("屏"),
        GUARD_LINK("佑"),
        CLEANSE("净"),
        EMPOWER("强"),
        SIPHON("汲"),
        RECOIL("反"),
        WEAKEN("削"),
        SEVER("断"),
        SEAL("封"),
        SHIFT("折"),
        DECOY("影"),
        MARK("标"),
        SENSE("感"),
        CONCEAL("隐"),
        PROJECT("投"),
        CHANNEL("流"),
        ATTACH("附"),
        PLACE("置"),
        SWEEP("挥"),
        ORBIT("绕"),
        LINE("线"),
        SCATTER("散"),
        CURTAIN("幕"),
        RING("环"),
        VOLUME("域"),
        DOME("笼"),
        CHAIN("链"),
        VORTEX("旋"),
        WAVE("涛"),
        FALL("坠"),
        RISE("升"),
        RAIN("雨"),
        DELAY("延"),
        SUSTAIN("续"),
        TRIGGER("触"),
        ECHO("回"),
        BURST("连"),
        RAMP("渐"),
        QUICK("瞬"),
        PIERCE("贯"),
        BREACH("破"),
        RETURN("返"),
        BOUNCE("弹"),
        STEADY("稳"),
        CHARGE("蓄"),
        FORK("叉"),
        EXPAND("扩"),
        FOCUS("凝"),
        REACH("远"),
        HASTE("疾"),
        LINGER("滞"),
        WEIGHT("重"),
        GUIDE("引"),
        RESTRAIN("敛"),
        // v3_3 指向词（2026-11-27）。
        SELF("我"),
        YOU("你"),
        OTHER("他");
        private static final Map<String, WordKey> BY_LABEL = new HashMap<>();
        static { for (WordKey k : values()) BY_LABEL.put(k.label, k); }
        private final String label;
        WordKey(String label) { this.label = label; }
        public String label() { return label; }
        public Word word() { return byLabel(label); }
        /** 非词名（如投送族“自身”）返回 null。 */
        public static WordKey of(String label) { return label == null ? null : BY_LABEL.get(label); }
    }
    /** 主投送：6 个投送词、3 个投送族、无投送与模板专用复合送法；toString 返回中文名，用于诊断与对照输出。 */
    public enum MainDelivery {
        NONE(""), PROJECT(WordKey.PROJECT), CHANNEL(WordKey.CHANNEL), ATTACH(WordKey.ATTACH), PLACE(WordKey.PLACE),
        SWEEP(WordKey.SWEEP), ORBIT(WordKey.ORBIT), SELF("自身"), FRONT("前方定向"), SELF_PULSE("自身脉冲"),
        /** 折+影 原子模板的复合送法；只出现在规范化结果里，计划编译阶段拒绝。 */
        SHIFT_DECOY("自身折/原地置影");
        private static final Map<String, MainDelivery> BY_LABEL = new HashMap<>();
        static { for (MainDelivery d : values()) BY_LABEL.put(d.label, d); }
        private final String label;
        private final WordKey word;
        MainDelivery(String label) { this.label = label; this.word = null; }
        MainDelivery(WordKey word) { this.label = word.label(); this.word = word; }
        public String label() { return label; }
        /** 对应的投送词；投送族、无投送和模板送法返回 null。 */
        public WordKey word() { return word; }
        public boolean isEmpty() { return this == NONE; }
        public static MainDelivery of(String label) { return label == null ? null : BY_LABEL.get(label); }
        public static MainDelivery of(WordKey key) {
            if (key != null) for (MainDelivery d : values()) if (d.word == key) return d;
            return null;
        }
        public static MainDelivery require(String label) {
            MainDelivery d = of(label);
            if (d == null) throw new IllegalStateException("Unknown delivery " + label);
            return d;
        }
        @Override public String toString() { return label; }
    }
    /** 规范化器使用的空间与调度分组。 */
    public enum Role { GEOMETRY, SPECIAL_SPATIAL, MAIN_SCHEDULER, RAMP_HP, AREA }
    /** 视觉提示、可用投送（含自身/前方定向投送族）、效果最低冷却和分组；非效果词的投送与冷却为空/0。 */
    public record Traits(Anchor anchor, Trigger trigger, Audience audience, Layer layer,
                         Set<String> deliveries, int minimumCooldownTicks, Set<Role> roles) {
        public Traits { deliveries = Set.copyOf(deliveries); roles = Set.copyOf(roles); }
    }
    private static final Map<String, Traits> TRAITS = new LinkedHashMap<>();
    private static final Map<String, Word> WORDS = new LinkedHashMap<>();
    private static final Map<String, Word> LABELS = new LinkedHashMap<>();
    static {
        add(new Word("forbidden_hex:word_strike", "击", Category.EFFECT, Axis.ATTACK, "6", "HP总伤害", 80, 24, 6, 0, "投", 1, "集中直接伤害；无额外燃烧或击退"),
                t(Anchor.CONTACT, Trigger.CONTACT, L("contact_cone", .22, 60, 4, 5), "投流附置挥绕", 10, Role.RAMP_HP));
        add(new Word("forbidden_hex:word_blast", "爆", Category.EFFECT, Axis.ATTACK, "8", "HP总伤害", 120, 44, 8, 0, "投", 3, "命中或布置点范围爆炸，半径2格；不依赖标、不破坏方块"),
                t(Anchor.CONTACT, Trigger.CONTACT, L("collapse_then_shell", 1, .25, 9, 12), "投附置", 10, Role.AREA));
        add(new Word("forbidden_hex:word_erode", "蚀", Category.EFFECT, Axis.ATTACK, "8", "HP总伤害", 100, 40, 8, 80, "投", 2, "80tick分4次侵蚀，总额共享；受疗压制20%，不叠层相乘"),
                t(Anchor.TARGET, Trigger.APPLIED, L("peel_down", .2, .25, 80, 4), "投流附置挥绕", 10, Role.RAMP_HP));
        add(new Word("forbidden_hex:word_bind", "缚", Category.EFFECT, Axis.ATTACK, "18", "减速比例×tick", 90, 40, 8, 40, "投", 2, "默认减速45%持续40tick；强度上限65%，不关AI"),
                t(Anchor.TARGET, Trigger.APPLIED, L("leg_helix", 1, .03, 40, 1), "投流附置挥绕", 10));
        add(new Word("forbidden_hex:word_press", "压", Category.EFFECT, Axis.ATTACK, "8", "控制点", 90, 40, 8, 20, "投", 3, "限定向下1格与25%减速20tick；分别经碰撞/抗性校验，不是眩晕"),
                t(Anchor.TARGET, Trigger.APPLIED, L("descending_chevrons", 1, .6, 4, 3), "投附置挥", 10));
        add(new Word("forbidden_hex:word_pull", "牵", Category.EFFECT, Axis.ATTACK, "2.5", "格累计位移", 85, 30, 6, 0, "投", 2, "拉向已声明锚点；遇墙停止，不自动打伤害"),
                t(Anchor.TARGET, Trigger.APPLIED, L("inward_arrows", 1, .04, 4, 3), "投流附置挥", 20));
        add(new Word("forbidden_hex:word_push", "斥", Category.EFFECT, Axis.ATTACK, "3", "格累计位移", 85, 30, 6, 0, "投", 1, "推离锚点；移动另验友方许可，不直接附伤害"),
                t(Anchor.TARGET, Trigger.APPLIED, L("outward_half_wave", 1, .04, 4, 1), "投流附置挥绕", 20));
        add(new Word("forbidden_hex:word_heal", "愈", Category.EFFECT, Axis.DEFENSE, "5", "HP总治疗", 100, 40, 6, 0, "自身", 1, "自身或合法友方治疗，不溢出转盾、不复活"),
                t(Anchor.TARGET, Trigger.APPLIED, L("inward_motes", .55, .045, 8, 6), "投流附置绕|自身", 16, Role.RAMP_HP));
        add(new Word("forbidden_hex:word_ward", "护", Category.EFFECT, Axis.DEFENSE, "10", "HP吸收容量", 110, 60, 6, 80, "自身", 1, "有限吸收池；区域版本为共享总池，续不周期补满"),
                t(Anchor.TARGET, Trigger.STATE, L("existing_ward", 1, 0, 0, 0), "投附置绕|自身", 20));
        add(new Word("forbidden_hex:word_screen", "屏", Category.EFFECT, Axis.DEFENSE, "18", "IP拦截点", 100, 50, 6, 80, "前方定向", 2, "有朝向的薄拦截面；只拦登记弹体，不挡生物"),
                t(Anchor.FIELD, Trigger.STATE, L("barrier_plane", 2, 2, 0, 1), "附置绕|前方定向", 20, Role.AREA));
        add(new Word("forbidden_hex:word_guard_link", "佑", Category.EFFECT, Axis.DEFENSE, "12", "HP承接容量", 130, 80, 8, 80, "附", 4, "为一名许可队友承担30%合格伤害；总承接容量有限，施法者低血断开"),
                t(Anchor.LINK, Trigger.APPLIED, L("guard_link", 1, .04, 0, 1), "附", 20));
        add(new Word("forbidden_hex:word_cleanse", "净", Category.EFFECT, Axis.DEFENSE, "2", "解除点", 90, 40, 6, 0, "自身", 2, "按优先表解除许可负面，失败/无状态不冒成功"),
                t(Anchor.TARGET, Trigger.APPLIED, L("cleansing_ring", 1, .04, 8, 3), "投流附置绕|自身", 20));
        add(new Word("forbidden_hex:word_empower", "强", Category.EFFECT, Axis.DEFENSE, "2", "HP额外输出额度", 100, 60, 8, 80, "自身", 2, "最多增幅20%且受额外输出池约束，不放大自身或返还"),
                t(Anchor.OUTLET, Trigger.STATE, L("outlet_satellites", .12, .03, 0, 2), "投附置|自身", 20));
        add(new Word("forbidden_hex:word_siphon", "汲", Category.EFFECT, Axis.ATTACK, "4", "HP总伤害", 110, 44, 8, 0, "投", 3, "有效生命损伤的25%恢复自身，每次施法最多2HP；非生物/友方/支付不触发"),
                t(Anchor.LINK, Trigger.APPLIED, L("return_motes", 1, .03, 6, 1), "投流附挥", 10, Role.RAMP_HP));
        add(new Word("forbidden_hex:word_recoil", "反", Category.EFFECT, Axis.DEFENSE, "6", "HP减免容量", 100, 60, 4, 20, "自身", 4, "20tick架势，减免25%且最多6HP；首次合格近战回敬2HP，不再触发反/汲/触"),
                t(Anchor.TARGET, Trigger.STATE, L("counter_arc", .5, .04, 20, 1), "附|自身", 20));
        add(new Word("forbidden_hex:word_weaken", "削", Category.EFFECT, Axis.ATTACK, "240", "护甲点×tick", 90, 50, 8, 60, "投", 3, "基础4护甲点持续60tick；最多原护甲50%，不负防御、不通吃魔法抗性"),
                t(Anchor.TARGET, Trigger.APPLIED, L("armor_shards", .2, .04, 8, 4), "投附置", 10));
        add(new Word("forbidden_hex:word_sever", "断", Category.EFFECT, Axis.UTILITY, "2", "解除点", 100, 50, 6, 0, "投", 3, "终止许可持续/连接；自身场域可主动撤除，但不引爆、不退款"),
                t(Anchor.LINK, Trigger.APPLIED, L("sever_cross", .45, .04, 6, 2), "投附置|自身", 10));
        add(new Word("forbidden_hex:word_seal", "封", Category.EFFECT, Axis.ATTACK, "2", "封禁等级点", 150, 90, 8, 40, "投", 4, "仅适配表内特殊能力；普通40tick，Boss只允许打断或有限延缓"),
                t(Anchor.TARGET, Trigger.APPLIED, L("closing_cage", .6, .04, 8, 4), "投附置", 10));
        add(new Word("forbidden_hex:word_shift", "折", Category.EFFECT, Axis.UTILITY, "5", "格安全位移", 110, 60, 6, 0, "自身", 3, "自己或获位移许可队友短距移动；路径和落点都验，不穿墙"),
                t(Anchor.LINK, Trigger.APPLIED, L("safe_blink_path", 1, .04, 4, 1), "附|自身", 20));
        add(new Word("forbidden_hex:word_decoy", "影", Category.EFFECT, Axis.UTILITY, "60", "tick诱饵存续", 90, 60, 8, 60, "置", 4, "固定一个轻量诱饵，增长走寿命至200tick；限支持AI，不暗带标/伤害"),
                t(Anchor.TARGET, Trigger.STATE, L("decoy_outline", 1, .2, 20, 12), "置附", 10));
        add(new Word("forbidden_hex:word_mark", "标", Category.EFFECT, Axis.UTILITY, "200", "tick印记存续", 35, 12, 4, 200, "投", 2, "固定一个有主人的目标/位置引用，增长走寿命至400tick；共享需授权，不附伤害"),
                t(Anchor.TARGET, Trigger.APPLIED, Audience.AUTHORIZED, L("private_mark", .2, .03, 0, 1), "投附置", 8));
        add(new Word("forbidden_hex:word_sense", "感", Category.EFFECT, Axis.UTILITY, "240", "目标数×tick识别", 65, 30, 6, 60, "自身脉冲", 3, "基础4目标60tick，8格视线内识破受支持隐匿；不透墙、不免费破甲"),
                t(Anchor.TARGET, Trigger.APPLIED, Audience.AUTHORIZED, L("visible_scan", 8, .04, 20, 1), "附置|自身", 10));
        add(new Word("forbidden_hex:word_conceal", "隐", Category.EFFECT, Axis.UTILITY, "80", "tick隐匿", 90, 70, 8, 80, "自身", 3, "支持AI发现系数0.5；攻击/受有效攻击暴露，不保证真人看不见"),
                t(Anchor.TARGET, Trigger.APPLIED, L("conceal_ripple", .8, .03, 6, 1), "附|自身", 10));
        add(new Word("forbidden_hex:word_project", "投", Category.DELIVERY, Axis.NONE, "", "", 12, 0, 0, 0, "", 1, "默认24格、1格/tick弹体；一次触碰按最近碰撞处理"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("bolt", .14, .07, 8, 1), "", 0));
        add(new Word("forbidden_hex:word_channel", "流", Category.DELIVERY, Axis.NONE, "", "", 20, 0, 0, 0, "", 3, "持续供给，默认60tick、每20tick一个预算包；松手停止，画面不决定脉冲"),
                t(Anchor.LINK, Trigger.PAID_PULSE, L("channel_bead", 1, .04, 20, 2), "", 0));
        add(new Word("forbidden_hex:word_attach", "附", Category.DELIVERY, Axis.NONE, "", "", 12, 0, 0, 0, "", 1, "12格视线内直接绑定；不附赠飞行或穿墙，建立时付费"),
                t(Anchor.LINK, Trigger.DELIVERY, L("attach_line", 1, .03, 4, 1), "", 0));
        add(new Word("forbidden_hex:word_place", "置", Category.DELIVERY, Axis.NONE, "", "", 16, 0, 0, 0, "", 2, "12格内可达固定锚点；不默认施法者脚下、不强加载区块"),
                t(Anchor.FIELD, Trigger.COMMIT, L("placed_arc", .25, .03, 6, 1), "", 0));
        add(new Word("forbidden_hex:word_sweep", "挥", Category.DELIVERY, Axis.NONE, "", "", 10, 0, 0, 0, "", 2, "实际杖尖扫掠弧，半径2.5格；先墙后人，不因贴脸跳过碰撞"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("sweep_trail", 1, .3, 4, 1), "", 0));
        add(new Word("forbidden_hex:word_orbit", "绕", Category.DELIVERY, Axis.NONE, "", "", 24, 0, 0, 0, "", 3, "默认2载体、半径1.2格、80tick；共享总额，触碰后该份消耗"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("orbit_crystal", 1.2, .1, 40, 1), "", 0));
        add(new Word("forbidden_hex:word_line", "线", Category.SHAPE, Axis.NONE, "", "", 10, 0, 0, 0, "", 2, "细长胶囊区域；流默认16格，墙体截断"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("line_tube", .15, .15, 0, 1), "", 0, Role.GEOMETRY, Role.AREA));
        add(new Word("forbidden_hex:word_scatter", "散", Category.SHAPE, Axis.NONE, "", "", 12, 0, 0, 0, "", 2, "默认3支、半角15度；分摊同一总额"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("fan", 15, .07, 0, 3), "", 0));
        add(new Word("forbidden_hex:word_curtain", "幕", Category.SHAPE, Axis.NONE, "", "", 20, 0, 0, 0, "", 3, "横向薄带，默认宽4高2厚0.3格；不自动实体碰撞"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("curtain", 4, .3, 0, 6), "", 0, Role.GEOMETRY, Role.AREA));
        add(new Word("forbidden_hex:word_ring", "环", Category.SHAPE, Axis.NONE, "", "", 16, 0, 0, 0, "", 3, "默认外半径2、内半径1.2、高1格；环心不作用"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("hollow_ring", 2, 1.2, 0, 1), "", 0, Role.GEOMETRY, Role.AREA));
        add(new Word("forbidden_hex:word_volume", "域", Category.SHAPE, Axis.NONE, "", "", 18, 0, 0, 0, "", 2, "默认半径2高2格体积；普通击范围均分，爆默认球域属同义"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("field", 2, .15, 0, 1), "", 0, Role.GEOMETRY, Role.AREA));
        add(new Word("forbidden_hex:word_dome", "笼", Category.SHAPE, Axis.NONE, "", "", 26, 0, 0, 0, "", 4, "半径2格球壳/半球壳；屏可拦弹，缚仅对接触边界者施加减速"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("cage", 2, .35, 0, 1), "", 0, Role.GEOMETRY, Role.AREA));
        add(new Word("forbidden_hex:word_chain", "链", Category.SHAPE, Axis.NONE, "", "", 22, 0, 0, 0, "", 3, "默认3目标，最大4；逐跳8格、视线和权限重验，共享总额"),
                t(Anchor.LINK, Trigger.DELIVERY, L("chain_hops", 1, .04, 2, 4), "", 0));
        add(new Word("forbidden_hex:word_vortex", "旋", Category.SHAPE, Axis.NONE, "", "", 26, 0, 0, 0, "", 3, "置/附圆柱旋转场，默认半径2高3格、40tick4脉冲；无免费牵引"),
                t(Anchor.FIELD, Trigger.PAID_PULSE, L("rising_helix", 2, 3, 40, 3), "", 0, Role.SPECIAL_SPATIAL, Role.AREA));
        add(new Word("forbidden_hex:word_wave", "涛", Category.SHAPE, Axis.NONE, "", "", 24, 0, 0, 0, "", 3, "宽3格、推进8格、40tick；局部地形每次落差≤1格，无免费推人"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("terrain_wave", 8, 3, 40, 4), "", 0, Role.SPECIAL_SPATIAL, Role.AREA));
        add(new Word("forbidden_hex:word_fall", "坠", Category.SHAPE, Axis.NONE, "", "", 22, 0, 0, 0, "", 3, "可达锚点上方最多4格落下1载体；必须存在净空与合法路径"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("fall_streak", 4, .5, 0, 1), "", 0, Role.SPECIAL_SPATIAL));
        add(new Word("forbidden_hex:word_rise", "升", Category.SHAPE, Axis.NONE, "", "", 22, 0, 0, 0, "", 4, "合法支撑面向上3格作用柱；不自动挑飞，低顶裁切而非穿顶"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("rising_column", 3, 1, 4, 1), "", 0, Role.SPECIAL_SPATIAL, Role.AREA));
        add(new Word("forbidden_hex:word_rain", "雨", Category.SHAPE, Axis.NONE, "", "", 32, 0, 0, 0, "", 4, "区域上方6个子载荷、60tick；同一总额和时间表，无独立额外脉冲"),
                t(Anchor.FIELD, Trigger.PAID_PULSE, L("rain_warnings", 2, .3, 60, 6), "", 0, Role.SPECIAL_SPATIAL, Role.AREA));
        add(new Word("forbidden_hex:word_delay", "延", Category.TIMING, Axis.NONE, "", "", 8, 0, 0, 0, "", 3, "默认延20tick、上限60；到时重验目标，预付不因空场退费"),
                t(Anchor.FIELD, Trigger.COMMIT, L("countdown_arc", 360, 0, 0, 1), "", 0, Role.MAIN_SCHEDULER));
        add(new Word("forbidden_hex:word_sustain", "续", Category.TIMING, Axis.NONE, "", "", 14, 0, 0, 0, "", 3, "状态寿命×2并取各效果上限（标400、影隐200）；流延长付费窗口，仍受全会话12脉冲/64节点限制"),
                t(Anchor.CARRIER, Trigger.STATE, L("double_rim", 1, .06, 0, 2), "", 0, Role.MAIN_SCHEDULER));
        add(new Word("forbidden_hex:word_trigger", "触", Category.TIMING, Axis.NONE, "", "", 18, 0, 0, 0, "", 4, "一次触发；无宿主区域监听100tick，次tick武装；标/影模板随宿主到期，不触发不退款"),
                t(Anchor.FIELD, Trigger.ARM, L("armed_breath", .4, .25, 20, 1), "", 0, Role.MAIN_SCHEDULER));
        add(new Word("forbidden_hex:word_echo", "回", Category.TIMING, Axis.NONE, "", "", 20, 0, 0, 0, "", 4, "20tick后原实际落点再执行一次，原份/回份各分一半总额；不复制整棵计划"),
                t(Anchor.FIELD, Trigger.PAID_PULSE, L("echo_ghost", .8, .4, 20, 2), "", 0, Role.MAIN_SCHEDULER));
        add(new Word("forbidden_hex:word_burst", "连", Category.TIMING, Axis.NONE, "", "", 16, 0, 0, 0, "", 2, "2—3次真实连发，默认3发间隔10tick；同目标有效伤害提交也至少间隔10tick，共享总额和一次支付/冷却"),
                t(Anchor.OUTLET, Trigger.PAID_PULSE, L("burst_outlets", 1, 1, 10, 3), "", 0, Role.MAIN_SCHEDULER));
        add(new Word("forbidden_hex:word_ramp", "渐", Category.TIMING, Axis.NONE, "", "", 10, 0, 0, 0, "", 4, "击/蚀/愈/汲至少3个计划脉冲；线性0.6→1.2归一；流各包分别购买加权额度/价格，结构费仅首包不加权"),
                t(Anchor.CARRIER, Trigger.PAID_PULSE, L("ramp_scale", .6, 1.2, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_quick", "瞬", Category.TIMING, Axis.NONE, "", "", 12, 0, 0, 0, "", 4, "起手×0.35至少1tick，GCD4tick；预算×0.90，CD×1.10"),
                t(Anchor.OUTLET, Trigger.COMMIT, L("quick_flash", .35, 1, 2, 1), "", 0));
        add(new Word("forbidden_hex:word_pierce", "贯", Category.MODIFIER, Axis.NONE, "", "", 18, 0, 0, 0, "", 4, "最多3个实体命中，不穿墙、不破甲、不重复同一目标；共享总额"),
                t(Anchor.CONTACT, Trigger.CONTACT, L("pierce_ring", .3, .03, 4, 1), "", 0));
        add(new Word("forbidden_hex:word_breach", "破", Category.MODIFIER, Axis.NONE, "", "", 16, 0, 0, 0, "", 4, "仅对应击/爆等支持伤害的当次护甲忽略25%，硬上限50%；不绕无敌/Boss"),
                t(Anchor.CONTACT, Trigger.CONTACT, L("breach_shard", .2, .04, 4, 1), "", 0));
        add(new Word("forbidden_hex:word_return", "返", Category.MODIFIER, Axis.NONE, "", "", 16, 0, 0, 0, "", 4, "同一弹体有限返航，往返总路程≤48格；每目标全程最多一次"),
                t(Anchor.CARRIER, Trigger.TURN, L("return_trail", 1, 1, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_bounce", "弹", Category.MODIFIER, Axis.NONE, "", "", 16, 0, 0, 0, "", 4, "按实际法线最多反弹2次，每次剩余额度×0.85、速度不变；总路程/寿命不重置，无穿墙"),
                t(Anchor.CONTACT, Trigger.BOUNCE, L("bounce_disc", .3, .85, 4, 1), "", 0));
        add(new Word("forbidden_hex:word_steady", "稳", Category.MODIFIER, Axis.NONE, "", "", 8, 0, 0, 0, "", 2, "流/蓄起手受击扰动减少30%；不免控、不额外提高伤害"),
                t(Anchor.OUTLET, Trigger.CHARGING, L("steady_ring", 1, .03, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_charge", "蓄", Category.MODIFIER, Axis.NONE, "", "", 12, 0, 0, 0, "", 3, "最多30tick，额度与成本同乘1.35；满蓄保持30tick后主动泄散，不伤玩家"),
                t(Anchor.OUTLET, Trigger.CHARGING, L("charge_shell", .22, .08, 30, 1), "", 0));
        add(new Word("forbidden_hex:word_fork", "叉", Category.MODIFIER, Axis.NONE, "", "", 18, 0, 0, 0, "", 3, "最多3支并行载体，共享总额；与散默认同一3支，不乘成9支"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("fork_carriers", 1, 1, 0, 3), "", 0));
        add(new Word("forbidden_hex:word_expand", "扩", Category.MODIFIER, Axis.NONE, "", "", 12, 0, 0, 0, "", 2, "有效区域半径×1.5，最大6格；总额按成长后分摊，不全员复制"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("dashed_radius", 1.5, 1, 0, 6), "", 0));
        add(new Word("forbidden_hex:word_focus", "凝", Category.MODIFIER, Axis.NONE, "", "", 10, 0, 0, 0, "", 4, "半径×0.65，集中覆盖；不额外再乘一份伤害"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("focus_core", .65, 1.5, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_reach", "远", Category.MODIFIER, Axis.NONE, "", "", 12, 0, 0, 0, "", 4, "投送距离×1.5，投最多48格/流24/附置18；不增加爆炸半径"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("longer_trail", 1, 1, 2, 1), "", 0));
        add(new Word("forbidden_hex:word_haste", "疾", Category.MODIFIER, Axis.NONE, "", "", 10, 0, 0, 0, "", 2, "弹速或涛推进速度×1.4；不增加脉冲总额，不是伤害倍率"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("velocity_stretch", 1.3, 1.4, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_linger", "滞", Category.MODIFIER, Axis.NONE, "", "", 10, 0, 0, 0, "", 4, "弹速/涛推进速度×0.55；寿命仍有上限，不免费获得持续场"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("slow_breath", 1, .6, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_weight", "重", Category.MODIFIER, Axis.NONE, "", "", 14, 0, 0, 0, "", 4, "投增加0.03格/tick²下坠；挥/投可将最多15%预算换冲击，不免费眩晕"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("weighted_arc", 1.3, 1, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_guide", "引", Category.MODIFIER, Axis.NONE, "", "", 14, 0, 0, 0, "", 4, "朝合法选中/授权标记目标微导向，≤3度/tick、总45度，逐tick视线重验"),
                t(Anchor.OWNER, Trigger.DELIVERY, Audience.OWNER, L("private_guides", 1, .2, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_restrain", "敛", Category.MODIFIER, Axis.NONE, "", "", 10, 0, 0, 0, "", 4, "声光更克制，支持AI惊动半径×0.7，SAN散射减半；不免支付或暴露"),
                t(Anchor.CARRIER, Trigger.DELIVERY, L("restrained", .7, .5, 0, 1), "", 0));
        // v3_3 指向词（2026-11-27）：只决定作用于谁；不进有效词数、不计价、无墨水、无冷却，不改射程/预算/形态。
        add(new Word("forbidden_hex:word_self", "我", Category.TARGET, Axis.NONE, "", "", 0, 0, 0, 0, "", 1, "只作用于施法者自己；不与送法词或形态词同写"),
                t(Anchor.OWNER, Trigger.COMMIT, L("target_self", 1, 0, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_you", "你", Category.TARGET, Axis.NONE, "", "", 0, 0, 0, 0, "", 1, "只结算送法第一个有效命中的对象，形态不再扩散"),
                t(Anchor.TARGET, Trigger.CONTACT, L("target_you", 1, 0, 0, 1), "", 0));
        add(new Word("forbidden_hex:word_other", "他", Category.TARGET, Axis.NONE, "", "", 0, 0, 0, 0, "", 1, "送法与形态覆盖到的全部对象，排除施法者"),
                t(Anchor.FIELD, Trigger.DELIVERY, L("target_other", 1, 0, 0, 1), "", 0));
    }
    private ReworkWordCatalog() {}
    private static void add(Word word, Traits traits) {
        if (WORDS.putIfAbsent(word.id(), word) != null || LABELS.putIfAbsent(word.label(), word) != null)
            throw new IllegalStateException("duplicate rework word " + word.id());
        TRAITS.put(word.id(), Objects.requireNonNull(traits));
    }
    private static Traits t(Anchor anchor, Trigger trigger, Layer layer, String deliveries, int minimumCooldown, Role... roles) {
        return t(anchor, trigger, Audience.NEARBY, layer, deliveries, minimumCooldown, roles);
    }
    /** deliveries：竖线前为单字投送词，竖线后为投送族全名，例如 "投附置|自身"。 */
    private static Traits t(Anchor anchor, Trigger trigger, Audience audience, Layer layer,
                            String deliveries, int minimumCooldown, Role... roles) {
        Set<String> support = new LinkedHashSet<>();
        String[] parts = deliveries.split("\\|", -1);
        parts[0].codePoints().forEach(cp -> support.add(new String(Character.toChars(cp))));
        for (int i = 1; i < parts.length; i++) support.add(parts[i]);
        return new Traits(anchor, trigger, audience, layer, support, minimumCooldown, Set.of(roles));
    }
    private static Layer L(String primitive, double size, double width, int ticks, int count) {
        return new Layer(primitive, size, width, ticks, count);
    }
    /** 带某分组的全部中文词名。 */
    public static Set<String> labels(Role role) {
        Set<String> labels = new LinkedHashSet<>();
        for (Word word : WORDS.values()) if (word.has(role)) labels.add(word.label());
        return Collections.unmodifiableSet(labels);
    }
    public static Word byId(String id) { return WORDS.get(id); }
    public static Word byLabel(String label) { return LABELS.get(label); }
    public static Collection<Word> all() { return Collections.unmodifiableCollection(WORDS.values()); }
    public static void check() {
        if (WORDS.size() != 66) throw new IllegalStateException("expected 66 rework words");
        int[] expected = {23, 6, 12, 7, 15, 3};
        for (Category category : Category.values()) {
            long count = all().stream().filter(w -> w.category() == category).count();
            if (count != expected[category.ordinal()]) throw new IllegalStateException("category count " + category);
        }
        if (WordKey.values().length != 66) throw new IllegalStateException("WordKey count");
        for (WordKey key : WordKey.values()) {
            Word word = key.word();
            if (word == null || !word.id().equals("forbidden_hex:word_" + key.name().toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("WordKey mismatch " + key);
        }
        for (Word word : all()) {
            if (word.key() == null) throw new IllegalStateException("word without WordKey " + word.id());
            Traits traits = word.traits();
            if (traits == null) throw new IllegalStateException("missing traits " + word.id());
            if (word.effect() && (traits.deliveries().isEmpty() || traits.minimumCooldownTicks() <= 0))
                throw new IllegalStateException("effect traits incomplete " + word.id());
            if (!word.effect() && (!traits.deliveries().isEmpty() || traits.minimumCooldownTicks() != 0))
                throw new IllegalStateException("non-effect carries effect-only traits " + word.id());
            if (word.category() == Category.TARGET && (word.cost() != 0 || !word.defaultDelivery().isEmpty()))
                throw new IllegalStateException("target word carries a price or delivery " + word.id());
        }
        for (MainDelivery d : MainDelivery.values())
            if (d.word() != null && d.word().word().category() != Category.DELIVERY)
                throw new IllegalStateException("MainDelivery bound to non-delivery word " + d.name());
        for (Word word : all()) {
            if (word.category() == Category.DELIVERY && MainDelivery.of(word.key()) == null)
                throw new IllegalStateException("delivery word without MainDelivery " + word.id());
            if (!word.effect()) continue;
            MainDelivery d = MainDelivery.of(word.defaultDelivery());
            if (d == null || d == MainDelivery.NONE || d == MainDelivery.SHIFT_DECOY)
                throw new IllegalStateException("default delivery " + word.id());
            for (String support : word.traits().deliveries()) {
                MainDelivery x = MainDelivery.of(support);
                if (x == null || x == MainDelivery.NONE || x == MainDelivery.SHIFT_DECOY)
                    throw new IllegalStateException("supported delivery " + word.id() + " " + support);
            }
        }
    }
}
