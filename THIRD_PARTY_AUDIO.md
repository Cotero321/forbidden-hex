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
and AntumDeluge scrape derivative retain their CC0 source terms without a new
exclusive-rights claim. This does not relicense the project's code or other assets.

The word-magic cues under `assets/forbidden_hex/sounds/spell/word/` (added
2026-11-25) mix 82 CC0 recordings with six CC BY recordings by Lamoot,
spookymodem (two works), Vinrax, kurt and klankbeeld; their credits, license
links and change notices are in the same packaged CREDITS file.

Authoring uses `tools/altar_audio_samples.py`, the two JSON contracts in
`assets/forbidden_hex/audio/`, and an explicit local `--source-dir` containing the
approved, hashed recording inputs. Historical procedural snapshots remain for
comparison; the current recorded-assets spec is refused by the old synthesizer.
