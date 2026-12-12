package com.example.akaishi.forbidden.entity;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalSign;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHeadHitbox;
import com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosHexOrb;
import com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosWitherSkull;
import com.example.akaishi.forbidden.magic.circle.SpellCircleEntity;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import com.example.akaishi.forbidden.sanity.shadow.ShadowBolt;
import com.example.akaishi.forbidden.sanity.shadow.ShadowEntity;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.function.Supplier;

/**
 * 禁忌模块·实体类型注册（P3b 随理智系统、P3c 随 BOSS 阿盖托洛丝从本体迁入，注册 id 与迁前逐字一致）。
 *
 * <p>影怪 / 精神弹属理智系统，阿盖托洛丝 / 凋零头颅属 BOSS，故均归本模块；未安装本模块时它们根本不注册。
 * 侵入式强转仍收敛在 {@link #entity(String, Supplier)} 一处（与本体 ModEntities 同范式）。
 */
import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import com.example.akaishi.forbidden.nether.ecology.AshBeetleEntity;
import com.example.akaishi.forbidden.nether.ecology.EmberMothEntity;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowEntity;
import com.example.akaishi.forbidden.nether.ecology.LostTowner;
import com.example.akaishi.forbidden.nether.ecology.Lightless;
import com.example.akaishi.forbidden.nether.ecology.SinkingRay;
import com.example.akaishi.forbidden.nether.ecology.LavaWhale;
import com.example.akaishi.forbidden.nether.ecology.CrystalCrab;
import com.example.akaishi.forbidden.nether.ecology.AshDeer;
import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredCowEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredSheepEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import com.example.akaishi.forbidden.nether.ecology.EmberPredator;
import com.example.akaishi.forbidden.nether.ecology.ScorchLizard;
import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import com.example.akaishi.forbidden.nether.ecology.IncinerationBombEntity;
import com.example.akaishi.forbidden.nether.ecology.IncinerationSpiritEntity;
import com.example.akaishi.forbidden.nether.ecology.IncinerationThrallEntity;
import com.example.akaishi.forbidden.nether.ecology.UpperHostileEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;

public final class AkaishiForbiddenEntities {

    /**
     * 影怪（低理智幻影）。
     * <p><b>MobCategory 取 MISC 的理由</b>：影怪由理智系统自建生成器投放，<b>不参与原版刷怪体系</b> ——
     * MISC 的数量上限是 -1（不占 mobcap）、不参与自然刷怪与难度判定；而 MONSTER 会把它登记成"怪物"，
     * 让 {@code /kill @e[type=monster]} 之类的原版选择器与刷怪统计把它算进去。
     * 真正的隔离来自"它不继承 {@code Mob}"（见 ShadowEntity 类注释）：衰减区的转化与死寂禁刷都以
     * {@code instanceof Mob} 为门，因此两条都不作用到影怪身上。
     */
    public static RegistrySupplier<EntityType<ShadowEntity>> SHADOW;

    /** 影怪的远程弹体：精神弹（继承原版 WitherSkull，只结算一发精神伤害；渲染复用原版凋零头渲染器） */
    public static RegistrySupplier<EntityType<ShadowBolt>> SHADOW_BOLT;

    /** 阿盖托洛丝【下界本源】BOSS 实体；碰撞箱 0.9×2.2（P3c 自本体迁入，id 不变） */
    public static RegistrySupplier<EntityType<AgaitolosEntity>> AGAITOLOS;
    public static RegistrySupplier<EntityType<ChimeraEntity>> CHIMERA;
    public static RegistrySupplier<EntityType<ChimeraHeadHitbox>> CHIMERA_HEAD;
    public static RegistrySupplier<EntityType<com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector.MagicOrb>> CHIMERA_ORB;

    /** 阿盖托洛丝的远程弹体：凋零头颅（继承原版 WitherSkull，只替换命中结算） */
    public static RegistrySupplier<EntityType<AgaitolosWitherSkull>> AGAITOLOS_WITHER_SKULL;
    public static RegistrySupplier<EntityType<AgaitolosHexOrb>> AGAITOLOS_HEX_ORB;
    public static RegistrySupplier<EntityType<AgaitolosRoyalSign>> AGAITOLOS_SIGN;

