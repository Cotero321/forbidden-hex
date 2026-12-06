package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.Category;
import static com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.Word;

/** Bounded, world-free v3.2 frontend. It neither authorizes a cast nor calls legacy executors.
 * Rules checked here are distinct from target permissions, actual modifier usefulness, prices,
 * event budgets and executor support. A successful result is never an executable spell plan.
 */
public final class ReworkSpellNormalizer {
    public static final int MAX_INPUT_TOKENS = 64;
    public static final int MAX_TOKEN_CHARACTERS = 128;
    public static final int MAX_TEXT_CHARACTERS = 4096;
    public enum Kind {
        INVALID_INPUT, HARD_CONFLICT, STAGE_CONFLICT, MISSING_CONDITION,
        FIRST_VERSION_UNSUPPORTED, TRADEOFF, SYNONYM
    }
    public enum SemanticStatus { INVALID, INCOMPLETE, NORMALIZED }
    public enum FirstVersionStatus { REJECTED_BY_DESIGN, REQUIRES_TYPED_EXECUTOR_REVIEW }
    public enum ExecutionStatus { NOT_CONNECTED }
    public enum Template { NONE, SHIFT_DECOY, DECOY_HIT_BLAST, MARK_HIT_BLAST }
    /** v3_3 指向词 (2026-11-27): DEFAULT = no target word, each effect keeps its v3_2 default object. */
    public enum TargetMode { DEFAULT, SELF, YOU, OTHER }

    /** effectStages uses effect labels or full v3 IDs, with stage indices 0 and 1.
     * rampEffects must explicitly bind a mixed core's ramp to supported HP effects.
     */
    public record Request(List<String> tokens, Map<String, Integer> effectStages, Set<String> rampEffects) {
        public Request {
            Objects.requireNonNull(tokens, "tokens");
            Objects.requireNonNull(effectStages, "effectStages");
            Objects.requireNonNull(rampEffects, "rampEffects");
            if (tokens.size() > MAX_INPUT_TOKENS || effectStages.size() > 2 || rampEffects.size() > 2)
                throw new IllegalArgumentException("输入条目过多；请缩短词组或绑定表。");
            tokens = Collections.unmodifiableList(new ArrayList<>(tokens));
            effectStages = Collections.unmodifiableMap(new LinkedHashMap<>(effectStages));
            rampEffects = Collections.unmodifiableSet(new LinkedHashSet<>(rampEffects));
        }
        public Request(List<String> tokens) { this(tokens, Map.of(), Set.of()); }
    }

    public record Diagnostic(Kind kind, List<String> words, String reason, String suggestion,
                             boolean blocksNormalization, boolean needsSemanticBinding) {
        public Diagnostic { words = List.copyOf(words); }
    }

    public record Result(SemanticStatus semanticStatus, FirstVersionStatus firstVersionStatus,
                         List<Word> normalizedWords, List<Word> effects, MainDelivery mainDelivery,
                         boolean deliveryWasExplicit, List<Word> shapes, List<Word> timing,
                         List<Word> modifiers, Map<String, Integer> effectStages, Set<String> rampEffects,
                         Template template, int candidateWordCount, List<Diagnostic> diagnostics,
                         TargetMode target) {
        public Result {
            normalizedWords = List.copyOf(normalizedWords); effects = List.copyOf(effects);
            shapes = List.copyOf(shapes); timing = List.copyOf(timing); modifiers = List.copyOf(modifiers);
            effectStages = Map.copyOf(effectStages); rampEffects = Set.copyOf(rampEffects);
            diagnostics = List.copyOf(diagnostics);
            Objects.requireNonNull(target, "target");
        }
        /** 你: executors keep only the first object their delivery already ranks first. */
        public boolean single() { return target == TargetMode.YOU; }
        /** Frontend count only: the typed plan must still reject modifiers made ineffective by
         * part parameters or hard caps. Zero means normalization is incomplete or rejected.
         */
        public int effectiveWordCount() {
            return semanticStatus == SemanticStatus.NORMALIZED && firstVersionStatus != FirstVersionStatus.REJECTED_BY_DESIGN
                    ? candidateWordCount : 0;
        }
        public ExecutionStatus executionStatus() { return ExecutionStatus.NOT_CONNECTED; }
        public boolean executable() { return false; }
    }

