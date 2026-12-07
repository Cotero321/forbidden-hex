package com.example.akaishi.forbidden.codex;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** A research entry with a stable save ID, prerequisites, staged prose and recipe references. */
public record CodexNode(ResourceLocation id, String family, boolean forbidden, float cog,
                        List<ResourceLocation> firstSeen, List<ResourceLocation> requiredNodes,
                        List<CodexStage> stages, List<CodexPage> pages, List<ResourceLocation> recipes,
                        CodexReward reward) {

    /** 节点显示名语言键 */
    public String nameKey() {
        return "codex.forbidden_hex.node." + id.getPath() + ".name";
    }

    /** 线索语言键：条件未满足时给"方向性"提示（他在暗示你该去哪、该碰什么） */
    public String hintKey() {
        return "codex.forbidden_hex.node." + id.getPath() + ".hint";
    }

    /** 某页的语言键 */
    public String pageKey(CodexPage page) {
        return "codex.forbidden_hex.node." + id.getPath() + "." + page.suffix();
    }

    /** 阶段总数 */
    public int stageCount() {
        return stages.size();
    }

    /** 是否可重复使用（学习完成后仍可反复触发） */
    public boolean repeatable() {
        return reward != null && reward.type() == CodexReward.Type.RITUAL;
    }
}
