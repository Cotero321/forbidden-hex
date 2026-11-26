package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

/** Opt-in natural FULL chunks, not a manual feature placement or a benchmark. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID)
public final class NetherPatchServerProbe {
    private NetherPatchServerProbe() { }
    @SubscribeEvent public static void started(ServerStartedEvent event) throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPatchProbe"))return;
        var server=event.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11"))||root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11f")),"Unrelated G11 fixture");
        var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed()==20261112L&&level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,"Wrong G11 seed/generator");
        var gen=(NoiseBasedChunkGenerator)level.getChunkSource().getGenerator();
        check(LayeredNetherPatchFeature.supports(gen),"Wrong saved G11 settings/source");
        boolean lowerHeight=LowerNetherDecoration.enabled(gen);
        boolean transition=gen.stable(NetherWorldgen.G11F_SETTINGS);
        boolean scrub=transition||gen.stable(NetherWorldgen.G11E_SETTINGS);
        boolean groundcover=scrub||gen.stable(NetherWorldgen.G11D_SETTINGS);
        boolean vegetation=groundcover||gen.stable(NetherWorldgen.G11C_SETTINGS);
        String biomePrefix=transition?"nether/g11f_v1/":scrub?"nether/g11e_v1/":groundcover?"nether/g11d_v1/":vegetation?"nether/g11c_v1/":"nether/g11_v1/";
        server.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0,server);
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
        server.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false,server);
        var out=root.getParent().getParent();var first=out.resolve("patch-first.json");boolean restart=Files.exists(first);
        var planner=NetherPlanningContext.forG11(gen,level.getChunkSource().randomState());
        JsonArray sites;
        if(restart)sites=JsonParser.parseString(Files.readString(first)).getAsJsonObject().getAsJsonArray("sites");
        else {
            sites=new JsonArray();Set<String> missing=new LinkedHashSet<>(List.of("ashen_meadow","duskroot_woodland","cinder_hills","soullight_hollows","obsidian_tables","ash_caverns","rootbound_caves","sulfur_rifts"));
            if(lowerHeight)missing.addAll(List.of("vanilla:nether_wastes","vanilla:soul_sand_valley","vanilla:crimson_forest","vanilla:warped_forest","vanilla:basalt_deltas"));
            var sampler=level.getChunkSource().randomState().sampler();
            // Noise queries only until a target is selected. No distant chunks requested during the search.
            for(int ring=0;ring<=128&&!missing.isEmpty();ring++)for(int dz=-ring;dz<=ring&&!missing.isEmpty();dz++)for(int dx=-ring;dx<=ring&&!missing.isEmpty();dx++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring)continue;
                int x=dx*64+8,z=dz*64+8;
                for(int y:new int[]{64,160}){
                    var holder=gen.getBiomeSource().getNoiseBiome(x>>2,y>>2,z>>2,sampler);
                    var key=holder.unwrapKey().orElseThrow().location();String prefix=biomePrefix;
                    String role;
                    if(key.getNamespace().equals("forbidden_hex")&&key.getPath().startsWith(prefix))role=key.getPath().substring(prefix.length());
                    else if(lowerHeight&&y<128&&key.getNamespace().equals("minecraft"))role="vanilla:"+key.getPath();
                    else continue;
                    if(!missing.contains(role))continue;
                    var masks=NetherEcologyReservations.forChunk(planner,new ChunkPos(x>>4,z>>4));
                    if(masks.stream().anyMatch(m->m.contains(new BlockPos(x,y,z))))continue;
                    var site=new JsonObject();site.addProperty("role",role);site.addProperty("x",x);site.addProperty("z",z);site.addProperty("upper",y>=128);sites.add(site);missing.remove(role);
                }
            }
            check(missing.isEmpty(),"No bounded biome sites: "+missing);
        }
        Set<ChunkPos> selected=new TreeSet<>(Comparator.comparingInt((ChunkPos c)->c.x).thenComparingInt(c->c.z));
        for(var entry:sites){var site=entry.getAsJsonObject();int cx=site.get("x").getAsInt()>>4,cz=site.get("z").getAsInt()>>4;
            for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++)selected.add(new ChunkPos(cx+x,cz+z));}
        for(var cp:selected){level.getChunk(cp.x,cp.z);org.slf4j.LoggerFactory.getLogger(NetherPatchServerProbe.class).info("NETHER_G11_FULL {}",cp);}
        Map<Block,String> tracked=new HashMap<>();
        Set<Block> conversionHerbs=new HashSet<>();
        for(String herb:BrewingPlants.HERBS){var crop=BrewingPlants.crop(herb);conversionHerbs.add(crop);tracked.put(crop,herb);}
        tracked.put(Blocks.HANGING_ROOTS,"hanging_roots");tracked.put(Blocks.BROWN_MUSHROOM,"brown_mushroom");tracked.put(Blocks.RED_MUSHROOM,"red_mushroom");
        tracked.put(ForbiddenOres.SULFUR_ORE.get(),"sulfur_ore");tracked.put(Blocks.NETHER_QUARTZ_ORE,"quartz_ore");tracked.put(Blocks.NETHER_GOLD_ORE,"nether_gold_ore");tracked.put(com.example.akaishi.forbidden.nether.NetherTerrainBlocks.NETHER_SULFUR_ORE.get(),"sulfur_ore");tracked.put(com.example.akaishi.forbidden.nether.NetherTerrainBlocks.QUARTZ_CINDERSTONE.get(),"quartz_ore");tracked.put(com.example.akaishi.forbidden.nether.NetherTerrainBlocks.FOSSIL_CINDERSTONE.get(),"fossil_cinderstone");
        Set<String> newVegetation=Set.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom");
        if(vegetation)for(var supplier:NetherVegetation.all()){
            var block=supplier.get();String name=BuiltInRegistries.BLOCK.getKey(block).getPath().substring("forbidden_hex_".length());
            if(newVegetation.contains(name))tracked.put(block,name);
        }
        if(groundcover)for(var supplier:com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.all()){
            var block=supplier.get();tracked.put(block,BuiltInRegistries.BLOCK.getKey(block).getPath().substring("forbidden_hex_".length()));
        }
        if(scrub)for(var supplier:com.example.akaishi.forbidden.nether.scrub.NetherScrub.all()){var block=supplier.get();tracked.put(block,BuiltInRegistries.BLOCK.getKey(block).getPath().substring("forbidden_hex_".length()));}
        Map<String,Integer> counts=new TreeMap<>(),vanillaLowerCounts=new TreeMap<>();Map<String,Map<String,Integer>> biomeCounts=new TreeMap<>();Map<String,JsonObject> samples=new TreeMap<>();
        Map<String,Integer> fossilLower=new TreeMap<>(),fossilOtherBiomes=new TreeMap<>(); // batch2b: lower fossil_cinderstone by biome / in-chunk bone adjacency
        var digest=MessageDigest.getInstance("SHA-256");int divider=0,plants=0,reservations=0,legacyEnvelopeOnly=0;long states=0;
        for(var cp:selected){var chunk=level.getChunk(cp.x,cp.z);
            // Same masks the production features write against (G11f with per-chunk passages / G14: real structure pieces).
            // The older planning envelope is kept only to count, not hide, patches that fall inside it.
            var masks=NetherEcologyReservations.forDecoration(level,planner,cp,gen);var legacyMasks=NetherEcologyReservations.forChunk(planner,cp);
            for(int z=0;z<16;z++)for(int x=0;x<16;x++)for(int y=0;y<256;y++){
                var pos=new BlockPos(cp.getMinBlockX()+x,y,cp.getMinBlockZ()+z);var state=chunk.getBlockState(pos);int id=Block.getId(state);
                if(conversionHerbs.contains(state.getBlock()))throw new IllegalStateException("Conversion-only herb generated naturally "+pos+" "+state);
                digest.update((byte)(id>>>24));digest.update((byte)(id>>>16));digest.update((byte)(id>>>8));digest.update((byte)id);states++;
                if(y==127&&masks.stream().noneMatch(m->m.contains(pos))){check(state.is(Blocks.BEDROCK),"Natural divider changed "+pos);divider++;}
                if(lowerHeight&&y<128&&(state.is(Blocks.NETHER_QUARTZ_ORE)||state.is(Blocks.NETHER_GOLD_ORE)
                        ||state.is(Blocks.GLOWSTONE)||state.is(Blocks.CRIMSON_STEM)||state.is(Blocks.WARPED_STEM)||state.is(Blocks.ANCIENT_DEBRIS)||state.is(Blocks.BONE_BLOCK)||state.is(com.example.akaishi.forbidden.nether.NetherTerrainBlocks.FOSSIL_CINDERSTONE.get())))
                    vanillaLowerCounts.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),1,Integer::sum);
                if(lowerHeight&&y<128&&state.is(com.example.akaishi.forbidden.nether.NetherTerrainBlocks.FOSSIL_CINDERSTONE.get())){String fb=level.getBiome(pos).unwrapKey().orElseThrow().location().toString();boolean bone=false;for(var d:net.minecraft.core.Direction.values()){var n=pos.relative(d);if((n.getX()>>4)==cp.x&&(n.getZ()>>4)==cp.z&&chunk.getBlockState(n).is(Blocks.BONE_BLOCK))bone=true;}String kind=fb.startsWith("forbidden_hex:nether/")&&fb.endsWith("/ash_caverns")?(y>=35&&y<=95?"l1_ash_caverns":"l1_ash_caverns_out_of_y"):fb.equals("minecraft:soul_sand_valley")?(bone?"soul_sand_valley_bone_adjacent":"soul_sand_valley_no_bone"):"other";fossilLower.merge(kind,1,Integer::sum);if(kind.equals("other"))fossilOtherBiomes.merge(fb,1,Integer::sum);}
                String name=tracked.get(state.getBlock());if(name==null)continue;
                String biome=level.getBiome(pos).unwrapKey().orElseThrow().location().toString();
                if(groundcover&&com.example.akaishi.forbidden.nether.worldgen.NetherGroundcoverFeature.isGroundcover(state)){check(LayeredNetherPatchFeature.writable(pos,masks)&&state.canSurvive(level,pos)&&state.getFluidState().isEmpty(),"Groundcover reservation/support/fluid violation "+pos);check(biome.startsWith("forbidden_hex:"+biomePrefix),"Groundcover biome family violation "+pos);} if(scrub&&state.getBlock() instanceof com.example.akaishi.forbidden.nether.scrub.DecorativeScrubBlock){check(LayeredNetherPatchFeature.writable(pos,masks)&&state.canSurvive(level,pos)&&state.getFluidState().isEmpty(),"Scrub reservation/support/fluid violation "+pos);check(biome.startsWith("forbidden_hex:"+biomePrefix),"Scrub biome family violation "+pos);} if(newVegetation.contains(name))check(biome.startsWith("forbidden_hex:"+biomePrefix),"Vegetation escaped allowed biome family "+pos);
                if(!biome.startsWith("forbidden_hex:"+biomePrefix))continue;
                counts.merge(name,1,Integer::sum);
                biomeCounts.computeIfAbsent(biome,k->new TreeMap<>()).merge(name,1,Integer::sum);
                // Herbs and hanging roots are new to this Nether; quartz/mushrooms can also cross from vanilla neighbors.
                if(state.getBlock() instanceof CropBlock||state.is(Blocks.HANGING_ROOTS)||name.equals("sulfur_ore")||name.equals("fossil_cinderstone")||newVegetation.contains(name)){
                    check(LayeredNetherPatchFeature.writable(pos,masks),"G11 patch in protected height/reservation "+pos);reservations++;
                    if(!LayeredNetherPatchFeature.writable(pos,legacyMasks))legacyEnvelopeOnly++;
                    if(!name.equals("sulfur_ore")&&!name.equals("fossil_cinderstone")){check(state.canSurvive(level,pos)&&state.getFluidState().isEmpty(),"Unsupported/fluid plant "+pos);plants++;}
                    if(name.equals("duskroot_log")||name.equals("duskroot_foliage"))check(y>=128&&biome.equals("forbidden_hex:"+biomePrefix+"duskroot_woodland"),"Tree wrong layer/biome "+pos);
                }
                if(!samples.containsKey(name)){
                    var sample=new JsonObject();sample.addProperty("kind",name);sample.addProperty("x",pos.getX());sample.addProperty("y",y);sample.addProperty("z",pos.getZ());sample.addProperty("biome",biome);sample.addProperty("state",state.toString());samples.put(name,sample);
                }
            }
        }
        for(String required:List.of("hanging_roots","brown_mushroom","sulfur_ore","quartz_ore","nether_gold_ore"))
            check(counts.getOrDefault(required,0)>0,"Missing natural resource "+required+" counts="+counts);
        if(vegetation)for(String required:newVegetation)check(counts.getOrDefault(required,0)>0,"Missing natural vegetation "+required);
        if(groundcover)for(String required:List.of("thin_ash_layer","scree_rubble","dark_crust_lichen","dry_grass_tuft"))check(counts.getOrDefault(required,0)>0,"Missing natural groundcover "+required); if(scrub)for(String required:List.of("ash_thorn_shrub","cinder_scrub","weathered_root_remains","ash_star_flower"))check(counts.getOrDefault(required,0)>0,"Missing natural scrub "+required); String hash=HexFormat.of().formatHex(digest.digest());
        if(restart){var previous=JsonParser.parseString(Files.readString(first)).getAsJsonObject();check(previous.get("block_state_digest").getAsString().equals(hash),"Natural selected chunks changed across restart");}
        var report=new JsonObject();report.addProperty("status","PASS");report.addProperty("restart",restart);report.addProperty("full_chunks",selected.size());report.addProperty("states_hashed",states);
        report.addProperty("block_state_digest",hash);report.addProperty("divider_columns",divider);report.addProperty("natural_plant_support_checks",plants);report.addProperty("new_patch_reservation_checks",reservations);
        report.addProperty("reservation_mask_source","NetherEcologyReservations.forDecoration");
        report.addProperty("patches_only_inside_legacy_planning_envelope",legacyEnvelopeOnly);
        report.add("sites",sites);report.add("counts",new Gson().toJsonTree(counts));report.add("counts_by_biome",new Gson().toJsonTree(biomeCounts));var sampleList=new JsonArray();samples.values().forEach(sampleList::add);report.add("samples",sampleList);
        report.addProperty("ordinary_vanilla_biome_feature_anchors_corrected",lowerHeight);
        report.add("lower_vanilla_resource_counts",new Gson().toJsonTree(vanillaLowerCounts));
        report.add("fossil_cinderstone_lower",new Gson().toJsonTree(fossilLower));report.add("fossil_cinderstone_other_biomes",new Gson().toJsonTree(fossilOtherBiomes));check(fossilLower.getOrDefault("other",0)==0&&fossilLower.getOrDefault("l1_ash_caverns_out_of_y",0)==0,"Fossil cinderstone outside L1 ash_caverns Y35-95 / soul_sand_valley "+fossilLower+" "+fossilOtherBiomes);
        report.addProperty("new_species_or_currency",vegetation);
        report.addProperty("new_species",vegetation);report.addProperty("new_currency",false);
        report.addProperty("biome_prefix",biomePrefix);report.addProperty("g11f_transition",transition);
        report.addProperty("conversion_herb_states",0);report.addProperty("conversion_herb_species_checked",conversionHerbs.size());
        // Explicit developer probe only: a separate bounded lower-landform search, outside the 269 hashed sample.
        // These additional FULL chunks are reported separately and never included in the saved-sample digest.
        if(scrub&&!transition&&!Files.exists(out.resolve("outcrop-extra-search.json"))) {
            Set<ChunkPos> centers=new LinkedHashSet<>();var sampler=level.getChunkSource().randomState().sampler();
            for(int ring=1;ring<=32&&centers.size()<64;ring++)for(int z=-ring;z<=ring&&centers.size()<64;z++)for(int x=-ring;x<=ring&&centers.size()<64;x++) {
                if(Math.max(Math.abs(x),Math.abs(z))!=ring)continue;
                var cp=new ChunkPos(x*4,z*4);
                if(selected.contains(cp))continue;
                var holder=gen.getBiomeSource().getNoiseBiome((cp.getMinBlockX()+8)>>2,16,(cp.getMinBlockZ()+8)>>2,sampler);
                String path=holder.unwrapKey().orElseThrow().location().getPath();
                if(path.equals("nether/g11e_v1/ash_caverns")||path.equals("nether/g11e_v1/sulfur_rifts"))centers.add(cp);
            }
            Set<ChunkPos> extra=new LinkedHashSet<>();
            for(var cp:centers)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)extra.add(new ChunkPos(cp.x+x,cp.z+z));
            extra.removeAll(selected);
            for(var cp:extra)level.getChunk(cp.x,cp.z);
            var search=new JsonObject();search.addProperty("status","generated_not_hashed");search.addProperty("extra_full_chunks",extra.size());
            search.add("centers",new Gson().toJsonTree(centers.stream().map(c->List.of(c.x,c.z)).toList()));
            Files.writeString(out.resolve("outcrop-extra-search.json"),new GsonBuilder().setPrettyPrinting().create().toJson(search));
            report.addProperty("extra_lower_search_full_chunks",extra.size());
        }
        check(server.saveEverything(false,true,true),"G11 save incomplete");report.addProperty("saved",true);
        Files.writeString(out.resolve(restart?"patch-restart.json":"patch-first.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));
        org.slf4j.LoggerFactory.getLogger(NetherPatchServerProbe.class).info("NETHER_G11_SERVER_PASS restart={} full={} plants={} counts={} hash={}",restart,selected.size(),plants,counts,hash);
        server.halt(false);
    }
    private static void check(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
}