    // 分组与投送支持统一取自词表 Traits，不在此另抄一份。
    private static final Set<String> GEOMETRY = ReworkWordCatalog.labels(ReworkWordCatalog.Role.GEOMETRY);
    private static final Set<String> SPECIAL_SPATIAL = ReworkWordCatalog.labels(ReworkWordCatalog.Role.SPECIAL_SPATIAL);
    private static final Set<String> MAIN_SCHEDULERS = ReworkWordCatalog.labels(ReworkWordCatalog.Role.MAIN_SCHEDULER);
    private static final Set<String> RAMP_HP = ReworkWordCatalog.labels(ReworkWordCatalog.Role.RAMP_HP);
    private static final Set<String> AREAS = ReworkWordCatalog.labels(ReworkWordCatalog.Role.AREA);
    private static final Map<String, Set<String>> DELIVERY_SUPPORT = deliverySupport();
    private ReworkSpellNormalizer() {}

    public static Result normalize(List<String> tokens) {
        if (tokens == null || tokens.size() > MAX_INPUT_TOKENS)
            return invalidInput("词组为空或条目过多。", "最多输入64个待归一条目；归一后最多八个有效词。");
        return normalize(new Request(tokens));
    }

    /** Accepts compact Chinese words or tokens separated by plus signs/whitespace.
     * Namespaced IDs must be passed whole, and legacy pinyin IDs are intentionally not aliases.
     */
    public static Result normalizeText(String text) {
        if (text == null || text.length() > MAX_TEXT_CHARACTERS)
            return invalidInput("词组为空或文字过长。", "请使用不超过4096字符的词组。");
        String cleaned = text.strip();
        if (cleaned.isEmpty()) return normalize(List.of());
        List<String> tokens;
        if (cleaned.matches("[\\p{IsHan}]+"))
            tokens = cleaned.codePoints().mapToObj(cp -> new String(Character.toChars(cp))).toList();
        else tokens = List.of(cleaned.split("[+\\s]+"));
        if (tokens.size() > MAX_INPUT_TOKENS)
            return invalidInput("词组条目过多。", "请先删除重复书写，最多输入64个待归一条目。");
        return normalize(tokens);
    }

