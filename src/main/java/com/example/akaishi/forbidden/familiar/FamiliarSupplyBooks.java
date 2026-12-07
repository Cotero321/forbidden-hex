package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.eventbus.api.Event;
import java.util.Arrays;
import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

final class FamiliarSupplyBooks {
    static final ThreadLocal<Boolean> CHECKING_ACCESS = ThreadLocal.withInitial(() -> false);
    private FamiliarSupplyBooks() {}

    private static CompoundTag data(FamiliarEntity f) { return f.soulState().section("supplyBooks"); }
    private static String dimension(ServerPlayer p) { return p.level().dimension().location().toString(); }
    private static boolean match(ItemStack a, ItemStack b) { return !a.isEmpty() && !b.isEmpty() && ItemStack.isSameItemSameTags(a,b); }
    private static boolean ready(FamiliarEntity f, FamiliarBookSkill skill) {
        return f.hasEquippedSkill(skill) && FamiliarTemplateSkillService.canUseNeeds(f) && f.sourceEnergy() >= skill.cost()
                && f.soulState().ready(skill.id(), FamiliarSoulBudget.now(f));
    }
    private static void spend(FamiliarEntity f, FamiliarBookSkill skill) {
        f.setSourceEnergy(f.sourceEnergy()-skill.cost(), f.sourceEnergyCapacity());
        f.soulState().time(skill.id(), FamiliarSoulBudget.now(f)+skill.cooldownTicks());
    }

    /**
     * {@code probe} posts a real RightClickBlock so claim/protection mods can veto. Only player-issued commands probe;
     * passive and job ticks would otherwise fire fake clicks every few ticks (claim spam, AncientTreasure survey).
     */
    private static boolean accessible(ServerPlayer owner, BlockPos pos, boolean probe) {
        if (pos == null || owner.isSpectator() || !owner.level().hasChunkAt(pos)
                || !owner.level().mayInteract(owner,pos) || !owner.level().getWorldBorder().isWithinBounds(pos)
                || !pos.closerToCenterThan(owner.position(),12.5)) return false;
        Vec3 center = Vec3.atCenterOf(pos);
        var hit = owner.level().clip(new ClipContext(owner.getEyePosition(),center,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,owner));
        if (!hit.getBlockPos().equals(pos)) return false;
        if (!probe) return true;
        CHECKING_ACCESS.set(true);
        try {
            var event = ForgeHooks.onRightClickBlock(owner, InteractionHand.MAIN_HAND, pos, hit);
            return !event.isCanceled() && event.getUseBlock()!=Event.Result.DENY;
        } finally { CHECKING_ACCESS.remove(); }
    }

    private static Container chest(ServerPlayer owner, BlockPos pos) { return chest(owner,pos,false); }

