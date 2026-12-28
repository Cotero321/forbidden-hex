package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.api.magic.MagicServices;
import com.example.akaishi.forbidden.magic.table.MagicWord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * 粉笔：右键地面，把粉笔线放进某个核心的 12 个合法槽位之一。非法位置不放置，因此粉笔本身不需要任何扫描。
 * 对着已有粉笔线使用会原位换色。
 */
public final class RitualChalkItem extends Item {
    private final RitualCategory category;

    public RitualChalkItem(RitualCategory category, Properties properties) {
        super(properties);
        this.category = category;
    }

    public RitualCategory category() {
        return category;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockState clicked = level.getBlockState(context.getClickedPos());
        BlockPos target = clicked.getBlock() instanceof RitualChalkBlock
                ? context.getClickedPos() : context.getClickedPos().relative(context.getClickedFace());
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        if (player != null && (!level.mayInteract(player, target) || !player.mayBuild())) return InteractionResult.FAIL;

        BlockPos core = RitualStructure.findCoreForChalk(level, target);
        if (core == null) {
            if (player != null) player.displayClientMessage(Component.translatable("ritual.forbidden_hex.chalk.invalid_slot"), true);
            return InteractionResult.FAIL;
        }
        BlockState existing = level.getBlockState(target);
        boolean recoloring = existing.getBlock() instanceof RitualChalkBlock;
        boolean written = !recoloring || existing.getValue(RitualChalkBlock.WRITTEN);
        BlockState chalk = RitualContent.chalkBlock(category).defaultBlockState()
                .setValue(RitualProperties.CATEGORY, category).setValue(RitualChalkBlock.WRITTEN, written);
        if ((!existing.isAir() && !recoloring) || !chalk.canSurvive(level, target)) return InteractionResult.FAIL;
        if (recoloring && existing.getValue(RitualProperties.CATEGORY) == category) {
            return InteractionResult.CONSUME;
        }
        if (!level.setBlock(target, chalk, 3)) return InteractionResult.FAIL;
        if (!recoloring) {
            if (!(level.getBlockEntity(target) instanceof RitualChalkBlockEntity mark)) {
                level.setBlock(target, existing, 3);
                return InteractionResult.FAIL;
            }
            mark.inscribe(chooseWord(level, target, player), core);
        }
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                        SoundEvents.SAND_PLACE, target, 0.8F, 1.1F));
        if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    /** Inscribes chalk placed by a projection build the same way {@link #useOn} inscribes hand-drawn chalk. */
    public static void inscribePlaced(Level level, BlockPos target, Player player) {
        BlockPos core = RitualStructure.findCoreForChalk(level, target);
        if (core != null && level.getBlockEntity(target) instanceof RitualChalkBlockEntity mark) {
            mark.inscribe(chooseWord(level, target, player), core);
        }
    }

    private static String chooseWord(Level level, BlockPos target, Player player) {
        if (player == null) return "";
        List<String> learned = MagicServices.get().unlockedWords(player).stream().filter(MagicWord::exists).toList();
        if (learned.isEmpty()) return "";
        List<String> preferred = new ArrayList<>(learned);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = target.relative(direction);
            if (level.hasChunkAt(neighbor) && level.getBlockState(neighbor).getBlock() instanceof RitualChalkBlock
                    && level.getBlockEntity(neighbor) instanceof RitualChalkBlockEntity mark) {
                preferred.remove(mark.wordId());
            }
        }
        List<String> pool = preferred.isEmpty() ? learned : preferred;
        return pool.get(level.random.nextInt(pool.size()));
    }
}
