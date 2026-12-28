package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure.GuideCell;
import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.BuildOption;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The three tiers of the black goat mother altar, anchored on the northwest block of the central 2x2. */
final class MotherAltarBlueprint implements ProjectionBlueprint {
    private static final String KEY = "projection.forbidden_hex.blueprint.black_goat_mother_altar";
    @SuppressWarnings("unchecked")
    private final List<ProjectionCell>[] tiers = new List[3];

    @Override
    public Component title() {
        return Component.translatable(KEY);
    }

    @Override
    public int variants() {
        return 3;
    }

    @Override
    public Component variantName(int variant) {
        return Component.translatable(KEY + ".variant", variant + 1);
    }

    @Override
    public synchronized List<ProjectionCell> cells(int variant) {
        if (tiers[variant] == null) {
            tiers[variant] = AkaishiGoatAltarTiersStructure.placementGuide(variant + 1).stream()
                    .map(MotherAltarBlueprint::cell).toList();
        }
        return tiers[variant];
    }

    private static ProjectionCell cell(GuideCell guide) {
        return new ProjectionCell(guide.offset(), guide.previewState(), BlockMatcher.local(guide::accepts),
                guide.buildOptions().stream().map(BuildOption::of).toList(), 0);
    }

    @Override
    public boolean rotatable() {
        return false;
    }

    @Override
    public ProjectionAnchor anchor(AnchorContext context) {
        BlockPos clicked = context.clicked();
        if (context.level().getBlockState(clicked).is(AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get())) {
            BlockPos primary = AkaishiGoatAltarTiersStructure.findPrimary(context.level(), clicked);
            return ProjectionAnchor.accept(primary == null ? clicked : primary);
        }
        return ProjectionAnchor.accept(clicked.relative(context.face()));
    }
}
