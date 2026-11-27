package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** Numeric integration, not a world cast or an authorization test. */
public final class ReworkPlanCompilerSelfCheck {
    private ReworkPlanCompilerSelfCheck() {}
    public static void run() {
        var basic=profile("copper","wood","rate_rough");
        var strike=compile("击",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(strike.price().totalPriceU().intValueExact()==85,"Basic profile quote not85U");
        check(strike.effects().get(0).output().ledgerBudget().equals(v("7.32")),"Basic strike budget");
        check(strike.syntax().effectiveWordCount()==1&&!strike.executable()&&!strike.paymentExecuted(),"No cast authorization from compiler");
        var explicit=compile("投击",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(explicit.price().equals(strike.price())&&explicit.syntax().effectiveWordCount()==1,"Default delivery repriced");
        var blast=compile("爆",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        var alias=compile("爆域",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(blast.price().equals(alias.price())&&blast.effects().get(0).spatial().targetCapacity()==4,"Blast domain alias/default four targets");
        var fall=compile("置爆坠",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(fall.effects().get(0).spatial().radius().equals(ExactValue.of(2))
                &&fall.effects().get(0).spatial().targetCapacity()==4
                &&fall.effects().get(0).spatial().dimensions().get("maximumDropHeight").equals(ExactValue.of(4)),"Falling blast lost its impact footprint");
        check(fall.effects().get(0).schedule().anchor()==ReworkSchedule.Anchor.FIRST_CONTACT
                &&fall.effects().get(0).schedule().packages().get(0).paymentAnchor()==ReworkSchedule.Anchor.CAST_COMMIT
                &&fall.effects().get(0).schedule().packages().get(0).startTickOffset()==0,
                "Falling payload must wait for contact; payment must stay at cast commit");
        var close=profile("close","wood","convert_perfect");
        var request=request("击",close,"life",Map.of(),0,0,ExactValue.ONE,Set.of());
        request=new ReworkPlanCompiler.Request(request.syntax(),close,"life",Map.of(id("击"),"ju"),Map.of(),0,0,ExactValue.ONE,false,Set.of());
        check(ReworkPlanCompiler.compile(request).price().totalPriceU().intValueExact()==37,"Part floor/source/ink sequence");
        var ward=compile("护续",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        var output=ward.effects().get(0).output();
        check(output.baseDurationTicks()==80&&output.finalDurationTicks()==160
                &&output.durationCostFactor().equals(SpellReworkMath.costSqrt(ExactValue.of(2))),"Ward sustain duration pricing");
        check(output.ledgerBudget().equals(v("15.189"))&&ward.effects().get(0).schedule().pulses().size()==1,"Sustain refilled shield");
        var eight=compile("流击线续渐稳远敛",basic,"san",Map.of(id("击"),1),0,0,ExactValue.ONE,Set.of());
        check(eight.syntax().effectiveWordCount()==8&&eight.price().packages().size()==6
                &&eight.temporalSlots()==12&&eight.worstCaseNodes()==12,"Eight-word flow topology");
        ExactValue sum=ExactValue.ZERO;
        for(int p=0;p<6;p++)sum=sum.add(eight.budgetsForPackage(p).get(0).amount());
        check(sum.equals(eight.effects().get(0).output().ledgerBudget()),"Flow package budgets not conserved");
        check(eight.effects().get(0).spatial().range().equals(ExactValue.of(24)),"Reach failed to update line length");
        var erode=compile("置蚀旋",basic,"san",Map.of(id("蚀"),1),0,0,ExactValue.ONE,Set.of());
        check(erode.effects().get(0).schedule().pulses().size()==4
                &&erode.effects().get(0).schedule().suppressesIntrinsicErodeTable(),"Vortex appended a trailing DOT");
        var echo=compile("爆回",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(echo.effects().get(0).schedule().pulses().get(1).tickOffset()==20
                &&echo.effects().get(0).schedule().totalAmountFactor().equals(ExactValue.ONE),"Echo doubled the budget");
        var healingWeight=compile("投愈重",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(healingWeight.modifiers().gravityPerTickSquared().equals(v(".03"))
                &&healingWeight.modifiers().impactBudgetShare().signum()==0
                &&healingWeight.effects().get(0).impactBudgetShare().signum()==0,"Heavy healing acquired impact conversion");
        var quiet=compile("击敛",basic,"san",Map.of(),0,0,ExactValue.ZERO,Set.of());
        check(quiet.modifiers().maximumInitialScatterDegrees().equals(ExactValue.ONE),"Restraint SAN scatter");
        var white=compile("击",basic,"white",Map.of(),0,0,ExactValue.ZERO,Set.of());
        check(white.modifiers().maximumInitialScatterDegrees().signum()==0,"White source got SAN attack spread");
        var charged=compile("击蓄",basic,"san",Map.of(),0,30,ExactValue.ONE,Set.of());
        check(charged.modifiers().chargeFactor().equals(v("1.35")),"Charge ratio");
        var quick=compile("屏瞬",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
        check(quick.gcdMode()==ReworkCooldownLedger.GcdMode.QUICK&&quick.windupTicks()>=1,"Quick GCD/windup");
        var wide=compile("置击域",profile("wide","wood","rate_rough"),"san",Map.of(id("击"),1),0,0,ExactValue.ONE,
                Set.of(ReworkWandProfile.PlanCapability.HEMISPHERE));
        check(wide.price().packages().get(0).contributions().stream().filter(c->c.wordId().equals(id("域")))
                .allMatch(c->c.structureOnlyFactor().equals(v("1.10"))),"Selected geometry fee not confined to structure");
        rejects(()->compile("击贯",basic,"san",Map.of(id("击"),1),0,0,ExactValue.ONE,Set.of()),"Useless pierce counted N");
        compile("击贯",basic,"san",Map.of(id("击"),2),0,0,ExactValue.ONE,Set.of());
        rejects(()->compile("击链",basic,"san",Map.of(id("击"),1),0,0,ExactValue.ONE,Set.of()),"Useless chain counted N");
        rejects(()->compile("击",basic,"san",Map.of(id("击"),2),0,0,ExactValue.ONE,Set.of()),"Single point bought area targets");
        rejects(()->compile("流击线续",basic,"san",Map.of(),3,0,ExactValue.ONE,Set.of()),"Useless sustain counted N");
        rejects(()->compile("击",basic,"san",Map.of(),0,30,ExactValue.ONE,Set.of()),"No-charge core got charge factor");
        rejects(()->compile("流击线续",basic,"san",Map.of(id("击"),8),6,0,ExactValue.ONE,Set.of()),"Worst-case nodes exceeded64");
        rejects(()->compile("蚀连",basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of()),"Nested DOT schedule silently inferred");
        rejects(()->ReworkPlanCompiler.compile(new ReworkPlanCompiler.Request(new ReworkSpellNormalizer.Request(List.of("击")),basic,
                "san",Map.of(),Map.of(),0,0,ExactValue.ONE,false,Set.of())),"Missing ink became cheap default");
        var mixedSyntax=new ReworkSpellNormalizer.Request(List.of("置","击","愈","雨"),Map.of(id("击"),0,id("愈"),0),Set.of());
        var mixed=ReworkSpellNormalizer.normalize(mixedSyntax);Map<String,String> inks=inks(mixed);
        rejects(()->ReworkPlanCompiler.compile(new ReworkPlanCompiler.Request(mixedSyntax,basic,"san",inks,
                Map.of(id("击"),5,id("愈"),5),0,0,ExactValue.ONE,false,Set.of())),"Rain forgot shared carrier/landing nodes");
        var accepted=ReworkPlanCompiler.compile(new ReworkPlanCompiler.Request(mixedSyntax,basic,"san",inks,
                Map.of(id("击"),4,id("愈"),4),0,0,ExactValue.ONE,false,Set.of()));
        check(accepted.worstCaseNodes()==54,"Shared rain carrier nodes duplicated or omitted");
        var mixedVisual=ReworkFxDescriptor.compile(accepted);
        check(mixedVisual.effects().size()==2 && mixedVisual.carrier().primitive().equals("placed_arc")
                && mixedVisual.shapes().get(0).primitive().equals("rain_warnings"),"Mixed rain visual composition");
        check(mixedVisual.emphasis(1,7,7).equals(new ReworkFxDescriptor.Emphasis(.5f,.7f))
                && mixedVisual.emphasis(1,8,7).equals(new ReworkFxDescriptor.Emphasis(1,1)),"Secondary target accent");
        var flowVisual=ReworkFxDescriptor.compile(eight);
        check(flowVisual.effects().get(0).clock().equals(eight.effects().get(0).schedule())
                && flowVisual.effects().get(0).clock().pulses().get(1).tickOffset()==10,"Visual channel paid/pulse clock");
        check(ReworkFxDescriptor.compile(ward).effects().get(0).motif().primitive().equals("existing_ward"),"Ward renderer ownership");
        checkVisualWords(basic);
        check(accepted.price().packages().get(0).contributions().stream()
                .filter(c->c.kind()==ReworkPriceQuote.ContributionKind.EFFECT).count()==2,"Mixed K multiplied per structure");
        for(var effect:ReworkWordCatalog.all())if(effect.effect())compile(effect.label(),basic,"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static void checkVisualWords(ReworkWandProfile basic) {
        Set<String> seen=new HashSet<>();
        List<String> examples=new ArrayList<>(List.of("投愈","流击线续渐稳远敛","附击","挥击","绕击叉","击散","置击幕",
                "置击环","置击域触","置击笼","击链","置击旋","置击涛","置爆坠","置击升","置击雨","置击延","爆回",
                "击连","屏瞬","击贯","击破","击返","击弹","击蓄","爆扩","爆凝","击疾","击滞","击重","击引"));
        for(var word:ReworkWordCatalog.all()) if(word.effect()) examples.add(word.label());
        for(String example:examples) {
            var capacities=example.startsWith("流")?Map.of(id("击"),1):Map.<String,Integer>of();
            var visual=ReworkFxDescriptor.compile(compile(example,basic,"san",capacities,0,0,ExactValue.ONE,Set.of()));
            for(var cue:visual.words()) {
                check(cue.layer().equals(ReworkFxDescriptor.layer(ReworkWordCatalog.byId(cue.id()).label())),"Wrong visual: "+example);
                seen.add(cue.id());
            }
        }
        // 指向词 (v3_3) never enter the plan words, so they carry no visual cue of their own.
        check(seen.size()==63 && ReworkWordCatalog.all().stream().filter(word->word.category()!=ReworkWordCatalog.Category.TARGET)
                .allMatch(word->seen.contains(word.id())),"Incomplete normalized visual coverage: "+seen);
        check(ReworkFxDescriptor.wordCue(ReworkWordCatalog.byLabel("标")).audience()==ReworkFxDescriptor.Audience.AUTHORIZED,"Private mark");
        check(ReworkFxDescriptor.wordCue(ReworkWordCatalog.byLabel("引")).audience()==ReworkFxDescriptor.Audience.OWNER,"Private guide");
        for(var tip:ReworkPartCatalog.allParts()) if(tip.kind()==ReworkPartCatalog.Kind.TIP)
            check(tip.inkId().equals(ReworkPartCatalog.tipInk(tip.id())),"Tip ink binding: "+tip.id());
    }
    public static ReworkPlanCompiler.Request request(String text,ReworkWandProfile wand,String source,
            Map<String,Integer> capacities,int packages,int charge,ExactValue sanity,Set<ReworkWandProfile.PlanCapability> variants) {
        var words=text.codePoints().mapToObj(cp->new String(Character.toChars(cp))).toList();
        var syntax=new ReworkSpellNormalizer.Request(words);var normalized=ReworkSpellNormalizer.normalize(syntax);
        return new ReworkPlanCompiler.Request(syntax,wand,source,inks(normalized),capacities,packages,charge,sanity,false,variants);
    }
    private static ReworkCompiledPlan compile(String text,ReworkWandProfile wand,String source,Map<String,Integer> capacities,
            int packages,int charge,ExactValue sanity,Set<ReworkWandProfile.PlanCapability> variants){
        return ReworkPlanCompiler.compile(request(text,wand,source,capacities,packages,charge,sanity,variants));
    }
    private static Map<String,String> inks(ReworkSpellNormalizer.Result syntax){
        Map<String,String> inks=new LinkedHashMap<>();syntax.normalizedWords().forEach(w->inks.put(w.id(),"hun"));return inks;
    }
    private static String id(String label){return ReworkWordCatalog.byLabel(label).id();}
    private static ReworkWandProfile profile(String tip,String handle,String core){return ReworkWandProfile.of(
            "forbidden_hex_wand_tip_"+tip,"forbidden_hex_wand_handle_"+handle,"forbidden_hex_wand_core_"+core);}
    private static ExactValue v(String token){return ExactValue.decimal(token);}
    private static void check(boolean ok,String reason){if(!ok)throw new IllegalStateException("[TypedPlan] "+reason);}
    private static void rejects(Runnable test,String reason){try{test.run();}catch(IllegalArgumentException expected){return;}throw new IllegalStateException(reason);}
    public static void main(String[] args){run();System.out.println("PASS: typed plan integration (no world authorization/execution)");}
}
