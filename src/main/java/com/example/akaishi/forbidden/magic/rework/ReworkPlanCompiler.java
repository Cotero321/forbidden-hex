package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkSchedule.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.PlanCapability;

/** The normalized syntax, exact parts, units, single schedules and price share one frozen plan.
 * This compiler never authorizes a cast or calls the legacy spell executor.
 */
public final class ReworkPlanCompiler {
    public record Request(ReworkSpellNormalizer.Request syntax, ReworkWandProfile wand, String sourceId,
            Map<String,String> wordInks, Map<String,Integer> targetCapacities, int channelPackages,
            int chargedTicks, ExactValue sanityFraction, boolean thirdSubmission,
            Set<PlanCapability> selectedVariants) {
        public Request {
            Objects.requireNonNull(syntax);Objects.requireNonNull(wand);Objects.requireNonNull(wordInks);
            Objects.requireNonNull(targetCapacities);Objects.requireNonNull(sanityFraction);Objects.requireNonNull(selectedVariants);
            if(wordInks.size()>8||targetCapacities.size()>2||selectedVariants.size()>1)
                throw bad("编译输入条目过多。");
            if(channelPackages<0||channelPackages>6||chargedTicks<0||chargedTicks>30
                    ||!bounded(sanityFraction)||sanityFraction.signum()<0||sanityFraction.compareTo(ExactValue.ONE)>0)
                throw bad("引导、蓄力或理智比例参数越界。");
            ReworkWandProfile.Source.require(sourceId);
            wordInks=Map.copyOf(wordInks);targetCapacities=Map.copyOf(targetCapacities);selectedVariants=Set.copyOf(selectedVariants);
        }
    }
    private ReworkPlanCompiler() {}

    public static ReworkCompiledPlan compile(Request request) {
        return compile(request, Equipment.NONE);
    }

    record Equipment(ExactValue power, ExactValue attackPower, ExactValue windup, ExactValue cooldown, ExactValue cost) {
        static final Equipment NONE = new Equipment(ExactValue.ONE, ExactValue.ONE, ExactValue.ONE, ExactValue.ONE, ExactValue.ONE);
    }

