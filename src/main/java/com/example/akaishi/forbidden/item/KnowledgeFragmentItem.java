package com.example.akaishi.forbidden.item;

import com.example.akaishi.forbidden.codex.CodexDiscovery;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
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
        int magicLevel = state.level();
        int familiarTier = magicLevel < 3 ? magicLevel : magicLevel < 5 ? 3 : 4;
        var candidates = ReworkWordCatalog.all().stream()
                .filter(word -> word.category() != ReworkWordCatalog.Category.TARGET && !state.hasWord(word.id()))
                .map(word -> WeightedEntry.wrap(word, weight(word.unlockTier() - familiarTier)))
                .toList();
        var selection = WeightedRandom.getRandomItem(server.getRandom(), candidates);
        if (selection.isEmpty()) {
            server.displayClientMessage(Component.translatable("message.forbidden_hex.knowledge_fragment.exhausted"), true);
            return InteractionResultHolder.fail(held);
        }
        ReworkWordCatalog.Word word = selection.get().getData();
        if (!state.unlockWord(word.id())) return InteractionResultHolder.fail(held);
        if (!server.getAbilities().instabuild) held.shrink(1);
        CodexDiscovery.learnFirstWord(server);
        server.displayClientMessage(Component.translatable("message.forbidden_hex.knowledge_fragment.learned",
                Component.literal(word.label())), true);
        return InteractionResultHolder.consume(held);
    }

    private static int weight(int tiersAhead) {
        if (tiersAhead <= 0) return 8;
        if (tiersAhead == 1) return 4;
        if (tiersAhead == 2) return 2;
        return 1;
    }
}
