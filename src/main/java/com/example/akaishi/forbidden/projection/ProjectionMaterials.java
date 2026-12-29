package com.example.akaishi.forbidden.projection;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared preview and build policy. No world writes, inventory mutations or placement callbacks. */
public final class ProjectionMaterials {
    private ProjectionMaterials() {}

    public record Choice(ProjectionCell cell, BuildOption option) {}

    public record Requirement(Item item, int count, int have) {
        public int missing() {
            return Math.max(0, count - have);
        }
    }

    /** Only a complete plan can be committed. Manual cells have no option available in this game mode. */
    public record Plan(List<Choice> choices, List<Requirement> requirements, Map<Block, Integer> manual) {
        public boolean ready() {
            return manual.isEmpty() && requirements.stream().allMatch(row -> row.missing() == 0);
        }
    }

    /** Count exactly the slots that the server can spend. */
    public static Map<Item, Integer> inventoryCounts(Inventory inventory) {
        Map<Item, Integer> counts = new HashMap<>();
        for (var slots : List.of(inventory.items, inventory.offhand)) {
            for (var stack : slots) {
                if (!stack.isEmpty()) counts.merge(stack.getItem(), stack.getCount(), ProjectionMaterials::sum);
            }
        }
        return counts;
    }

    /** Stable bottom-up traversal, preserving blueprint order within each layer. */
    public static Plan allocate(List<ProjectionCell> unmatched, Map<Item, Integer> inventory, boolean free) {
        var cells = new ArrayList<>(unmatched);
        cells.sort(Comparator.comparingInt(cell -> cell.offset().getY()));
        var spare = new HashMap<>(inventory);
        var required = new LinkedHashMap<Item, Integer>();
        var manual = new LinkedHashMap<Block, Integer>();
        var choices = new ArrayList<Choice>(cells.size());
        for (ProjectionCell cell : cells) {
            BuildOption first = null;
            BuildOption chosen = null;
            for (BuildOption option : cell.options()) {
                if (free) {
                    chosen = option;
                    break;
                }
                if (!option.survivalBuildable()) continue;
                if (first == null) first = option;
                int left = spare.getOrDefault(option.cost(), 0);
                if (left >= option.count()) {
                    spare.put(option.cost(), left - option.count());
                    chosen = option;
                    break;
                }
            }
            if (chosen != null) choices.add(new Choice(cell, chosen));
            // An unfilled cell quotes its first eligible option. Do not reserve a partial stack that a
            // later cell can actually use. Comparing totals once deducts any remaining stock just once.
            BuildOption quote = chosen != null ? chosen : first;
            if (quote == null) manual.merge(cell.preview().getBlock(), 1, Integer::sum);
            else if (!free) required.merge(quote.cost(), quote.count(), ProjectionMaterials::sum);
        }
        var requirements = required.entrySet().stream()
                .map(e -> new Requirement(e.getKey(), e.getValue(), inventory.getOrDefault(e.getKey(), 0)))
                .toList();
        return new Plan(List.copyOf(choices), requirements, Collections.unmodifiableMap(manual));
    }

    private static int sum(int a, int b) {
        return (int) Math.min(Integer.MAX_VALUE, (long) a + b);
    }
}
