param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$baseline=Join-Path $workspace 'build/nether-g11c-snapshot-v6'
$candidate=Join-Path $workspace 'build/nether-g11d-snapshot-v1'
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists'}
[IO.Directory]::CreateDirectory($candidate)|Out-Null
[IO.Directory]::CreateDirectory($Evidence)|Out-Null
$utf8=New-Object Text.UTF8Encoding($false)
$inputs=@('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')
foreach($name in $inputs){Copy-Item -LiteralPath (Join-Path $baseline $name) -Destination $candidate -Recurse}
function Read-Source([string]$path){[IO.File]::ReadAllText((Join-Path $candidate $path))}
function Write-Source([string]$path,[string]$value){
 $dest=Join-Path $candidate $path
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest))|Out-Null
 [IO.File]::WriteAllText($dest,$value,$utf8)
}
function Replace-Source([string]$path,[string]$old,[string]$value){
 $src=Read-Source $path
 if(!$src.Contains($old)){throw ('Missing source anchor: '+$path+' '+$old)}
 Write-Source $path ($src.Replace($old,$value))
}
$java='src/main/java/com/example/akaishi/forbidden/'
$wg=$java+'nether/worldgen/'
Replace-Source ($wg+'NetherWorldgen.java') '    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;' "    public static final ResourceKey<NoiseGeneratorSettings> G11D_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id(`"dual_layer_nether_g11d_v1`"));`n    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;"
Replace-Source ($wg+'NetherWorldgen.java') '        features.register(id("nether_flora_g11c"), () -> new NetherVegetationFeature(false));' "        features.register(id(`"nether_flora_g11c`"), () -> new NetherVegetationFeature(false));`n        features.register(id(`"nether_groundcover_g11d`"), NetherGroundcoverFeature::new);"
Replace-Source ($wg+'NetherWorldgen.java') 'generator.stable(G11C_SETTINGS))' 'generator.stable(G11C_SETTINGS)||generator.stable(G11D_SETTINGS))'
Replace-Source ($wg+'LayeredNetherPatchFeature.java') 'generator.stable(NetherWorldgen.G11C_SETTINGS))' 'generator.stable(NetherWorldgen.G11C_SETTINGS)||generator.stable(NetherWorldgen.G11D_SETTINGS))'
Replace-Source ($wg+'LayeredNetherPatchFeature.java') 'String prefix = id.getPath().startsWith("nether/g11c_v1/")?' 'String prefix = id.getPath().startsWith("nether/g11d_v1/")?"nether/g11d_v1/":id.getPath().startsWith("nether/g11c_v1/")?'
Replace-Source ($wg+'NetherVegetationFeature.java') '!generator.stable(NetherWorldgen.G11C_SETTINGS)' '!(generator.stable(NetherWorldgen.G11C_SETTINGS)||generator.stable(NetherWorldgen.G11D_SETTINGS))'
Replace-Source ($wg+'NetherVegetationFeature.java') 'String prefix = "nether/g11c_v1/";' 'String prefix = id.getPath().startsWith("nether/g11d_v1/")?"nether/g11d_v1/":"nether/g11c_v1/";'
Replace-Source ($wg+'LowerNetherDecoration.java') 'noise.stable(NetherWorldgen.G11C_SETTINGS))' 'noise.stable(NetherWorldgen.G11C_SETTINGS)||noise.stable(NetherWorldgen.G11D_SETTINGS))'
Replace-Source ($wg+'PalacePartitionStructure.java') 'Codec.intRange(10,12)' 'Codec.intRange(10,13)'
Replace-Source ($wg+'PalacePartitionStructure.java') 'generationVersion==12?NetherWorldgen.G11C_SETTINGS:' 'generationVersion==13?NetherWorldgen.G11D_SETTINGS:generationVersion==12?NetherWorldgen.G11C_SETTINGS:'
Replace-Source ($wg+'T1PassageStructure.java') 'Codec.intRange(9,12)' 'Codec.intRange(9,13)'
Replace-Source ($wg+'T1PassageStructure.java') 'return generationVersion==12?' 'return generationVersion==13?gen.stable(NetherWorldgen.G11D_SETTINGS):generationVersion==12?'
Replace-Source ($java+'AkaishiForbiddenMod.java') '        com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.register();' "        com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.register();`n        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.register();"
Replace-Source ($java+'AkaishiForbiddenCreativeTabs.java') '        com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.addCreativeItems(output);' "        com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.addCreativeItems(output);`n        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.addCreativeItems(output);"
# The isolated candidate tests the eventual default; the live project default is not promoted here.
Replace-Source ($java+'forge/nether/NetherPrototypeGameTests.java') 'nether.stable(NetherWorldgen.G11C_SETTINGS)' 'nether.stable(NetherWorldgen.G11D_SETTINGS)'
Replace-Source ($java+'forge/data/ForbiddenCreativeTabGameTests.java') '"sulfur_bloom").stream()' '"sulfur_bloom", "thin_ash_layer", "scree_rubble", "dark_crust_lichen", "dry_grass_tuft").stream()'
Replace-Source ($java+'forge/nether/NetherPatchServerProbe.java') 'boolean vegetation=gen.stable(NetherWorldgen.G11C_SETTINGS);' "boolean groundcover=gen.stable(NetherWorldgen.G11D_SETTINGS);`n        boolean vegetation=groundcover||gen.stable(NetherWorldgen.G11C_SETTINGS);"
Replace-Source ($java+'forge/nether/NetherPatchServerProbe.java') 'String biomePrefix=vegetation?' 'String biomePrefix=groundcover?"nether/g11d_v1/":vegetation?'
Replace-Source ($java+'forge/nether/NetherPatchServerProbe.java') 'Map<String,Integer> counts=new TreeMap<>()' "if(groundcover)for(var supplier:com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.all()){`n            var block=supplier.get();tracked.put(block,BuiltInRegistries.BLOCK.getKey(block).getPath().substring(`"forbidden_hex_`".length()));`n        }`n        Map<String,Integer> counts=new TreeMap<>()"
Replace-Source ($java+'forge/nether/NetherPatchServerProbe.java') 'if(newVegetation.contains(name))check(biome.startsWith' 'if(groundcover&&com.example.akaishi.forbidden.nether.worldgen.NetherGroundcoverFeature.isGroundcover(state)){check(LayeredNetherPatchFeature.writable(pos,masks)&&state.canSurvive(level,pos)&&state.getFluidState().isEmpty(),"Groundcover reservation/support/fluid violation "+pos);check(biome.startsWith("forbidden_hex:"+biomePrefix),"Groundcover biome family violation "+pos);} if(newVegetation.contains(name))check(biome.startsWith'
Replace-Source ($java+'forge/nether/NetherPatchServerProbe.java') 'String hash=HexFormat.of()' 'if(groundcover)for(String required:List.of("thin_ash_layer","scree_rubble","dark_crust_lichen","dry_grass_tuft"))check(counts.getOrDefault(required,0)>0,"Missing natural groundcover "+required); String hash=HexFormat.of()'
$data='src/main/resources/data/forbidden_hex/'
$legacy=@(Get-ChildItem -LiteralPath (Join-Path $candidate $data) -Recurse -File | Where-Object {$_.FullName -match 'g11c'})
foreach($file in $legacy){
 $rel=$file.FullName.Substring($candidate.Length+1).Replace('\','/')
 $next=$rel.Replace('g11c','g11d')
 $body=[IO.File]::ReadAllText($file.FullName).Replace('g11c','g11d')
 if($rel.Contains('/configured_feature/')){$body=$body.Replace('duskroot_trees_g11d','duskroot_trees_g11c').Replace('nether_flora_g11d','nether_flora_g11c')}
 if($rel.Contains('/structure/')){$body=$body.Replace('"generation_version":12','"generation_version":13')}
 if($rel.Contains('/biome/nether/')){
  $obj=$body|ConvertFrom-Json
  $obj.features[9]=@('forbidden_hex:nether/g11d_v1/groundcover')+@($obj.features[9])
  $body=$obj|ConvertTo-Json -Depth 40 -Compress
 }
 Write-Source $next $body
}
Write-Source ($data+'worldgen/configured_feature/nether/g11d_v1/groundcover.json') '{"type":"forbidden_hex:nether_groundcover_g11d","config":{}}'
Write-Source ($data+'worldgen/placed_feature/nether/g11d_v1/groundcover.json') '{"feature":"forbidden_hex:nether/g11d_v1/groundcover","placement":[]}'
Write-Source 'src/main/resources/data/minecraft/worldgen/world_preset/normal.json' (Read-Source ($data+'worldgen/world_preset/dual_layer_nether_g11d_v1.json'))
# Include new family tags without altering any old version-specific biome file.
foreach($rel in @('src/main/resources/data/minecraft/tags/worldgen/biome/is_nether.json',($data+'tags/worldgen/biome/upper_nether.json'),($data+'tags/worldgen/biome/lower_nether.json'),($data+'tags/worldgen/biome/ecological_nether.json'))){
 $obj=(Read-Source $rel)|ConvertFrom-Json
 $obj.values=@($obj.values)+@($obj.values|Where-Object {$_ -is [string] -and $_.Contains('g11c')}|ForEach-Object {$_.Replace('g11c','g11d')})
 Write-Source $rel ($obj|ConvertTo-Json -Depth 10 -Compress)
}
foreach($folder in @('build/nether-g11-run','build/ore-gametest-run')){
 [IO.Directory]::CreateDirectory((Join-Path $candidate $folder))|Out-Null
 Write-Source ($folder+'/eula.txt') "eula=true`n"
}
Copy-Item -LiteralPath (Join-Path $baseline 'build/nether-g11-run/server.properties') -Destination (Join-Path $candidate 'build/nether-g11-run/server.properties')
Write-Source 'G11D-CANDIDATE-NOT-RELEASE.txt' "Staged G11d implementation. Art and ordinary client pending. Root default not promoted.`n"
Write-Output ('Prepared isolated G11d candidate: '+$candidate)
