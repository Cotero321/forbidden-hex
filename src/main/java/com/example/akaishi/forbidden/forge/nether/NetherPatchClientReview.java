package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.nether.worldgen.LayeredNetherPatchFeature;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Explicit fixture-only camera placements, then an ordinary interactive client until manually closed.
 * Each scene aims at an air-exposed face of the sampled block (or the nearest same block within SEARCH),
 * with a clear line of sight, waits for the section to compile, and hides HUD/tutorial/toasts while capturing.
 * A scene with no usable view is logged and skipped instead of stalling the review.
 */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID,value=Dist.CLIENT)
public final class NetherPatchClientReview {
    private static final Logger LOG=LoggerFactory.getLogger(NetherPatchClientReview.class);
    private static final int SEARCH=32,MIN_SETTLE=40,MAX_SETTLE=400;
    private static final int[] DISTANCES={3,2,4};
    private static final Direction[] FACES={Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST,Direction.UP,Direction.DOWN};
    private static volatile MinecraftServer owner;
    private static volatile boolean positioned,skipped;
    private static volatile BlockPos shot;
    private static JsonArray samples;
    private static int scene,ticks,skips;
    private static boolean finished;
    private static Boolean originalPause,originalHideGui;
    private record View(BlockPos block,Direction face,int distance,Vec3 eye,Vec3 aim){}
    private NetherPatchClientReview() { }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPatchReview")||event.phase!=TickEvent.Phase.END||finished)return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(server==null||mc.level==null||mc.player==null){if(owner!=null)stop(mc);return;}
        if(!owned(server)||(owner!=null&&owner!=server)){if(owner!=null)stop(mc);return;}
        if(mc.screen!=null||mc.getOverlay()!=null)return;
        if(samples==null){
            owner=server;originalPause=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;
            originalHideGui=mc.options.hideGui;mc.options.hideGui=true;
            mc.getTutorial().setStep(TutorialSteps.NONE);mc.getToasts().clear();
            var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var all=JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("patch-first.json"))).getAsJsonObject().getAsJsonArray("samples");
            samples=new JsonArray();
            var gen=(NoiseBasedChunkGenerator)java.util.Objects.requireNonNull(server.getLevel(Level.NETHER)).getChunkSource().getGenerator();
            var kinds=gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11D_SETTINGS)
                    ? List.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom","hanging_roots","thin_ash_layer","scree_rubble","dark_crust_lichen","dry_grass_tuft")
                    : gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11C_SETTINGS)
                    ? List.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom","hanging_roots")
                    : List.of("hanging_roots","brown_mushroom","sulfur_ore","quartz_ore","nether_gold_ore");
            for(String kind:kinds){
                for(var element:all)if(element.getAsJsonObject().get("kind").getAsString().equals(kind))samples.add(element);
            }
            if(samples.size()!=kinds.size())throw new IllegalStateException("Missing G11 scenes: expected "+kinds.size()+" got "+samples.size());
            position(mc,server);return;
        }
        if(skipped){skipped=false;skips++;next(mc,server);return;}
        if(!positioned||!mc.level.dimension().equals(Level.NETHER))return;
        mc.getToasts().clear();
        ticks++;
        var pos=shot;var dispatcher=mc.levelRenderer.getChunkRenderDispatcher();
        boolean ready=pos!=null&&dispatcher!=null&&mc.levelRenderer.isChunkCompiled(pos)&&dispatcher.isQueueEmpty();
        if(ticks<MIN_SETTLE||(!ready&&ticks<MAX_SETTLE))return;
        String kind=samples.get(scene).getAsJsonObject().get("kind").getAsString();
        int waited=ticks;
        Screenshot.grab(mc.gameDirectory,"g11-"+kind+"-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),message->
                LOG.info("NETHER_G11_CAPTURE {} {} settle_ticks={} compiled={}",kind,message.getString(),waited,ready));
        next(mc,server);
    }

    private static void next(Minecraft mc,MinecraftServer server){
        scene++;ticks=0;
        if(scene==samples.size()){
            stop(mc);LOG.info("NETHER_G11_CLIENT_COMPLETE scenes={} skipped={} interactive=true",samples.size(),skips);
        } else position(mc,server);
    }

    private static void position(Minecraft mc,MinecraftServer server){
        positioned=false;shot=null;var sample=samples.get(scene).getAsJsonObject();var id=mc.player.getUUID();
        var target=new BlockPos(sample.get("x").getAsInt(),sample.get("y").getAsInt(),sample.get("z").getAsInt());
        String kind=sample.get("kind").getAsString();
        server.execute(()->{
            if(owner!=server||!owned(server))return;
            var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));var player=java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(id));
            level.getChunk(target.getX()>>4,target.getZ()>>4);
            var view=findView(level,player,target,level.getBlockState(target).getBlock());
            if(view==null){
                LOG.warn("NETHER_G11_SKIP kind={} target={} reason=no_air_exposed_face_with_clear_line_of_sight search={}",kind,target,SEARCH);
                skipped=true;return;
            }
            double dx=view.aim().x-view.eye().x,dy=view.aim().y-view.eye().y,dz=view.aim().z-view.eye().z;
            float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz)),pitch=(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
            player.setGameMode(GameType.CREATIVE);player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,24000,0,false,false));
            player.teleportTo(level,view.eye().x,view.eye().y-1.62,view.eye().z,yaw,pitch);
            player.getAbilities().flying=true;player.onUpdateAbilities();
            int slot=0;for(String herb:List.of("hellroot","parasitic_vine","ember_moss","glint_weed"))player.getInventory().setItem(slot++,new ItemStack(BrewingPlants.seed(herb),16));
            player.inventoryMenu.broadcastChanges();
            shot=view.block();positioned=true;
            LOG.info("NETHER_G11_CAMERA kind={} target={} shot={} substitute={} face={} distance={} eye={},{},{}",kind,target,view.block(),!view.block().equals(target),
                    view.face(),view.distance(),view.eye().x,view.eye().y,view.eye().z);
        });
    }

    /** Nearest same block first; camera on the face normal of an air-exposed face; ray must hit that block first. */
    private static View findView(ServerLevel level,ServerPlayer player,BlockPos target,Block block){
        List<BlockPos> candidates=new ArrayList<>();
        for(var p:BlockPos.betweenClosed(target.offset(-SEARCH,-SEARCH,-SEARCH),target.offset(SEARCH,SEARCH,SEARCH)))
            if(level.isLoaded(p)&&level.getBlockState(p).is(block))candidates.add(p.immutable());
        candidates.sort(Comparator.comparingDouble(p->p.distSqr(target)));
        for(var pos:candidates){
            var shape=level.getBlockState(pos).getShape(level,pos);
            var aim=shape.isEmpty()?Vec3.atCenterOf(pos):shape.bounds().getCenter().add(pos.getX(),pos.getY(),pos.getZ());
            for(int r:DISTANCES)for(var face:FACES){
                var neighbor=pos.relative(face);
                if(!level.isLoaded(neighbor)||!level.getBlockState(neighbor).isAir())continue;
                var eye=Vec3.atCenterOf(pos).add(face.getStepX()*(r+.5),face.getStepY()*(r+.5),face.getStepZ()*(r+.5));
                double feet=eye.y-1.62;
                var box=new AABB(eye.x-.3,feet,eye.z-.3,eye.x+.3,feet+1.8,eye.z+.3);
                if(!level.noCollision(box)||level.containsAnyLiquid(box))continue;
                var hit=level.clip(new ClipContext(eye,aim,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,player));
                if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos))continue;
                return new View(pos,face,r,eye,aim);
            }
        }
        return null;
    }

    private static boolean owned(MinecraftServer server){var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();var n=server.getLevel(Level.NETHER);
        return (root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11"))||root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11f")))&&n!=null&&n.getSeed()==20261112L&&n.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen&&LayeredNetherPatchFeature.supports(gen);}
    private static void stop(Minecraft mc){
        if(originalPause!=null)mc.options.pauseOnLostFocus=originalPause;
        if(originalHideGui!=null)mc.options.hideGui=originalHideGui;
        owner=null;finished=true;
    }
}