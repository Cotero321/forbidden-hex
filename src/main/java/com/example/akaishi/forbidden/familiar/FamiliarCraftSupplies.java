package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class FamiliarCraftSupplies {
    private FamiliarCraftSupplies() {}
    public static boolean supported(Recipe<?> recipe) {
        return recipe instanceof CraftingRecipe && (recipe.getClass()==ShapedRecipe.class || recipe.getClass()==ShapelessRecipe.class)
                && !recipe.isSpecial() && !recipe.getIngredients().isEmpty();
    }

    public static boolean select(ServerPlayer p,FamiliarEntity f,String key) {
        ResourceLocation id=ResourceLocation.tryParse(key);
        if(id==null) return false;
        var recipe=p.serverLevel().getRecipeManager().byKey(id).orElse(null);
        if(recipe==null || !supported(recipe) || !p.getRecipeBook().contains(recipe)) return false;
        f.soulState().text("supplyRecipe",id.toString());
        return true;
    }

    private record Unit(ItemStack sample,int chestSlot) {}
    static boolean collect(FamiliarEntity f,ServerPlayer p,Container chest) {
        var id=ResourceLocation.tryParse(f.soulState().text("supplyRecipe"));
        if(id==null) return false;
        var recipe=p.serverLevel().getRecipeManager().byKey(id).orElse(null);
        if(recipe==null || !supported(recipe) || !p.getRecipeBook().contains(recipe)) return false;
        List<Ingredient> needs=recipe.getIngredients().stream().filter(i->!i.isEmpty()).toList();
        if(needs.isEmpty() || needs.size()>9) return false;
        List<Unit> units=new ArrayList<>();
        for(int i=0;i<36;i++) units(units,p.getInventory().getItem(i),-1,needs);
        for(int i=0;i<chest.getContainerSize();i++) units(units,chest.getItem(i),i,needs);
        int[] assigned=new int[units.size()];
        Arrays.fill(assigned,-1);
        for(int i=0;i<needs.size();i++) {
            if(!assign(i,needs,units,assigned,new boolean[units.size()])) {
                var choices=needs.get(i).getItems();
                if(choices.length>0) p.displayClientMessage(Component.translatable("gui.forbidden_hex.familiar_info.book.short",choices[0].getHoverName()),false);
                return false;
            }
        }
        int[] quantities=new int[chest.getContainerSize()];
        for(int i=0;i<assigned.length;i++) if(assigned[i]>=0 && units.get(i).chestSlot>=0) quantities[units.get(i).chestSlot]++;
        var preview=new SimpleContainer(36);
        for(int i=0;i<36;i++) preview.setItem(i,p.getInventory().getItem(i).copy());
        int total=0;
        for(int i=0;i<quantities.length;i++) if(quantities[i]>0) {
            var stack=chest.getItem(i).copyWithCount(quantities[i]);
            FamiliarSupplyBooks.insert(preview,0,36,stack,false);
            if(!stack.isEmpty()) return false;
            total+=quantities[i];
        }
        if(total==0) return false;
        for(int i=0;i<quantities.length;i++) if(quantities[i]>0)
            FamiliarSupplyBooks.insert(p.getInventory(),0,36,chest.removeItem(i,quantities[i]),false);
        chest.setChanged();
        return true;
    }

    private static void units(List<Unit> units,ItemStack stack,int slot,List<Ingredient> needs) {
        if(stack.isEmpty() || needs.stream().noneMatch(i->i.test(stack))) return;
        for(int i=0;i<Math.min(stack.getCount(),needs.size());i++) units.add(new Unit(stack,slot));
    }

    // Reassign a flexible ingredient when another ingredient needs its only matching item.
    private static boolean assign(int need,List<Ingredient> needs,List<Unit> units,int[] assigned,boolean[] seen) {
        for(int i=0;i<units.size();i++) {
            if(seen[i] || !needs.get(need).test(units.get(i).sample)) continue;
            seen[i]=true;
            if(assigned[i]<0 || assign(assigned[i],needs,units,assigned,seen)) {
                assigned[i]=need; return true;
            }
        }
        return false;
    }
}
