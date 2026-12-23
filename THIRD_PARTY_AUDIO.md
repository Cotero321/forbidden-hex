# Third-party audio recordings

`src/main/resources/META-INF/forbidden_hex-audio-CREDITS.md` contains the packaged
attribution, source links and modification notices. The full licenses are packaged
beside it under `META-INF/forbidden_hex-audio-licenses/`.

The eight Nether biome soundscapes under `assets/forbidden_hex/sounds/nether/ambient/`
use CC0 field recordings, foley and acoustic impulse responses. Their sources
and edits are listed in the [packaged credits](src/main/resources/META-INF/forbidden_hex-audio-CREDITS.md#nether-biome-ambience).

The general project All Rights Reserved notice excludes these identified
third-party audio assets: `void_heartbeat.ogg` is a derivative of Alexander Rahm's
recording distributed under CC BY-SA 4.0; the four qubodup breathing derivatives
retain their CC0 source terms without a new
exclusive-rights claim. This does not relicense the project's code or other assets.

The word-magic cues under `assets/forbidden_hex/sounds/spell/word/` (added
2026-11-25; T1-T4 loudness-aligned and 8 high-frequency 3-variant acoustic takes
derived 2026-12-23 via `tools/word_audio_pipeline.py`) mix 82 CC0 recordings with
six CC BY recordings by Lamoot, spookymodem (two works), Vinrax, kurt and
klankbeeld; their credits, license links and change notices are in the same
packaged CREDITS file.

The eleven ink texture cues under `assets/forbidden_hex/sounds/spell/ink/*/texture.ogg`
(added 2026-12-23 via `tools/word_audio_pipeline.py`) are derived exclusively from
the CC0 1.0 Nether biome field recordings and physical foley listed in the packaged
CREDITS file; no synthesized tones or non-CC0 inputs were used.

The 10 standalone Boss and Ritual SFX added on 2026-12-23 via `tools/p0_audio_pipeline.py`
(`agaitolos/sfx/{triple_throw,bombard_shot,bombard_impact,grab_sweep,grab_smash,shift_arrive}.ogg`,
`chimera/sfx/orb_impact.ogg`, and `ritual/{stage_charge,stage_surge,backlash}.ogg`)
are likewise derived exclusively from the CC0 1.0 Nether biome field recordings and
physical foley listed in the packaged CREDITS file; no synthesized tones were used.

The 21 Ember-Nether original mob family SFX added on 2026-12-23 via
`tools/p2_nether_mob_audio_pipeline.py` (`entity/ember/{insect,crow,herbivore,carapace,predator,abyssal,hollow}/{ambient,hurt,death}.ogg`)
are derived exclusively from the same CC0 1.0 Nether biome field recordings and
physical foley; no synthesized tones were used.

The 20 standalone UI, Shadow, Source Altar, Offering Pedestal, Chimera Furnace,
and Witch Oven SFX added on 2026-12-23 via `tools/p1_audio_pipeline.py`
(`ui/*.ogg`, `entity/shadow/*.ogg`, `altar/*.ogg`, `equipment/chimera_furnace_*.ogg`,
`equipment/witch_oven_finish.ogg`) are derived exclusively from the same CC0 1.0
Nether biome field recordings and physical foley; no synthesized tones were used.

The 8 lightweight P3 Familiar Magic Skill and Forged Weapon SFX added on 2026-12-23
via `tools/p3_audio_pipeline.py` (`familiar/skill/*.ogg`, `weapon/forged/*.ogg`)
are derived exclusively from the same CC0 1.0 Nether biome field recordings and
physical foley; no synthesized tones were used.

Authoring uses `tools/altar_audio_samples.py`, the two JSON contracts in
`assets/forbidden_hex/audio/`, and an explicit local `--source-dir` containing the
approved, hashed recording inputs. Historical procedural snapshots remain for
comparison; the current recorded-assets spec is refused by the old synthesizer.