    private static Container chest(ServerPlayer owner, BlockPos pos, boolean probe) {
        if (!accessible(owner,pos,probe) || !(owner.level().getBlockEntity(pos) instanceof ChestBlockEntity box)
                || !box.canOpen(owner) || ChestBlock.isChestBlockedAt(owner.level(),pos)) return null;
        var state = owner.level().getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock block)) return null;
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!owner.level().hasChunkAt(other) || !owner.level().mayInteract(owner,other)
                    || !(owner.level().getBlockEntity(other) instanceof ChestBlockEntity second) || !second.canOpen(owner)) return null;
        }
        return ChestBlock.getContainer(block,state,owner.level(),pos,false);
    }

    static int space(Container dest, int start, int end, ItemStack sample, boolean existingOnly) {
        int free = 0;
        for (int i=start;i<end;i++) {
            var stack=dest.getItem(i);
            if (dest.canPlaceItem(i,sample) && (match(stack,sample) || stack.isEmpty() && !existingOnly))
                free += Math.max(0, Math.min(sample.getMaxStackSize(),dest.getMaxStackSize())-stack.getCount());
        }
        return free;
    }

    static void insert(Container dest, int start, int end, ItemStack cargo, boolean existingOnly) {
        for (int pass=0;pass<(existingOnly?1:2);pass++) {
            for (int i=start;i<end && !cargo.isEmpty();i++) {
                ItemStack stack=dest.getItem(i);
                if (pass==0 ? !match(stack,cargo) : !stack.isEmpty()) continue;
                if (!dest.canPlaceItem(i,cargo)) continue;
                int n=Math.min(cargo.getCount(),Math.min(cargo.getMaxStackSize(),dest.getMaxStackSize())-stack.getCount());
                if (n<=0) continue;
                if (stack.isEmpty()) dest.setItem(i,cargo.split(n));
                else { stack.grow(n); cargo.shrink(n); }
                dest.setChanged();
            }
        }
    }

    private static ItemStack extract(Container from, int start, int end, ItemStack sample, int limit) {
        int n=0;
        for (int i=start;i<end && n<limit;i++) if (match(from.getItem(i),sample)) {
            n+=from.removeItem(i,limit-n).getCount();
        }
        if(n>0) from.setChanged();
        return n==0 ? ItemStack.EMPTY : sample.copyWithCount(n);
    }

    private static int count(Container c, ItemStack sample) {
        int n=0;
        for (int i=0;i<c.getContainerSize();i++) if(match(c.getItem(i),sample)) n+=c.getItem(i).getCount();
        return n;
    }

    static boolean execute(FamiliarEntity f, ServerPlayer p, FamiliarBookSkill skill, BlockPos pos, Entity target) {
        var state=data(f);
        var sample=p.getOffhandItem();
        if (!f.hasEquippedSkill(skill) || working(f) || FamiliarCombatCommands.busy(f) || FamiliarFieldSkills.working(f)) return false;
        if (skill==CHEST_INDEX && pos!=null && (sample.isEmpty() || p.isShiftKeyDown())) {
            return register(f,p,pos);
        }
        if (skill==RATION_DELIVERY) {
            if (!sample.isEdible() || !register(f,p,pos)) return false;
            state.put("food",sample.copyWithCount(1).save(new CompoundTag()));
            return true;
        }
        if (!ready(f,skill)) return false;
        boolean success = switch(skill) {
            case FETCH_ITEM -> fetch(f,p,target);
            case SORT_CHEST -> {
                Container box=chest(p,pos,true);
                if (box==null || sample.isEmpty()) yield false;
                int limit=Math.min(16,space(box,0,box.getContainerSize(),sample,true));
                ItemStack moved=extract(p.getInventory(),9,36,sample,limit);
                boolean any=!moved.isEmpty();
                insert(box,0,box.getContainerSize(),moved,true);
                if (!moved.isEmpty()) p.getInventory().placeItemBackInInventory(moved);
                yield any;
            }
            case CHEST_INDEX -> query(f,p,sample);
            case FURNACE_TENDER -> {
                var lit=net.minecraft.world.level.block.AbstractFurnaceBlock.LIT;
                var ovenState=p.level().getBlockState(pos);
                // Modded furnaces may extend the block entity without the vanilla LIT property.
                if (!accessible(p,pos,true) || !(p.level().getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity oven)
                        || !oven.canOpen(p) || !ovenState.hasProperty(lit) || !ovenState.getValue(lit)
                        || !oven.canPlaceItem(1,sample)) yield false;
                // Vanilla accepts a single empty bucket in the fuel slot.
                int limit=sample.is(Items.BUCKET) ? 1 : Math.min(4,space(oven,1,2,sample,false));
                var fuel=extract(p.getInventory(),9,36,sample,limit);
                boolean any=!fuel.isEmpty();
                insert(oven,1,2,fuel,false);
                if (!fuel.isEmpty()) p.getInventory().placeItemBackInInventory(fuel);
                yield any;
            }
            case PACK_RUN -> startRoute(f,p,pos,sample);
            case CRAFT_SUPPLIES -> {
                Container box=chest(p,pos,true);
                yield box!=null && FamiliarCraftSupplies.collect(f,p,box);
            }
            default -> false;
        };
        if (success && skill!=PACK_RUN && skill!=FETCH_ITEM) spend(f,skill);
        return success;
    }

    private static boolean register(FamiliarEntity f, ServerPlayer p, BlockPos pos) {
        if (chest(p,pos,true)==null) return false;
        var s=data(f);
        long[] old=s.getString("storeDim").equals(dimension(p)) ? s.getLongArray("stores") : new long[0];
        var next=java.util.stream.LongStream.concat(Arrays.stream(old).filter(x->x!=pos.asLong()),java.util.stream.LongStream.of(pos.asLong())).toArray();
        s.putLongArray("stores",Arrays.copyOfRange(next,Math.max(0,next.length-3),next.length));
        s.putString("storeDim",dimension(p));
        p.displayClientMessage(Component.translatable("gui.forbidden_hex.familiar_info.book.registered",pos.toShortString()),true);
        return true;
    }

    private static BlockPos nearestStock(FamiliarEntity f, ServerPlayer p, ItemStack sample) {
        if(sample.isEmpty() || !dimension(p).equals(data(f).getString("storeDim"))) return null;
        BlockPos best=null; double distance=Double.MAX_VALUE;
        for(long key:data(f).getLongArray("stores")) {
            var pos=BlockPos.of(key); var box=chest(p,pos);
            double d=pos.distToCenterSqr(p.position());
            if(box!=null && d<distance && count(box,sample)>0) {best=pos;distance=d;}
        }
        return best;
    }
    private static boolean query(FamiliarEntity f,ServerPlayer p,ItemStack sample) {
        var pos=nearestStock(f,p,sample);
        if(pos==null) return false;
        var box=chest(p,pos); if(box==null) return false;
        p.displayClientMessage(Component.translatable("gui.forbidden_hex.familiar_info.book.stock",pos.toShortString(),count(box,sample)),true);
        return true;
    }

    static boolean awaitingDestination(FamiliarEntity f) { return data(f).getLong("pickUntil")>FamiliarSoulBudget.now(f); }
    static boolean working(FamiliarEntity f) { return data(f).contains("job"); }

    private static boolean startRoute(FamiliarEntity f,ServerPlayer p,BlockPos pos,ItemStack sample) {
        var s=data(f);
        Container box=chest(p,pos,true);
        if(box==null || sample.isEmpty()) return false;
        if(!awaitingDestination(f) || !dimension(p).equals(s.getString("dim"))) {
            if(count(box,sample)==0) return false;
            s.putLong("start",pos.asLong()); s.putString("dim",dimension(p)); s.putLong("pickUntil",FamiliarSoulBudget.now(f)+300);
            return true;
        }
        s.remove("pickUntil");
        var start=BlockPos.of(s.getLong("start"));
        Container source=chest(p,start);
        if(source==null || start.equals(pos) || start.distSqr(pos)>144 || count(source,sample)==0
                || space(box,0,box.getContainerSize(),sample,false)==0) return false;
        if (p.level().getBlockState(start).getValue(ChestBlock.TYPE)!=ChestType.SINGLE
                && start.relative(ChestBlock.getConnectedDirection(p.level().getBlockState(start))).equals(pos)) return false;
        s.putLong("end",pos.asLong());
        begin(f,p,PACK_RUN,sample);
        return true;
    }

    private static boolean fetch(FamiliarEntity f, ServerPlayer p, Entity target) {
        if (!(target instanceof ItemEntity drop) || !ownDrop(drop,p) || f.distanceToSqr(drop)>64
                || space(p.getInventory(),0,36,drop.getItem(),false)==0) return false;
        data(f).putUUID("drop",drop.getUUID());
        begin(f,p,FETCH_ITEM,drop.getItem());
        return true;
    }

    private static boolean ownDrop(ItemEntity item, ServerPlayer owner) {
        // The thrower and exclusive pickup target are separate vanilla fields.
        if (!item.isAlive() || item.hasPickUpDelay() || item.getOwner()!=owner) return false;
        var tag=item.saveWithoutId(new CompoundTag());
        return !tag.hasUUID("Owner") || owner.getUUID().equals(tag.getUUID("Owner"));
    }

    private static void begin(FamiliarEntity f,ServerPlayer p,FamiliarBookSkill skill,ItemStack sample) {
        var s=data(f);
        s.putString("dim",dimension(p)); s.putLong("until",FamiliarSoulBudget.now(f)+300);
        s.putString("job",skill.id());s.put("sample",sample.copyWithCount(1).save(new CompoundTag()));
    }
    private static boolean approach(FamiliarEntity f, Vec3 point) {
        if (f.distanceToSqr(point)<6.25) return true;
        f.getNavigation().moveTo(point.x,point.y,point.z,1.15);
        return false;
    }

    static void tick(FamiliarEntity f,ServerPlayer p) {
        if (f.tickCount%5!=0) return;
        var s=data(f);
        if (working(f)) { advance(f,p,s); return; }
        if (f.mode()!=FamiliarMode.FOLLOW || f.bookCombatLocked() || f.distanceToSqr(p)>36
                || FamiliarCombatCommands.busy(f) || FamiliarFieldSkills.working(f)) return;
        if (ready(f,TORCH_SUPPLY)) {
            var hand=p.getOffhandItem();
            if ((hand.is(Items.TORCH) || hand.is(Items.SOUL_TORCH)) && hand.getCount()<=3) {
                var more=extract(p.getInventory(),9,36,hand,16-hand.getCount());
                if (!more.isEmpty()) { hand.grow(more.getCount()); p.getInventory().setChanged(); spend(f,TORCH_SUPPLY); }
            }
        }
        if (f.tickCount%20!=0 || !ready(f,RATION_DELIVERY) || p.getFoodData().getFoodLevel()>8) return;
        var food=ItemStack.of(s.getCompound("food"));
        if(!food.isEdible() || space(p.getInventory(),0,36,food,false)==0) return;
        var pos=nearestStock(f,p,food);
        if(pos!=null) { s.putLong("start",pos.asLong()); begin(f,p,RATION_DELIVERY,food); }
    }

    private static void advance(FamiliarEntity f,ServerPlayer p,CompoundTag s) {
        FamiliarBookSkill skill=FamiliarBookSkill.byId(s.getString("job"));
        ItemStack cargo=ItemStack.of(s.getCompound("cargo"));
        var sample=ItemStack.of(s.getCompound("sample"));
        if (skill==null || sample.isEmpty() || !f.hasEquippedSkill(skill) || f.mode()!=FamiliarMode.FOLLOW || f.bookCombatLocked()
                || FamiliarSoulBudget.now(f)>s.getLong("until") || !dimension(p).equals(s.getString("dim"))) {
            refund(f,p,s,cargo,skill); return;
        }
        if (!cargo.isEmpty()) {
            Container dest=p.getInventory(); int end=36; Vec3 point=p.position();
            if(skill==PACK_RUN) {
                var pos=BlockPos.of(s.getLong("end")); dest=chest(p,pos); point=Vec3.atCenterOf(pos);
                if(dest==null) {refund(f,p,s,cargo,skill);return;} end=dest.getContainerSize();
            }
            if (!approach(f,point)) return;
            insert(dest,0,end,cargo,false);
            refund(f,p,s,cargo,skill);
            return;
        }
        if (!ready(f,skill)) { finish(s); return; }
        if(skill==FETCH_ITEM) {
            Entity e=s.hasUUID("drop") ? p.serverLevel().getEntity(s.getUUID("drop")) : null;
            if (!(e instanceof ItemEntity item) || !ownDrop(item,p) || !match(item.getItem(),sample) || p.distanceToSqr(e)>144) { finish(s); return; }
            if (!approach(f,item.position())) return;
            int take=Math.min(8,space(p.getInventory(),0,36,sample,false));
            var rest=item.getItem().copy(); cargo=rest.split(take);
            if(rest.isEmpty()) item.discard(); else item.setItem(rest);
        } else {
            var start=BlockPos.of(s.getLong("start")); var box=chest(p,start);
            if(box==null) {finish(s); return;}
            if(!approach(f,Vec3.atCenterOf(start))) return;
            int limit=1;
            if(skill==PACK_RUN) {
                var dest=chest(p,BlockPos.of(s.getLong("end")));
                limit=dest==null?0:Math.min(16,space(dest,0,dest.getContainerSize(),sample,false));
            }
            cargo=extract(box,0,box.getContainerSize(),sample,limit);
        }
        if(cargo.isEmpty()) {finish(s);return;}
        s.put("cargo",cargo.save(new CompoundTag())); spend(f,skill);
    }

    private static void refund(FamiliarEntity f,ServerPlayer p,CompoundTag s,ItemStack cargo,FamiliarBookSkill skill) {
        if (!cargo.isEmpty() && (skill==PACK_RUN || skill==RATION_DELIVERY) && dimension(p).equals(s.getString("dim"))) {
            var source=chest(p,BlockPos.of(s.getLong("start")));
            if(source!=null) insert(source,0,source.getContainerSize(),cargo,false);
        }
        if (!cargo.isEmpty()) insert(p.getInventory(),0,36,cargo,false);
        // Nowhere left to put it: vanilla drops the remainder at the owner instead of retrying every 5 ticks.
        if (!cargo.isEmpty()) p.getInventory().placeItemBackInInventory(cargo);
        finish(s);
    }
    private static void finish(CompoundTag s) {
        s.remove("job");s.remove("cargo");s.remove("drop");s.remove("pickUntil");s.remove("sample");
    }
}