    /** 法术弹体（设计记忆 §19.3 的 X2 投射）：继承原版 WitherSkull，渲染复用原版凋零头渲染器 */
    public static RegistrySupplier<EntityType<SpellProjectile>> SPELL_BOLT;

    /** 法阵（设计记忆 §36.2 / X5 布场）：贴地印记，渲染由原版粒子承担，实体本身不渲染 */
    public static RegistrySupplier<EntityType<SpellCircleEntity>> SPELL_CIRCLE;
    /** One owner-bound entity type; template-specific models and behavior are data-driven. */
    public static RegistrySupplier<EntityType<GraytailRockRatEntity>> GRAYTAIL_ROCK_RAT;
    public static RegistrySupplier<EntityType<AshBeetleEntity>> ASH_BEETLE;
    public static RegistrySupplier<EntityType<EmberMothEntity>> EMBER_MOTH;
    public static RegistrySupplier<EntityType<CinderFeatherCrowEntity>> CINDER_FEATHER_CROW;
    public static RegistrySupplier<EntityType<CinderFeatherCrowEntity>> GRAY_CROW;
    public static RegistrySupplier<EntityType<LostTowner>> LOST_TOWNER;
    public static RegistrySupplier<EntityType<Lightless>> LIGHTLESS;
    public static RegistrySupplier<EntityType<SinkingRay>> SINKING_RAY;
    public static RegistrySupplier<EntityType<LavaWhale>> LAVA_WHALE;
    public static RegistrySupplier<EntityType<CrystalCrab>> CRYSTAL_CRAB;
    public static RegistrySupplier<EntityType<AshDeer>> ASH_DEER;
    public static RegistrySupplier<EntityType<GrayManeHunterEntity>> GRAY_MANE_HUNTER;
    public static RegistrySupplier<EntityType<WitheredPigEntity>> WITHERED_PIG;
    public static RegistrySupplier<EntityType<WitheredCowEntity>> WITHERED_COW;
    public static RegistrySupplier<EntityType<WitheredSheepEntity>> WITHERED_SHEEP;
    public static RegistrySupplier<EntityType<WitheredHoglinEntity>> WITHERED_HOGLIN;
    public static RegistrySupplier<EntityType<WitheredZoglinEntity>> WITHERED_ZOGLIN;
    public static RegistrySupplier<EntityType<WitheredZombifiedPiglinEntity>> WITHERED_ZOMBIFIED_PIGLIN;
    public static RegistrySupplier<EntityType<WitheredMountainHorseEntity>> WITHERED_MOUNTAIN_HORSE;
    public static RegistrySupplier<EntityType<EmberPredator>> MOLTSPINE, EMBER_HOUND;
    public static RegistrySupplier<EntityType<ScorchLizard>> SCORCH_LIZARD;
    public static RegistrySupplier<EntityType<ObsidianAmbushLizardEntity>> OBSIDIAN_AMBUSH_LIZARD;
    public static RegistrySupplier<EntityType<WitheredRemnantEntity>> WITHERED_REMNANT;
    public static RegistrySupplier<EntityType<IncinerationSpiritEntity>> INCINERATION_SPIRIT;
    public static RegistrySupplier<EntityType<UpperHostileEntity>> REMNANT_WALKER;
    public static RegistrySupplier<EntityType<UpperHostileEntity>> REMNANT_SKELETON;
    public static RegistrySupplier<EntityType<UpperHostileEntity>> OBSIDIAN_COLOSSUS;
    public static RegistrySupplier<EntityType<UpperHostileEntity>> WARPED_FIEND;
    public static RegistrySupplier<EntityType<UpperHostileEntity>> INCINERATION_THRALL;
    public static RegistrySupplier<EntityType<IncinerationBombEntity>> INCINERATION_BOMB;

    public static RegistrySupplier<EntityType<FamiliarEntity>> FAMILIAR;
    /** 影 (2026-11-27, Q3=A): owner-bound lightweight decoy; not a Mob, no AI, never saved or summoned. */
    public static RegistrySupplier<EntityType<com.example.akaishi.forbidden.magic.rework.ReworkDecoyEntity>> REWORK_DECOY;