    static ReworkCompiledPlan compile(Request request, Equipment equipment) {
        Objects.requireNonNull(request);
        var syntax=ReworkSpellNormalizer.normalize(request.syntax());
        if(syntax.semanticStatus()!=ReworkSpellNormalizer.SemanticStatus.NORMALIZED
                ||syntax.firstVersionStatus()==ReworkSpellNormalizer.FirstVersionStatus.REJECTED_BY_DESIGN)
            throw bad(syntax.diagnostics().stream().filter(d->d.blocksNormalization()||d.needsSemanticBinding()
                    ||d.kind()==ReworkSpellNormalizer.Kind.FIRST_VERSION_UNSUPPORTED).map(ReworkSpellNormalizer.Diagnostic::reason)
                    .findFirst().orElse("词组尚未完成绑定。"));
        if(syntax.template()==ReworkSpellNormalizer.Template.SHIFT_DECOY)
            throw bad("该模板还需要原子对象和宿主绑定计划；不能按普通两效果自动执行。");
        boolean triggerTemplate=syntax.template()==ReworkSpellNormalizer.Template.DECOY_HIT_BLAST
                ||syntax.template()==ReworkSpellNormalizer.Template.MARK_HIT_BLAST;
        Set<String> ids=new HashSet<>(),words=new HashSet<>(),effectIds=new HashSet<>();
        syntax.normalizedWords().forEach(w->{ids.add(w.id());words.add(w.label());});
        syntax.effects().forEach(w->effectIds.add(w.id()));
        if(!request.wordInks().keySet().equals(ids))throw bad("每个实际生效词都必须绑定合法墨水；删除已归一词的多余墨条目。");
        if(!effectIds.containsAll(request.targetCapacities().keySet()))throw bad("目标容量包含本核以外的效果。");
        for(var ink:request.wordInks().values())ReworkPartCatalog.requireInk(ink);
        boolean flow=syntax.mainDelivery() == MainDelivery.CHANNEL,sustain=words.contains(WordKey.SUSTAIN.label()),quick=words.contains(WordKey.QUICK.label());
        if(!flow&&request.channelPackages()!=0)throw bad("非流法术不能提供分包数。");
        if(!words.contains(WordKey.CHARGE.label())&&request.chargedTicks()!=0)throw bad("没有蓄词，不能额外购买蓄力倍率。");
        int packages=flow?(request.channelPackages()==0?(sustain?6:3):request.channelPackages()):1;
        if(flow&&!sustain&&packages>3)throw bad("没有续，流最多三个20tick包。");
        if(flow&&sustain&&packages<=3)throw bad("续没有延长引导，请删除该词或增加已配置窗口。");
        ExactValue q=words.contains(WordKey.CHARGE.label())?ExactValue.ONE.add(v(".35").multiply(request.chargedTicks()).divide(30)):ExactValue.ONE;
        ExactValue qOutput=quick?q.multiply(v(".90")):q;
        ExactValue growth=SpellReworkMath.growth(syntax.effectiveWordCount());
        List<ReworkCompiledPlan.Effect> effects=new ArrayList<>();
        List<ReworkPriceQuote.EffectCost> effectCosts=new ArrayList<>();
        List<ReworkWandProfile.InkCooldownWeight> inkWeights=new ArrayList<>();
        List<String> requirements=new ArrayList<>(List.of("服务端核验玩家、原杖实例、已学词和源墨、权限、目标、碰撞及资源。",
                "付款后按同一包账本分配；最多八个唯一目标，原始预算不能按分支复制。",
                "状态、反击和触发使用有限一次票；本计划不是施法授权或已付款证明。"));
        ExactValue cdCandidate=ExactValue.ZERO;
        int minimumCooldown=0;boolean sustainEffective=false;
        for(var effect:syntax.effects()) {
            String ink=request.wordInks().get(effect.id());
            var context=request.wand().effect(effect.id(),request.sourceId(),ink,request.thirdSubmission());
            var spatial=ReworkSpatialPlan.freeze(syntax,effect,request.wand(),context,
                    request.targetCapacities().getOrDefault(effect.id(),0),request.selectedVariants());
            boolean field=words.contains(WordKey.VORTEX.label())||words.contains(WordKey.RAIN.label())||words.contains(WordKey.WAVE.label());
            if(field&&!Set.of(WordKey.STRIKE.label(),WordKey.ERODE.label(),WordKey.HEAL.label(),WordKey.SIPHON.label(),WordKey.BIND.label()).contains(effect.label()))
                throw bad("该效果尚无此脉冲场的独立执行合同，请改用普通状态或其他效果。");
            if(effect.label().equals(WordKey.ERODE.label())&&(words.contains(WordKey.BURST.label())||words.contains(WordKey.ECHO.label())))
                throw bad("蚀的连发或回响尚无嵌套命中锚合同，不能重复展开整份侵蚀。");
            int fieldWindow=words.contains(WordKey.VORTEX.label())||words.contains(WordKey.WAVE.label())?40:words.contains(WordKey.RAIN.label())?60:0;
            ExactValue resonance=Set.of("san","life","dark").contains(request.sourceId())
                    &&Set.of(WordKey.STRIKE.label(),WordKey.BLAST.label(),WordKey.ERODE.label(),WordKey.SIPHON.label()).contains(effect.label())
                    ?ExactValue.ONE.add(v(".08").multiply(ExactValue.ONE.subtract(request.sanityFraction()))):ExactValue.ONE;
            ExactValue factor=growth.multiply(context.outputFactorBeforeGrowthAndCharge()).multiply(qOutput).multiply(resonance)
                    .multiply(effect.axis() == ReworkWordCatalog.Axis.ATTACK ? equipment.attackPower() : equipment.power());
            var mode=flow?ReworkEffectPlan.Mode.FLOW:field?ReworkEffectPlan.Mode.PREPAID_FIELD:ReworkEffectPlan.Mode.NORMAL;
            var output=ReworkEffectPlan.compile(new ReworkEffectPlan.Request(effect,factor,sustain,mode,
                    spatial.targetCapacity(),flow?packages*20:fieldWindow,packages));
            sustainEffective|=output.sustainEffective();
            Topology topology;int window;Anchor anchor=syntax.mainDelivery() == MainDelivery.PROJECT||words.contains(WordKey.FALL.label())?Anchor.FIRST_CONTACT:Anchor.CAST_COMMIT;
            if(flow){topology=Topology.CHANNEL;window=packages*20;anchor=Anchor.CAST_COMMIT;}
            else if(words.contains(WordKey.VORTEX.label())){topology=Topology.VORTEX;window=sustain?80:40;}
            else if(words.contains(WordKey.RAIN.label())){topology=Topology.RAIN;window=sustain?120:60;}
            else if(words.contains(WordKey.WAVE.label())){topology=Topology.STATE_ONCE;window=sustain?80:40;}
            else if(words.contains(WordKey.BURST.label())){topology=Topology.BURST;window=20;anchor=Anchor.CAST_COMMIT;}
            else if(words.contains(WordKey.ECHO.label())){topology=Topology.ECHO;window=20;}
            else if(effect.label().equals(WordKey.ERODE.label())){topology=Topology.ERODE;window=sustain?160:80;}
            else if(output.finalDurationTicks()>0){topology=Topology.STATE_ONCE;window=output.finalDurationTicks();}
            else if(syntax.mainDelivery() == MainDelivery.ORBIT||words.contains(WordKey.WAVE.label())){
                topology=Topology.STATE_ONCE;window=syntax.mainDelivery() == MainDelivery.ORBIT?(sustain?160:80):(sustain?80:40);
                sustainEffective|=sustain;
            }else {topology=Topology.ONCE;window=0;}
            boolean triggerHost=triggerTemplate && effect.key()!=WordKey.BLAST;
            if(words.contains(WordKey.TRIGGER.label())&&!triggerHost)anchor=Anchor.TRIGGER;
            var schedule=ReworkSchedule.freeze(new ReworkSchedule.Request(effect.id(),topology,anchor,window,
                    syntax.rampEffects().contains(effect.id()),spatial.targetCapacity(),spatial.branches()));
            if(words.contains(WordKey.DELAY.label()))schedule=ReworkSchedule.shiftedBy(schedule,20);
            var key=new ReworkCooldownLedger.Key(effect.id(),family(syntax.mainDelivery()));
            int stage=triggerTemplate?(triggerHost?0:1):syntax.effectStages().getOrDefault(effect.id(),0);
            effects.add(new ReworkCompiledPlan.Effect(effect,stage,
                    context,spatial,output,schedule,words.contains(WordKey.WEIGHT.label())&&Set.of(WordKey.STRIKE.label(),WordKey.BLAST.label()).contains(effect.label())?v(".15"):ExactValue.ZERO,key));
            var packageWeights=schedule.packages().stream().map(PaymentPackage::effectCostFactor).toList();
            effectCosts.add(new ReworkPriceQuote.EffectCost(effect.id(),ExactValue.of(effect.cost()),
                    SpellReworkMath.costGrowth(syntax.effectiveWordCount()),q,output.usableRatio(),packageWeights,
                    context.wordCostFactors(),spatial.coverageFactor(),output.durationCostFactor()));
            inkWeights.add(new ReworkWandProfile.InkCooldownWeight(ink,ExactValue.of(effect.cost())));
            cdCandidate=cdCandidate.max(ExactValue.of(effect.cooldownTicks()).multiply(context.cooldownFactor()));
            minimumCooldown=Math.max(minimumCooldown,minimumCooldown(effect.label()));
            requirements.addAll(output.caps());
        }
        if(sustain&&!sustainEffective)throw bad("续在候选词数下没有延长任何实际窗口，请删除该词。");
        int nodes=ReworkSchedule.combinedWorstCaseNodes(effects.stream().map(ReworkCompiledPlan.Effect::schedule).toList());
        Set<String> slots=new HashSet<>();
        for(var effect:effects)for(var pulse:effect.schedule().pulses())
            slots.add(effect.stage()+":"+effect.schedule().anchor()+":"+pulse.tickOffset());
        if(slots.size()>12)throw bad("两项效果合并后超过十二个实际时序槽。");
        Set<String> carriers=new HashSet<>();
        for(var effect:effects) {
            var schedule=effect.schedule();
            for(var pulse:schedule.pulses()) {
                boolean spawn=pulse.kind()==NodeKind.RELEASE_CARRIER
                        ||pulse.index()==0&&(syntax.mainDelivery() == MainDelivery.PROJECT||syntax.mainDelivery() == MainDelivery.ORBIT||words.contains(WordKey.FALL.label()));
                if(spawn)for(int branch=0;branch<effect.spatial().branches();branch++)
                    carriers.add(effect.stage()+":"+pulse.tickOffset()+":"+branch);
            }
        }
        nodes+=carriers.size();
        if(nodes>64)throw bad("载体生成/落点与全部效果目标合计超过64节点，请降低目标容量或分支。");
        List<ReworkPriceQuote.StructureCost> structures=new ArrayList<>();
        ExactValue ownerTotal=ExactValue.ZERO;for(var e:syntax.effects())ownerTotal=ownerTotal.add(ExactValue.of(e.cost()));
        for(var word:syntax.normalizedWords())if(!word.effect()) {
            Map<String,ReworkPriceQuote.StructureAttribution> attributed=new LinkedHashMap<>();
            for(var effect:effects) {
                var factors=request.wand().effect(effect.word().id(),request.sourceId(),request.wordInks().get(word.id()),request.thirdSubmission()).wordCostFactors();
                ExactValue geometry=word.label().equals(WordKey.VOLUME.label())&&!request.selectedVariants().isEmpty()
                        ?request.wand().selectedGeometryStructureFactor(request.selectedVariants().iterator().next()):ExactValue.ONE;
                attributed.put(effect.word().id(),new ReworkPriceQuote.StructureAttribution(factors,geometry));
                inkWeights.add(new ReworkWandProfile.InkCooldownWeight(request.wordInks().get(word.id()),
                        ExactValue.of(word.cost()).multiply(effect.word().cost()).divide(ownerTotal)));
            }
            structures.add(new ReworkPriceQuote.StructureCost(word.id(),ExactValue.of(word.cost()),attributed));
        }
        var quote=ReworkPriceQuote.quote(effectCosts,structures,equipment.cost());
        ExactValue inkCooldown=ReworkWandProfile.weightedInkCooldown(inkWeights);
        int cooldown=cdCandidate.multiply(ExactValue.ONE.add(v(".045").multiply(syntax.effectiveWordCount()-1)))
                .multiply(inkCooldown).multiply(equipment.cooldown()).multiply(quick?v("1.10"):ExactValue.ONE).max(ExactValue.of(minimumCooldown)).ceilPriceIntExact();
        int windup=windup(effects,quick,equipment.windup()).ceilPriceIntExact();
        ExactValue scatter=Set.of("san","life","dark").contains(request.sourceId())&&syntax.mainDelivery() == MainDelivery.PROJECT
                &&syntax.effects().stream().anyMatch(e->Set.of(WordKey.STRIKE.label(),WordKey.BLAST.label(),WordKey.ERODE.label(),WordKey.SIPHON.label()).contains(e.label()))
                ?ExactValue.ONE.subtract(request.sanityFraction()).multiply(2):ExactValue.ZERO;
        if(words.contains(WordKey.RESTRAIN.label()))scatter=scatter.divide(2);
        if(request.sourceId().equals("san")&&request.wand().planCapabilities().contains(PlanCapability.SAN_SCATTER_REDUCTION))scatter=scatter.multiply(v(".70"));
        var modifiers=new ReworkCompiledPlan.Modifiers(q,words.contains(WordKey.BREACH.label())?v(".25"):ExactValue.ZERO,
                words.contains(WordKey.BOUNCE.label())?2:0,v(".85"),words.contains(WordKey.RETURN.label())?ExactValue.of(48):ExactValue.ZERO,
                words.contains(WordKey.GUIDE.label())?ExactValue.of(3):ExactValue.ZERO,words.contains(WordKey.GUIDE.label())?ExactValue.of(45):ExactValue.ZERO,
                words.contains(WordKey.WEIGHT.label())&&syntax.mainDelivery() == MainDelivery.PROJECT?v(".03"):ExactValue.ZERO,
                effects.stream().anyMatch(e->e.impactBudgetShare().signum()>0)?v(".15"):ExactValue.ZERO,words.contains(WordKey.RESTRAIN.label())?v(".70"):ExactValue.ONE,
                words.contains(WordKey.STEADY.label())?v(".70"):ExactValue.ONE,scatter,words.contains(WordKey.TRIGGER.label())?100:0,
                words.contains(WordKey.TRIGGER.label())?1:0,words.contains(WordKey.TRIGGER.label()));
        return new ReworkCompiledPlan(3,request.sourceId(),syntax,request.wand(),effects,quote,cooldown,windup,
                quick?ReworkCooldownLedger.GcdMode.QUICK:ReworkCooldownLedger.GcdMode.NORMAL,inkCooldown,slots.size(),nodes,modifiers,requirements);
    }
    /** Exact duration, including the minimum windup, before rounding to a server tick. */
    static ExactValue windup(List<ReworkCompiledPlan.Effect> effects, boolean quick, ExactValue gearFactor) {
        ExactValue longest = ExactValue.ZERO;
        for (var effect : effects) {
            longest = longest.max(ExactValue.of(effect.word().windupTicks()).multiply(effect.context().windupFactor()));
        }
        return longest.multiply(gearFactor).multiply(quick ? v(".35") : ExactValue.ONE).max(ExactValue.of(quick ? 1 : 2));
    }