    public static Result normalize(Request request) {
        Objects.requireNonNull(request, "request");
        List<Diagnostic> out = new ArrayList<>();
        Map<String, Word> words = new LinkedHashMap<>();
        for (String token : request.tokens()) {
            if (token == null || token.isBlank() || token.length() > MAX_TOKEN_CHARACTERS) {
                error(out, Kind.INVALID_INPUT, List.of(), "存在空词或过长的词ID。", "删除空条目，并使用目录中的中文单字或完整词ID。");
                continue;
            }
            Word word = identify(token.strip());
            if (word == null) {
                error(out, Kind.INVALID_INPUT, List.of(token), "不认识这个词。", "从当前66词目录选择；旧词不能直接当作新词施放。");
                continue;
            }
            if (words.putIfAbsent(word.label(), word) != null)
                info(out, Kind.SYNONYM, List.of(word.label()), "同一个词重复书写，已合并。", "保留一次即可，不增加消耗或成长。");
        }
        // v3_3 指向词 (2026-11-27): at most one, and kept out of the plan words, so it never buys growth, ink or price.
        List<Word> targetWords = category(words, Category.TARGET);
        if (targetWords.size() > 1)
            error(out, Kind.HARD_CONFLICT, labels(targetWords), "一句最多写一个指向词。", "在我、你、他中保留一个。");
        TargetMode target = targetWords.size() == 1 ? targetMode(targetWords.get(0)) : TargetMode.DEFAULT;
        for (Word w : targetWords) words.remove(w.label());
        List<Word> effects = category(words, Category.EFFECT);
        if (effects.isEmpty()) error(out, Kind.MISSING_CONDITION, List.of(), "还没有决定命中后做什么。", "加入击、愈或其他效果词。");
        if (effects.size() > 2) error(out, Kind.HARD_CONFLICT, labels(effects), "一枚核心最多容纳两项主要效果。", "删至两项效果，或分成多次施法。");

        List<Word> deliveries = category(words, Category.DELIVERY);
        boolean explicitDelivery = !deliveries.isEmpty();
        if (deliveries.size() > 1)
            error(out, Kind.HARD_CONFLICT, labels(deliveries), "一次法术只能选择一种送法。", "保留一个主投送；弹体落地展开范围可用投＋效果＋域。");
        MainDelivery delivery = deliveries.size() == 1 ? MainDelivery.require(deliveries.get(0).label()) : MainDelivery.NONE;
        Set<String> effectLabels = new LinkedHashSet<>(labels(effects));
        Template template = detectTemplate(effectLabels, words.keySet(), delivery);
        if (delivery.isEmpty() && deliveries.isEmpty() && effects.size() == 1) delivery = MainDelivery.require(effects.get(0).defaultDelivery());
        if (template == Template.SHIFT_DECOY) delivery = MainDelivery.SHIFT_DECOY;
        if (target != TargetMode.DEFAULT && template != Template.NONE)
            unsupported(out, List.of(targetLabel(target)), "内置模板的对象已经固定，不能再写指向词。", "删除指向词，或拆开施放。");
        else if (target == TargetMode.SELF) {
            if (explicitDelivery)
                error(out, Kind.HARD_CONFLICT, concat(List.of(targetLabel(target)), labels(deliveries)), "我只作用于施法者自己，不需要送法。", "删除送法词，或改用你/他。");
            List<Word> shapes = category(words, Category.SHAPE);
            if (!shapes.isEmpty())
                error(out, Kind.HARD_CONFLICT, concat(List.of(targetLabel(target)), labels(shapes)), "我没有覆盖范围，不能再写形态词。", "删除形态词，或改用你/他。");
            // 感's own default is already a pulse on the caster; every other effect settles on the caster via 自身.
            if (delivery != MainDelivery.SELF_PULSE) delivery = MainDelivery.SELF;
        } else if (target != TargetMode.DEFAULT) {
            if (delivery == MainDelivery.SELF || delivery == MainDelivery.SELF_PULSE)
                error(out, Kind.MISSING_CONDITION, List.of(targetLabel(target)), "你/他要靠送法选对象，当前送法是自身。", "加入投、挥、流、绕、置或附，或改用我。");
            else if (delivery == MainDelivery.FRONT)
                unsupported(out, List.of(targetLabel(target), delivery.label()), "前方定向不选择对象，指向词没有作用。", "删除指向词。");
            for (Word effect : effects)
                if (effect.key() == WordKey.SCREEN || effect.key() == WordKey.DECOY)
                    unsupported(out, List.of(targetLabel(target), effect.label()), "该效果不选择对象，指向词没有作用。", "删除指向词。");
            if (target == TargetMode.YOU) {
                for (String spread : List.of(WordKey.SCATTER.label(), WordKey.FORK.label(), WordKey.CHAIN.label(), WordKey.PIERCE.label()))
                    if (words.containsKey(spread))
                        unsupported(out, List.of(targetLabel(target), spread), "你只结算第一个命中对象，多载体或多跳没有意义。", "删除你，或删除该词。");
                if (delivery == MainDelivery.ORBIT)
                    unsupported(out, List.of(targetLabel(target), delivery.label()), "绕有多个环绕载体，没有唯一的第一命中。", "改用投、挥或附，或删除你。");
            }
        }
        if (effects.size() == 2 && template == Template.NONE && deliveries.isEmpty() && target != TargetMode.SELF)
            missing(out, effectLabels, "两项效果不能各自暗用不同的缺省送法。", "明确写出一个主投送，并为每项效果绑定执行阶段。");

        // Explicit defaults are still remembered for mixed-core syntax, but do not buy growth.
        if (deliveries.size() == 1 && !effects.isEmpty()
                && effects.stream().allMatch(effect -> effect.defaultDelivery().equals(deliveries.get(0).label()))) {
            words.remove(deliveries.get(0).label());
            info(out, Kind.SYNONYM, labels(deliveries), "显式写出了已有的缺省送法，已合并。", "省略该投送词也会执行同样行为，不多计一个词。");
        }
        // Only the lone default volume is synonymous. Removing it beside another explicit
        // footprint would hide a geometry conflict before the checks below can see it.
        boolean otherExplicitFootprint = words.keySet().stream()
                .anyMatch(label -> (GEOMETRY.contains(label) && !label.equals(WordKey.VOLUME.label())) || SPECIAL_SPATIAL.contains(label));
        if (effectLabels.equals(Set.of(WordKey.BLAST.label())) && !otherExplicitFootprint && words.remove(WordKey.VOLUME.label()) != null)
            info(out, Kind.SYNONYM, List.of(WordKey.BLAST.label(), WordKey.VOLUME.label()), "爆本来就有基础球形范围，域已合并。", "要扩大爆炸请使用扩；不额外计域的费用或成长。");
        if (words.containsKey(WordKey.SCATTER.label()) && words.remove(WordKey.FORK.label()) != null)
            info(out, Kind.SYNONYM, List.of(WordKey.SCATTER.label(), WordKey.FORK.label()), "默认参数下二者都是同一组三支，已保留散。", "不会变成九支，也不多算成长。");

        Map<String, Integer> stageBindings = normalizeStages(request.effectStages(), effectLabels, out);
        if (effects.size() == 1 && stageBindings.isEmpty()) stageBindings.put(effects.get(0).id(), 0);
        if (effects.size() == 2 && template == Template.NONE && stageBindings.size() != 2)
            missing(out, effectLabels, "两项效果还没有完整绑定执行阶段。", "为两项效果显式选择第0或第1阶段；书写顺序不表示先后。");
        if (template != Template.NONE && !request.effectStages().isEmpty())
            error(out, Kind.STAGE_CONFLICT, labels(effects), "内置模板的时序已经确定，不能另加阶段覆盖它。", "删除自定义阶段，或拆开施放。");
        if (stageBindings.containsValue(1) && !stageBindings.containsValue(0))
            error(out, Kind.STAGE_CONFLICT, labels(effects), "只有第1阶段，缺少它之前的第0阶段。", "改为第0阶段，或明确第0阶段的效果。");

        Set<String> present = words.keySet();
        conflict(out, present, WordKey.EXPAND.label(), WordKey.FOCUS.label(), "一个扩大，一个缩小，不能互相抵消刷词数。");
        conflict(out, present, WordKey.HASTE.label(), WordKey.LINGER.label(), "一个加速，一个减速，请选择一种。");
        conflict(out, present, WordKey.QUICK.label(), WordKey.CHARGE.label(), "急起手和额外蓄力只能选择一种。");
        List<String> geometry = present.stream().filter(GEOMETRY::contains).sorted().toList();
        if (geometry.size() > 1)
            error(out, Kind.HARD_CONFLICT, geometry, "同一作用位置只能选择一种几何轮廓。", "保留一种形态；本入口没有隐含的跨阶段形态绑定。");
        List<String> special = present.stream().filter(SPECIAL_SPATIAL::contains).sorted().toList();
        if (special.size() > 1) unsupported(out, special, "首版只支持一种主传播或锚点生成方式。", "在旋、涛、坠、升、雨中保留一种。");
        if (!special.isEmpty() && !geometry.isEmpty())
            unsupported(out, concat(special, geometry), "这种特殊形态已有自己的空间轮廓。", "删除额外几何，避免同一阶段暗建第二个区域。");
        if (present.contains(WordKey.CHAIN.label()) && (!geometry.isEmpty() || !special.isEmpty()))
            unsupported(out, List.of(WordKey.CHAIN.label()), "链的每次跳转不能再展开新区域或锚点。", "保留链，或改用一种区域形态。");
        unsupportedPair(out, present, WordKey.CHAIN.label(), WordKey.SCATTER.label()); unsupportedPair(out, present, WordKey.CHAIN.label(), WordKey.FORK.label());
        unsupportedPair(out, present, WordKey.PIERCE.label(), WordKey.RETURN.label()); unsupportedPair(out, present, WordKey.RETURN.label(), WordKey.BOUNCE.label());
        List<String> schedules = present.stream().filter(MAIN_SCHEDULERS::contains).sorted().toList();
        if (schedules.size() > 1)
            unsupported(out, schedules, "首版不能自动嵌套两个主调度。", "在延、续、触、回、连中保留一个；渐和瞬不属于这个互斥组。");
        if (present.contains(WordKey.BURST.label()) && (present.contains(WordKey.RAIN.label()) || present.contains(WordKey.VORTEX.label())))
            unsupported(out, List.of(WordKey.BURST.label()), "这两种多发生成方式尚未合并。", "删除连，使用形态自身的脉冲表。");
        if (effectLabels.contains(WordKey.BLAST.label()) && present.stream().anyMatch(Set.of(WordKey.VORTEX.label(), WordKey.WAVE.label(), WordKey.RISE.label(), WordKey.RAIN.label())::contains))
            unsupported(out, List.of(WordKey.BLAST.label()), "首版爆是一次爆发，不支持这种持续轰炸形态。", "删除该形态；坠落后爆炸可以使用坠。");
        if (present.contains(WordKey.ECHO.label()) && !effects.isEmpty()
                && (!effectLabels.equals(Set.of(WordKey.BLAST.label())) || !Set.of(MainDelivery.PROJECT, MainDelivery.PLACE).contains(delivery)))
            unsupported(out, List.of(WordKey.ECHO.label()), "回响首版只支持投爆或置爆。", "让真实落点上的两次爆发分担同一份总额。");
        if (present.contains(WordKey.CHAIN.label()) && !effects.isEmpty()
                && (delivery != MainDelivery.PROJECT || effects.size() != 1
                || !Set.of(WordKey.STRIKE.label(), WordKey.HEAL.label()).contains(effects.get(0).label())))
            unsupported(out, List.of(WordKey.CHAIN.label()), "链首版只支持投击或投愈。", "让每一跳分别重验目标并分担同一份总额。");
        if (present.contains(WordKey.BURST.label()) && !effects.isEmpty()
                && (delivery != MainDelivery.PROJECT || effects.size() != 1
                || !Set.of(WordKey.STRIKE.label(), WordKey.HEAL.label(), WordKey.SIPHON.label()).contains(effects.get(0).label())))
            unsupported(out, List.of(WordKey.BURST.label()), "连发首版只支持投击、投愈或投汲。", "将已付载荷分给三次投送。");
        for (WordKey word : List.of(WordKey.PIERCE, WordKey.RETURN, WordKey.BURST))
            unsupportedPair(out, present, WordKey.CHAIN.label(), word.label());

        checkDeliverySupport(effects, delivery, template, out);
        if (present.contains(WordKey.VORTEX.label()) && !Set.of(MainDelivery.PLACE, MainDelivery.ATTACH).contains(delivery))
            unsupported(out, List.of(WordKey.VORTEX.label()), "旋需要固定或附着的场域锚点。", "明确使用置或附。");
        if (present.stream().anyMatch(Set.of(WordKey.WAVE.label(), WordKey.FALL.label(), WordKey.RISE.label(), WordKey.RAIN.label())::contains) && delivery != MainDelivery.PLACE)
            unsupported(out, special, "这种形态首版需要合法的布置锚点。", "明确使用置，并在施法时检查支撑面与净空。");

        if (present.contains(WordKey.STEADY.label()) && delivery != MainDelivery.CHANNEL && !present.contains(WordKey.CHARGE.label()))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.STEADY.label()), "这次没有引导或蓄力扰动可稳定。", "删除稳，或改用流/蓄。");
        if ((present.contains(WordKey.HASTE.label()) || present.contains(WordKey.LINGER.label())) && delivery != MainDelivery.PROJECT && !present.contains(WordKey.WAVE.label()))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.HASTE.label(), WordKey.LINGER.label()), "这次没有可调整速度的弹体或涛。", "删除速度修饰，或选投/涛。");
        if (present.contains(WordKey.REACH.label()) && !Set.of(MainDelivery.PROJECT, MainDelivery.CHANNEL, MainDelivery.ATTACH, MainDelivery.PLACE).contains(delivery))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.REACH.label()), "当前送法没有远能够增加的递送距离。", "删除远，或改用投、流、附、置。");
        if (present.contains(WordKey.WEIGHT.label()) && !Set.of(MainDelivery.PROJECT, MainDelivery.SWEEP).contains(delivery))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.WEIGHT.label()), "重首版只调整投或挥。", "删除重，或改用投/挥。");
        if (present.contains(WordKey.BREACH.label()) && effectLabels.stream().noneMatch(Set.of(WordKey.STRIKE.label(), WordKey.BLAST.label(), WordKey.ERODE.label(), WordKey.SIPHON.label())::contains))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.BREACH.label()), "当前没有破能够调整的伤害载荷。", "删除破；治疗、护盾和位移不会因为破而产生伤害。");
        if (present.contains(WordKey.BREACH.label()) && !effects.isEmpty()
                && delivery != MainDelivery.PROJECT
                && !(delivery == MainDelivery.CHANNEL && effectLabels.equals(Set.of(WordKey.STRIKE.label()))))
            unsupported(out, List.of(WordKey.BREACH.label()), "破首版适用于投送伤害或流击。", "改用支持的伤害载体。");
        if (present.contains(WordKey.RESTRAIN.label()) && !effects.isEmpty()
                && delivery != MainDelivery.PROJECT && delivery != MainDelivery.CHANNEL)
            unsupported(out, List.of(WordKey.RESTRAIN.label()), "敛首版适用于投送和流。", "选择可以调整惊动范围的外射载体。");
        if ((present.contains(WordKey.EXPAND.label()) || present.contains(WordKey.FOCUS.label())) && present.stream().noneMatch(AREAS::contains))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.EXPAND.label(), WordKey.FOCUS.label()), "基础单点没有可以扩大或缩小的作用区域。", "加入合法区域形态，或删除范围修饰。");
        for (String flight : List.of(WordKey.PIERCE.label(), WordKey.RETURN.label(), WordKey.BOUNCE.label(), WordKey.GUIDE.label()))
            if (present.contains(flight) && delivery != MainDelivery.PROJECT)
                unsupported(out, List.of(flight), "这个词修改飞行弹体，当前送法不是投。", "删除该词，或选择支持的投送组合。");
        if (present.contains(WordKey.CHARGE.label()) && !effects.isEmpty() && delivery != MainDelivery.PROJECT)
            unsupported(out, List.of(WordKey.CHARGE.label()), "额外蓄力首版使用投送弹体。", "改用投送，或删除蓄。");
        if (present.contains(WordKey.GUIDE.label()))
            info(out, Kind.MISSING_CONDITION, List.of(WordKey.GUIDE.label()), "施法时还需合法选中目标或获授权印记。", "目标失效时重新瞄准；没有目标不代表核心损坏。");
        if (present.contains(WordKey.SUSTAIN.label()) && delivery != MainDelivery.CHANNEL && effects.stream().noneMatch(effect -> effect.durationTicks() > 0)
                && present.stream().noneMatch(Set.of(WordKey.VORTEX.label(), WordKey.WAVE.label(), WordKey.RAIN.label(), WordKey.ORBIT.label())::contains) && delivery != MainDelivery.ORBIT)
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.SUSTAIN.label()), "当前没有可以延长的状态或有限窗口。", "删除续，或选择有实际寿命的效果/脉冲形态。");

        Set<String> rampBindings = normalizeRamp(request.rampEffects(), effectLabels, present.contains(WordKey.RAMP.label()), effects.size(), out);
        if (present.contains(WordKey.RAMP.label()) && plannedBasePulses(present, effectLabels, delivery) < 3)
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.RAMP.label()), "整个计划不足三次脉冲，没有后续可渐强。", "加入合法连发/流/脉冲形态，或删除渐。");
        if (present.contains(WordKey.TRIGGER.label()) && template != Template.DECOY_HIT_BLAST && template != Template.MARK_HIT_BLAST
                && (delivery != MainDelivery.PLACE || present.stream().noneMatch(AREAS::contains)))
            error(out, Kind.MISSING_CONDITION, List.of(WordKey.TRIGGER.label()), "普通进入陷阱需要置和明确的作用区域。", "使用置＋区域＋效果＋触，或选择已定义的印记/诱饵受击模板。");
        if (effectLabels.contains(WordKey.CONCEAL.label()) && effectLabels.contains(WordKey.STRIKE.label()))
            unsupported(out, List.of(WordKey.CONCEAL.label(), WordKey.STRIKE.label()), "这两项不会自动先隐身再攻击。", "首版请分开施放，不用词的排列隐藏先后。");
        if (effectLabels.contains(WordKey.WEAKEN.label()) && present.contains(WordKey.BREACH.label()))
            info(out, Kind.TRADEOFF, List.of(WordKey.WEAKEN.label(), WordKey.BREACH.label()), "两项合计仍不能忽略超过原护甲50%。", "实际护甲处理与跨施法者封顶由执行器验证。");

        List<Word> normalized = sorted(words.values());
        int count = normalized.size();
        if (count > 8) error(out, Kind.HARD_CONFLICT, labels(normalized), "归一后超过八个有效词。", "删去部分真实能力；重复字和缺省已不占词数。");
        if (count > 4 && normalized.stream().noneMatch(word -> word.category() == Category.TIMING || word.category() == Category.MODIFIER))
            error(out, Kind.MISSING_CONDITION, labels(normalized), "超过四词的组合缺少实际生效的稳定锚。", "加入有实际作用的时序/修饰，或缩短组合。");
        boolean invalid = out.stream().anyMatch(Diagnostic::blocksNormalization);
        boolean incomplete = out.stream().anyMatch(Diagnostic::needsSemanticBinding);
        SemanticStatus status = invalid ? SemanticStatus.INVALID : incomplete ? SemanticStatus.INCOMPLETE : SemanticStatus.NORMALIZED;
        FirstVersionStatus first = out.stream().anyMatch(d -> d.kind() == Kind.FIRST_VERSION_UNSUPPORTED)
                ? FirstVersionStatus.REJECTED_BY_DESIGN : FirstVersionStatus.REQUIRES_TYPED_EXECUTOR_REVIEW;
        info(out, Kind.MISSING_CONDITION, List.of(), "词组归一结果还不是可执行施法计划。", "仍需目标/对象绑定、解锁、部件实效、节点预算、费用、冷却和新执行器验证；不得送入旧执行器。");
        return new Result(status, first, normalized, sorted(effects), delivery, explicitDelivery,
                categorySorted(normalized, Category.SHAPE), categorySorted(normalized, Category.TIMING), categorySorted(normalized, Category.MODIFIER),
                stageBindings, rampBindings, template, count, out, target);
    }

    private static int plannedBasePulses(Set<String> words, Set<String> effects, MainDelivery delivery) {
        if (delivery == MainDelivery.CHANNEL) return 6;
        if (words.contains(WordKey.RAIN.label())) return 6;
        if (words.contains(WordKey.VORTEX.label()) || effects.contains(WordKey.ERODE.label())) return 4;
        if (words.contains(WordKey.BURST.label())) return 3;
        if (words.contains(WordKey.ECHO.label())) return 2;
        return 1;
    }

    private static Set<String> normalizeRamp(Set<String> inputs, Set<String> effects, boolean hasRamp,
                                              int effectCount, List<Diagnostic> out) {
        Set<String> bound = new LinkedHashSet<>();
        for (String input : inputs) {
            Word word = identifyBounded(input);
            if (!hasRamp || word == null || !effects.contains(word.label()) || !RAMP_HP.contains(word.label()))
                error(out, Kind.HARD_CONFLICT, List.of(), "渐的绑定不是本核支持的HP效果。", "只绑定击、蚀、愈、汲中的实际效果，并保留渐。");
            else bound.add(word.id());
        }
        if (hasRamp && effectCount == 1 && bound.isEmpty()) {
            String effect = effects.iterator().next();
            if (RAMP_HP.contains(effect)) bound.add(ReworkWordCatalog.byLabel(effect).id());
            else error(out, Kind.HARD_CONFLICT, List.of(WordKey.RAMP.label(), effect), "渐首版只支持分期HP载荷。", "删除渐，或改为击、蚀、愈、汲。");
        }
        if (hasRamp && effectCount > 1 && bound.isEmpty())
            missing(out, effects, "混合核心必须明确渐影响哪项HP效果。", "把渐显式绑定到击、蚀、愈或汲，不给其他分量加权。");
        return bound;
    }

    private static Map<String, Integer> normalizeStages(Map<String, Integer> inputs, Set<String> effects, List<Diagnostic> out) {
        Map<String, Integer> bound = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : inputs.entrySet()) {
            Word word = identifyBounded(entry.getKey());
            Integer stage = entry.getValue();
            if (word == null || !effects.contains(word.label()) || stage == null || stage < 0 || stage > 1) {
                error(out, Kind.STAGE_CONFLICT, List.of(), "阶段绑定包含未知效果或超过两个阶段。", "只给本核效果绑定第0或第1阶段。");
            } else if (bound.putIfAbsent(word.id(), stage) != null) {
                error(out, Kind.STAGE_CONFLICT, List.of(word.label()), "同一效果存在重复的阶段绑定。", "中文和词ID指的是同一项，请只保留一个绑定。");
            }
        }
        return bound;
    }

    private static Template detectTemplate(Set<String> effects, Set<String> words, MainDelivery delivery) {
        if (effects.equals(Set.of(WordKey.SHIFT.label(), WordKey.DECOY.label())) && delivery.isEmpty()) return Template.SHIFT_DECOY;
        if (effects.equals(Set.of(WordKey.DECOY.label(), WordKey.BLAST.label())) && words.contains(WordKey.TRIGGER.label()) && delivery == MainDelivery.PLACE) return Template.DECOY_HIT_BLAST;
        if (effects.equals(Set.of(WordKey.MARK.label(), WordKey.BLAST.label())) && words.contains(WordKey.TRIGGER.label()) && delivery == MainDelivery.ATTACH) return Template.MARK_HIT_BLAST;
        return Template.NONE;
    }

    private static void checkDeliverySupport(List<Word> effects, MainDelivery delivery, Template template, List<Diagnostic> out) {
        if (delivery.isEmpty() || template != Template.NONE) return;
        // Catalog distinguishes 感's self pulse description; support table calls it 自身.
        String supportDelivery = (delivery == MainDelivery.SELF_PULSE ? MainDelivery.SELF : delivery).label();
        for (Word effect : effects)
            if (!DELIVERY_SUPPORT.getOrDefault(effect.label(), Set.of()).contains(supportDelivery))
                unsupported(out, List.of(effect.label(), delivery.label()), "首版没有定义这个效果的该种送法。", "为该效果选择支持矩阵中的送法，或分开施放。");
    }

    private static Map<String, Set<String>> deliverySupport() {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        for (Word word : ReworkWordCatalog.all())
            if (word.effect()) map.put(word.label(), word.traits().deliveries());
        return Map.copyOf(map);
    }
    private static TargetMode targetMode(Word word) {
        return switch (word.key()) {
            case SELF -> TargetMode.SELF; case YOU -> TargetMode.YOU; case OTHER -> TargetMode.OTHER;
            default -> throw new IllegalStateException("not a target word " + word.id());
        };
    }
    private static String targetLabel(TargetMode mode) {
        return switch (mode) {
            case SELF -> WordKey.SELF.label(); case YOU -> WordKey.YOU.label(); case OTHER -> WordKey.OTHER.label(); case DEFAULT -> "";
        };
    }
    private static Word identify(String token) {
        Word word = ReworkWordCatalog.byId(token);
        return word == null ? ReworkWordCatalog.byLabel(token) : word;
    }
    private static Word identifyBounded(String token) {
        return token == null || token.length() > MAX_TOKEN_CHARACTERS ? null : identify(token.strip());
    }
    private static List<Word> category(Map<String, Word> words, Category category) {
        return words.values().stream().filter(word -> word.category() == category).toList();
    }
    private static List<Word> categorySorted(List<Word> words, Category category) {
        return words.stream().filter(word -> word.category() == category).toList();
    }
    private static List<Word> sorted(java.util.Collection<Word> words) {
        return words.stream().sorted(Comparator.comparing(Word::id)).toList();
    }
    private static List<String> labels(List<Word> words) { return words.stream().map(Word::label).toList(); }
    private static List<String> concat(List<String> a, List<String> b) {
        List<String> result = new ArrayList<>(a); result.addAll(b); return result;
    }
    private static void conflict(List<Diagnostic> out, Set<String> words, String a, String b, String reason) {
        if (words.contains(a) && words.contains(b)) error(out, Kind.HARD_CONFLICT, List.of(a, b), reason, "删除其中一个修饰。");
    }
    private static void unsupportedPair(List<Diagnostic> out, Set<String> words, String a, String b) {
        if (words.contains(a) && words.contains(b)) unsupported(out, List.of(a, b), "首版不能组合这两种传播方式。", "先选择其中一种。");
    }
    private static void error(List<Diagnostic> out, Kind kind, List<String> words, String reason, String suggestion) {
        out.add(new Diagnostic(kind, words, reason, suggestion, true, false));
    }
    private static void missing(List<Diagnostic> out, Set<String> words, String reason, String suggestion) {
        out.add(new Diagnostic(Kind.MISSING_CONDITION, words.stream().sorted().toList(), reason, suggestion, false, true));
    }
    private static void unsupported(List<Diagnostic> out, List<String> words, String reason, String suggestion) {
        out.add(new Diagnostic(Kind.FIRST_VERSION_UNSUPPORTED, words, reason, suggestion, false, false));
    }
    private static void info(List<Diagnostic> out, Kind kind, List<String> words, String reason, String suggestion) {
        out.add(new Diagnostic(kind, words, reason, suggestion, false, false));
    }
    private static Result invalidInput(String reason, String suggestion) {
        return new Result(SemanticStatus.INVALID, FirstVersionStatus.REQUIRES_TYPED_EXECUTOR_REVIEW,
                List.of(), List.of(), MainDelivery.NONE, false, List.of(), List.of(), List.of(), Map.of(), Set.of(), Template.NONE, 0,
                List.of(new Diagnostic(Kind.INVALID_INPUT, List.of(), reason, suggestion, true, false)), TargetMode.DEFAULT);
    }
}