    private AkaishiForbiddenEntities() {
    }

    public static void register() {
        SHADOW = entity("shadow",
                () -> EntityType.Builder
                        .<ShadowEntity>of(ShadowEntity::new, MobCategory.MISC)
                        // 碰撞箱按模型稿实测值定（geo 单位 → 格，1u = 1/16 格）：
                        //   躯干/头/双臂的极值为 x∈[-5.65, 5.65]、y∈[0.8, 28.8]、z∈[-2.1, 2.1]，
                        //   即 0.71 宽 × 1.75 高 × 0.26 深，脚底离地 0.05 格（是一张"薄片人影"）。
                        //   取 0.7 × 1.8：与实测同量级并留少量余量；深度不参与原版碰撞箱（宽/高二值）。
                        //   模型若有改动，这里与 ShadowEntity 的近战距离常量要一起看。
                        .sized(0.7F, 1.8F)
                        .clientTrackingRange(10)
                        .updateInterval(2)
                        .build("shadow"));

        SHADOW_BOLT = entity("shadow_bolt",
                () -> EntityType.Builder
                        .<ShadowBolt>of(ShadowBolt::new, MobCategory.MISC)
                        .sized(0.3125F, 0.3125F)
                        .clientTrackingRange(8)
                        .updateInterval(2)
                        .build("shadow_bolt"));

        AGAITOLOS = entity("agaitolos",
                () -> EntityType.Builder
                        .<AgaitolosEntity>of(AgaitolosEntity::new, MobCategory.MONSTER)
                        // 碰撞箱按当前一阶段模型实测值定：
                        //   实测躯干核心（躯干+腿+裙甲+双臂）宽 0.78、最高点（冠饰）y=2.07、脚底 y=0.14。
                        //   取 0.9 宽：覆盖整个本体并留少量余量；两侧浮空恶魔头（x±0.90）与翅膀（翼展 2.54）
                        //   是悬浮装饰件，不算本体，故意留在盒外，避免玩家在身侧空气里打中它。
                        //   取 2.2 高：覆盖脚底到冠饰顶并留余量；镰刀举起时到 2.35，但手持武器不参与碰撞箱。
                        .sized(0.9F, 2.2F)
                        // 大型 BOSS：加大追踪半径、降低位置同步间隔，避免高机动时画面抖动
                        .clientTrackingRange(12)
                        .updateInterval(3)
                        .build("agaitolos"));

        CHIMERA = entity("chimera", () -> EntityType.Builder.<ChimeraEntity>of(ChimeraEntity::new, MobCategory.MONSTER).sized(2.4F, 3.6F).clientTrackingRange(16).updateInterval(2).build("chimera"));
        CHIMERA_HEAD = entity("chimera_head", () -> EntityType.Builder.<ChimeraHeadHitbox>of(ChimeraHeadHitbox::new, MobCategory.MISC).sized(1.3F, 1.1F).clientTrackingRange(16).updateInterval(1).build("chimera_head"));
        CHIMERA_ORB = entity("chimera_orb", () -> EntityType.Builder.<com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector.MagicOrb>of(
                com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector.MagicOrb::new, MobCategory.MISC)
                .sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(1).build("chimera_orb"));

        AGAITOLOS_WITHER_SKULL = entity("agaitolos_wither_skull",
                () -> EntityType.Builder
                        .<AgaitolosWitherSkull>of(AgaitolosWitherSkull::new, MobCategory.MISC)
                        .sized(0.3125F, 0.3125F)
                        .clientTrackingRange(4)
                        .updateInterval(10)
                        .build("agaitolos_wither_skull"));

        AGAITOLOS_SIGN = entity("agaitolos_royal_sign", () -> EntityType.Builder
                .<AgaitolosRoyalSign>of(AgaitolosRoyalSign::new, MobCategory.MISC)
                .sized(0.52F, 0.62F).noSave().fireImmune().clientTrackingRange(8)
                .updateInterval(1).build("agaitolos_royal_sign"));
        AGAITOLOS_HEX_ORB = entity("agaitolos_hex_orb",
                () -> EntityType.Builder
                        .<AgaitolosHexOrb>of(AgaitolosHexOrb::new, MobCategory.MISC)
                        .sized(0.3125F, 0.3125F)
                        .clientTrackingRange(8)
                        .updateInterval(2)
                        .build("agaitolos_hex_orb"));

        // 法术弹体：尺寸与渲染器均对齐原版凋零头（零新增贴图，见 SpellProjectile 类注释）。
        // 追踪范围取 8：弹体飞行仅 0.5~2s、射程约 12 格，8 已覆盖可见范围，无需更大。
        SPELL_BOLT = entity("spell_bolt",
                () -> EntityType.Builder
                        .<SpellProjectile>of(SpellProjectile::new, MobCategory.MISC)
                        .sized(0.3125F, 0.3125F)
                        .clientTrackingRange(8)
                        .updateInterval(2)
                        .build("spell_bolt"));

        // 法阵：碰撞箱只是"占位"（它不可被选取、不可被攻击，见 SpellCircleEntity#isPickable）；
        // 尺寸取 0.5×0.5 而不是 0 —— 零尺寸实体会让部分原版逻辑（包围盒求交、区块实体计数）出怪值。
        // 追踪范围以区块计：10 区块（名义 160 格），位置每 2 tick 同步。
        SPELL_CIRCLE = entity("spell_circle",
                () -> EntityType.Builder
                        .<SpellCircleEntity>of(SpellCircleEntity::new, MobCategory.MISC)
                        .sized(0.5F, 0.5F)
                        .fireImmune()
                        .clientTrackingRange(10)
                        .updateInterval(2)
                        .build("spell_circle"));

        GRAYTAIL_ROCK_RAT = entity("graytail_rock_rat", () -> EntityType.Builder
                .<GraytailRockRatEntity>of(GraytailRockRatEntity::new, MobCategory.AMBIENT)
                .sized(0.43F, 0.35F).clientTrackingRange(8).updateInterval(3).build("graytail_rock_rat"));
        ASH_BEETLE = entity("ash_beetle", () -> EntityType.Builder
                .<AshBeetleEntity>of(AshBeetleEntity::new, MobCategory.AMBIENT)
                .sized(0.48F, 0.27F).clientTrackingRange(8).updateInterval(3).build("ash_beetle"));
        EMBER_MOTH = entity("ember_moth", () -> EntityType.Builder
                .<EmberMothEntity>of(EmberMothEntity::new, MobCategory.AMBIENT)
                .sized(0.45F, 0.27F).clientTrackingRange(8).updateInterval(2).build("ember_moth"));
        CINDER_FEATHER_CROW = entity("cinder_feather_crow", () -> EntityType.Builder
                .<CinderFeatherCrowEntity>of(CinderFeatherCrowEntity::new, MobCategory.AMBIENT)
                .sized(0.43F, 0.52F).clientTrackingRange(8).updateInterval(2).build("cinder_feather_crow"));
        ASH_DEER = entity("ash_deer", () -> EntityType.Builder
                .<AshDeer>of(AshDeer::new, MobCategory.CREATURE)
                .sized(.9F, 1.85F).clientTrackingRange(10).updateInterval(2).build("ash_deer"));
        LOST_TOWNER = entity("lost_towner", () -> EntityType.Builder
                .<LostTowner>of(LostTowner::new, MobCategory.CREATURE).fireImmune()
                .sized(.64F, 1.95F).clientTrackingRange(10).updateInterval(2).build("lost_towner"));
        LIGHTLESS = entity("lightless", () -> EntityType.Builder
                .<Lightless>of(Lightless::new, MobCategory.MONSTER).fireImmune()
                .sized(1.65F, 1.48F).clientTrackingRange(10).updateInterval(2).build("lightless"));
        SINKING_RAY = entity("sinking_ray", () -> EntityType.Builder
                .<SinkingRay>of(SinkingRay::new, MobCategory.WATER_CREATURE).fireImmune()
                .sized(1.85F, .63F).clientTrackingRange(10).updateInterval(2).build("sinking_ray"));
        LAVA_WHALE = entity("lava_whale", () -> EntityType.Builder
                .<LavaWhale>of(LavaWhale::new, MobCategory.WATER_CREATURE).fireImmune()
                .sized(2.7F, 1.6F).clientTrackingRange(10).updateInterval(2).build("lava_whale"));
        CRYSTAL_CRAB = entity("crystal_crab", () -> EntityType.Builder
                .<CrystalCrab>of(CrystalCrab::new, MobCategory.AMBIENT)
                .sized(1.35F, .95F).clientTrackingRange(8).updateInterval(2).build("crystal_crab"));
        GRAY_CROW = entity("gray_crow", () -> EntityType.Builder
                .<CinderFeatherCrowEntity>of(CinderFeatherCrowEntity::new, MobCategory.AMBIENT)
                .sized(0.43F, 0.52F).clientTrackingRange(8).updateInterval(2).build("gray_crow"));
        GRAY_MANE_HUNTER = entity("gray_mane_hunter", () -> EntityType.Builder
                .of(GrayManeHunterEntity::new, MobCategory.CREATURE)
                .sized(1.4F, 1.35F).clientTrackingRange(8).updateInterval(2).build("gray_mane_hunter"));
        WITHERED_PIG = entity("withered_pig",
                () -> EntityType.Builder
                        .<WitheredPigEntity>of(WitheredPigEntity::new, MobCategory.CREATURE)
                        .sized(0.9F, 0.9F)
                        .clientTrackingRange(10)
                        .updateInterval(3)
                        .build("withered_pig"));
        WITHERED_COW = entity("withered_cow",
                () -> EntityType.Builder
                        .<WitheredCowEntity>of(WitheredCowEntity::new, MobCategory.CREATURE)
                        .sized(0.9F, 1.4F)
                        .clientTrackingRange(10)
                        .updateInterval(3)
                        .build("withered_cow"));
        WITHERED_SHEEP = entity("withered_sheep",
                () -> EntityType.Builder.of(WitheredSheepEntity::new, MobCategory.CREATURE)
                        .sized(0.9F, 1.25F)
                        .fireImmune()
                        .clientTrackingRange(10)
                        .updateInterval(3)
                        .build("withered_sheep"));
        WITHERED_HOGLIN = entity("withered_hoglin",
                () -> EntityType.Builder.of(WitheredHoglinEntity::new, MobCategory.CREATURE)
                        .sized(WitheredHoglinEntity.WIDTH, WitheredHoglinEntity.HEIGHT)
                        .fireImmune().clientTrackingRange(10).updateInterval(2)
                        .build("withered_hoglin"));
        WITHERED_ZOGLIN = entity("withered_zoglin",
                () -> EntityType.Builder.of(WitheredZoglinEntity::new, MobCategory.MONSTER)
                        .sized(WitheredZoglinEntity.WIDTH, WitheredZoglinEntity.HEIGHT)
                        .clientTrackingRange(10).fireImmune()
                        .build("withered_zoglin"));
        WITHERED_ZOMBIFIED_PIGLIN = entity("withered_zombified_piglin",
                () -> EntityType.Builder.of(WitheredZombifiedPiglinEntity::new, MobCategory.MONSTER)
                        .sized(WitheredZombifiedPiglinEntity.WIDTH, WitheredZombifiedPiglinEntity.HEIGHT)
                        .clientTrackingRange(10).fireImmune()
                        .build("withered_zombified_piglin"));
        WITHERED_MOUNTAIN_HORSE = entity("withered_mountain_horse",
                () -> EntityType.Builder.of(WitheredMountainHorseEntity::new, MobCategory.CREATURE)
                        .sized(WitheredMountainHorseEntity.WIDTH, WitheredMountainHorseEntity.HEIGHT).updateInterval(1)
                        .clientTrackingRange(10)
                        .build("withered_mountain_horse"));
        MOLTSPINE = entity("moltspine", () -> EntityType.Builder.of(EmberPredator::new, MobCategory.MONSTER)
                .sized(1.55F, 1.25F).clientTrackingRange(8).updateInterval(2).build("moltspine"));
        EMBER_HOUND = entity("ember_hound", () -> EntityType.Builder.of(EmberPredator::new, MobCategory.MONSTER)
                .sized(1.2F, 1.8F).clientTrackingRange(8).updateInterval(2).build("ember_hound"));
        SCORCH_LIZARD = entity("scorch_lizard", () -> EntityType.Builder.of(ScorchLizard::new, MobCategory.CREATURE)
                .sized(.85F,.68F).fireImmune().clientTrackingRange(8).build("scorch_lizard"));
        OBSIDIAN_AMBUSH_LIZARD = entity("obsidian_ambush_lizard", () -> EntityType.Builder
                .of(ObsidianAmbushLizardEntity::new, MobCategory.CREATURE)
                .sized(ObsidianAmbushLizardEntity.WIDTH, ObsidianAmbushLizardEntity.HEIGHT)
                .clientTrackingRange(8).updateInterval(2).build("obsidian_ambush_lizard"));
        WITHERED_REMNANT = entity("withered_remnant",
                () -> EntityType.Builder
                        .<WitheredRemnantEntity>of(WitheredRemnantEntity::new, MobCategory.MISC)
                        .sized(0.6F, 1.95F)
                        .clientTrackingRange(10)
                        .updateInterval(2)
                        .build("withered_remnant"));
        INCINERATION_SPIRIT = entity("incineration_spirit", () -> EntityType.Builder
                .of(IncinerationSpiritEntity::new, MobCategory.MONSTER)
                .sized(1.45F, 2.88F).fireImmune().clientTrackingRange(12).updateInterval(1).build("incineration_spirit"));
        REMNANT_WALKER = upperHostile("remnant_walker", UpperHostileEntity::new, 0.64F, 1.95F);
        REMNANT_SKELETON = upperHostile("remnant_skeleton", UpperHostileEntity.Archer::new, 0.60F, 1.99F);
        OBSIDIAN_COLOSSUS = upperHostile("obsidian_colossus", UpperHostileEntity::new, 1.65F, 3.2F);
        WARPED_FIEND = upperHostile("warped_fiend", UpperHostileEntity::new, 0.95F, 1.5F);
        INCINERATION_THRALL = entity("incineration_thrall", () -> EntityType.Builder
                .<UpperHostileEntity>of(IncinerationThrallEntity::new, MobCategory.MONSTER)
                .sized(0.64F, 1.15F).fireImmune().clientTrackingRange(8).build("incineration_thrall"));
        INCINERATION_BOMB = entity("incineration_bomb", () -> EntityType.Builder
                .of(IncinerationBombEntity::new, MobCategory.MISC)
                .sized(0.36F, 0.36F).fireImmune().clientTrackingRange(10).updateInterval(1).build("incineration_bomb"));

        FAMILIAR = entity("familiar",
                () -> EntityType.Builder
                        .<FamiliarEntity>of(FamiliarEntity::new, MobCategory.CREATURE)
                        .sized(0.7F, 0.9F)
                        .clientTrackingRange(10)
                        .updateInterval(2)
                        .build("familiar"));

        // 影 (2026-11-27, Q3=A): 0.6x1.8 standing decoy; vanilla player model placeholder on the client.
        REWORK_DECOY = entity("rework_decoy",
                () -> EntityType.Builder
                        .<com.example.akaishi.forbidden.magic.rework.ReworkDecoyEntity>of(
                                com.example.akaishi.forbidden.magic.rework.ReworkDecoyEntity::new, MobCategory.MISC)
                        .sized(0.6F, 1.8F)
                        .noSave()
                        .noSummon()
                        .clientTrackingRange(10)
                        .updateInterval(2)
                        .build("rework_decoy"));
    }

    private static RegistrySupplier<EntityType<UpperHostileEntity>> upperHostile(String id,
            EntityType.EntityFactory<UpperHostileEntity> factory, float width, float height) {
        return entity(id, () -> EntityType.Builder.of(factory, MobCategory.MONSTER).sized(width, height)
                .clientTrackingRange(8).build(id));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Entity> RegistrySupplier<EntityType<T>> entity(String id, Supplier<EntityType<T>> factory) {
        return (RegistrySupplier<EntityType<T>>) (Object) RegistrarManager
                .get(AkaishiMod.MOD_ID).get(Registries.ENTITY_TYPE)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, id), factory);
    }
}