    private static ReworkCooldownLedger.DeliveryFamily family(MainDelivery delivery){return switch(delivery){
        case PROJECT->ReworkCooldownLedger.DeliveryFamily.PROJECT;case CHANNEL->ReworkCooldownLedger.DeliveryFamily.CHANNEL;case ATTACH->ReworkCooldownLedger.DeliveryFamily.ATTACH;case PLACE->ReworkCooldownLedger.DeliveryFamily.PLACE;
        case SWEEP->ReworkCooldownLedger.DeliveryFamily.SWEEP;case ORBIT->ReworkCooldownLedger.DeliveryFamily.ORBIT;case SELF->ReworkCooldownLedger.DeliveryFamily.SELF;case FRONT->ReworkCooldownLedger.DeliveryFamily.FRONT;
        case SELF_PULSE->ReworkCooldownLedger.DeliveryFamily.SELF_PULSE;case NONE,SHIFT_DECOY->throw bad("未定义的主投送族。");};}
    private static int minimumCooldown(String label){return ReworkWordCatalog.byLabel(label).traits().minimumCooldownTicks();}
    private static boolean bounded(ExactValue value){return value.numerator().abs().bitLength()<=256&&value.denominator().bitLength()<=256;}
    private static ExactValue v(String value){return ExactValue.decimal(value);}
    private static IllegalArgumentException bad(String reason){return new IllegalArgumentException(reason);}
}
