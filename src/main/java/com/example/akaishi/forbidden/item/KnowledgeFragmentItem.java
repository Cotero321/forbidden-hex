package com.example.akaishi.forbidden.item;

import com.example.akaishi.forbidden.codex.CodexDiscovery;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;


public final class KnowledgeFragmentItem extends Item {
    public KnowledgeFragmentItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer server)) return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
        var state = MagicStates.state(server);
        if (state == null) return InteractionResultHolder.fail(held);
        // 新词系统（2026-12-07）：按词表顺序抽未学的新词；指向词无需学习，不入池。
        var unknown = ReworkWordCatalog.all().stream()
                .filter(word -> word.category() != ReworkWordCatalog.Category.TARGET && !state.hasWord(word.id())).toList();
        if (unknown.isEmpty()) {
            server.displayClientMessage(Component.translatable("message.forbidden_hex.knowledge_fragment.exhausted"), true);
            return InteractionResultHolder.fail(held);
        }
        ReworkWordCatalog.Word word = unknown.get(server.getRandom().nextInt(unknown.size()));
        if (!state.unlockWord(word.id())) return InteractionResultHolder.fail(held);
        if (!server.getAbilities().instabuild) held.shrink(1);
        CodexDiscovery.learnFirstWord(server);
        server.displayClientMessage(Component.translatable("message.forbidden_hex.knowledge_fragment.learned",
                Component.literal(word.label())), true);
        return InteractionResultHolder.consume(held);
    }
}
