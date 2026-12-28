package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.BuildOption;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualChalkItem;
import com.example.akaishi.forbidden.ritual.RitualChalkBlock;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualStabilizerBlock;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The ritual circle, one variant per chalk colour. Stage 0 shows the core and chalk, stage 1 adds pedestals and
 * each further stage adds one optional stabilizer ring. Built chalk is inscribed exactly as hand-drawn chalk.
 */
final class RitualCircleBlueprint implements ProjectionBlueprint {
    private static final String KEY = "projection.forbidden_hex.blueprint.ritual_circle";
    private static final RitualCategory[] CHALKS = RitualCategory.values();
    @SuppressWarnings("unchecked")
    private final List<ProjectionCell>[] layouts = new List[CHALKS.length];

    static int variantOf(RitualCategory category) {
        return category.ordinal();
    }

    @Override
    public Component title() {
        return Component.translatable(KEY);
    }

    @Override
    public int variants() {
        return CHALKS.length;
    }

    @Override
    public Component variantName(int variant) {
        return RitualContent.chalkItem(CHALKS[variant]).getDescription();
    }

    @Override
    public int stages(int variant) {
        return 2 + RitualLayout.STABILIZER_TIERS.size();
    }

    @Override
    public Component stageName(int variant, int stage) {
        return Component.translatable(KEY + ".stage." + stage);
    }

    @Override
    public synchronized List<ProjectionCell> cells(int variant) {
        if (layouts[variant] == null) layouts[variant] = build(CHALKS[variant]);
        return layouts[variant];
    }

    private static List<ProjectionCell> build(RitualCategory chalk) {
        List<ProjectionCell> cells = new ArrayList<>();
        Block core = RitualContent.CORE.get();
        cells.add(ProjectionCell.of(BlockPos.ZERO, core.defaultBlockState()));

        Block chalkBlock = RitualContent.chalkBlock(chalk);
        BlockState chalkPreview = chalkBlock.defaultBlockState().setValue(RitualProperties.CATEGORY, chalk);
        BlockState chalkBuilt = chalkPreview.setValue(RitualChalkBlock.WRITTEN, true);
        BuildOption chalkOption = new BuildOption(chalkBuilt, RitualContent.chalkItem(chalk), 1,
                (level, pos, player, placement) -> RitualChalkItem.inscribePlaced(level, pos, player));
        BlockMatcher chalkMatcher = context -> context.state().is(chalkBlock)
                && context.state().getValue(RitualProperties.CATEGORY) == chalk;
        for (int[] offset : RitualLayout.CHALK) {
            cells.add(new ProjectionCell(at(offset), chalkPreview, chalkMatcher, List.of(chalkOption), 0));
        }

        Block pedestal = RitualContent.PEDESTAL.get();
        for (int[] offset : RitualLayout.PEDESTALS) {
            cells.add(ProjectionCell.of(at(offset), pedestal.defaultBlockState()).withStage(1));
        }

        List<BuildOption> stabilizers = new ArrayList<>();
        RitualStabilizerKind sample = switch (chalk) {
            case OVERWORLD -> RitualStabilizerKind.BONE_BELL;
            case NETHER -> RitualStabilizerKind.SOUL_CANDLE_CLUSTER;
            case END -> RitualStabilizerKind.STARSAND_HOURGLASS;
        };
        stabilizers.add(BuildOption.of(RitualContent.stabilizer(sample).defaultBlockState()));
        for (RitualStabilizerKind kind : RitualStabilizerKind.values()) {
            if (kind != sample && kind.category() == chalk) {
                stabilizers.add(BuildOption.of(RitualContent.stabilizer(kind).defaultBlockState()));
            }
        }
        BlockState stabilizerPreview = stabilizers.get(0).state();
        BlockMatcher stabilizerMatcher = context -> context.state().getBlock() instanceof RitualStabilizerBlock block
                && block.kind().category() == chalk;
        for (int tier = 0; tier < RitualLayout.STABILIZER_TIERS.size(); tier++) {
            for (int[] offset : RitualLayout.STABILIZER_TIERS.get(tier)) {
                cells.add(new ProjectionCell(at(offset), stabilizerPreview, stabilizerMatcher, stabilizers, tier + 2));
            }
        }
        return List.copyOf(cells);
    }

    private static BlockPos at(int[] offset) {
        return new BlockPos(offset[0], 0, offset[1]);
    }

    @Override
    public boolean rotatable() {
        return false;
    }

    /** Optional stabilizers make "complete" ambiguous; the circle stays until the reader puts it away. */
    @Override
    public boolean clearsWhenComplete() {
        return false;
    }

    @Override
    public ProjectionAnchor anchor(AnchorContext context) {
        if (context.level().getBlockState(context.clicked()).is(RitualContent.CORE.get())) {
            return ProjectionAnchor.accept(context.clicked());
        }
        return ProjectionAnchor.accept(context.clicked().relative(context.face()));
    }
}
