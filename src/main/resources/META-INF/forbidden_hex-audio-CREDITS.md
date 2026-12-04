# Forbidden Hex third-party audio notices

These identified third-party recordings and their audio derivatives are exceptions
to the project's general All Rights Reserved notice. The individual licenses below
apply to these audio assets. They do not relicense the mod code or other assets.

## Duskroot Woodland ambience

The files under `assets/forbidden_hex/sounds/nether/ambient/duskroot_woodland/`
use recordings released under [CC0 1.0 Universal](https://creativecommons.org/publicdomain/zero/1.0/).
The full legal text is bundled as `forbidden_hex-audio-licenses/CC0-1.0.txt`.
The inputs were the published Freesound previews.

- `wind_loop.ogg` uses [Wind(leaves).WAV](https://freesound.org/people/o_ciz/sounds/475448/) by o_ciz.
  The recording was cut, filtered, level adjusted and crossfaded into a stereo loop.
- `leaf_01.ogg` through `leaf_04.ogg` use [Dry leaves rustle and break](https://freesound.org/people/lreeve/sounds/862894/) by lreeve.
  The recording was downmixed, cut into four excerpts, filtered, faded and level adjusted.
- `branch_01.ogg` uses [Few small branches snapping, close up, high frequency,H6.wav](https://freesound.org/people/Bini_trns/sounds/354103/) by Bini_trns.
  The recording was downmixed, filtered, faded and level adjusted.

All exports are 48 kHz Ogg Vorbis. No new exclusive license is assigned to
these recordings or their edits.

## void_heartbeat.ogg — CC BY-SA 4.0

Source: "Heartbeat after breathholds" by Alexander Rahm.
https://commons.wikimedia.org/wiki/File:Heartbeat_after_breathholds.wav

License: Creative Commons Attribution-ShareAlike 4.0 International.
https://creativecommons.org/licenses/by-sa/4.0/
Full license: forbidden_hex-audio-licenses/CC-BY-SA-4.0.txt in META-INF.

The original author describes recording their own heartbeat with a Tascam DR-40.
Our input was an excerpt decoded from the platform's lossy Vorbis transcode, not
the original WAV master. Changes: selected excerpt, mono/32000Hz conversion,
25Hz high-pass/650Hz low-pass, DC removal, linear gain, and an 80ms crossfade to
make a five-second loop; exported as Ogg Vorbis. No endorsement is implied.

The derivative audio file assets/forbidden_hex/sounds/void_heartbeat.ogg is
distributed under CC BY-SA 4.0, including our contributions to that audio. Do not
apply the project's general exclusive-rights notice or additional restrictions
to this file. Retain credit, source, license link, and this modification notice
when redistributing it. The original source remains available at the source URL.

## void_whisper.ogg / unnameable_whisper_1–3.ogg — CC0 source

Source: "Ghost breath" by qubodup.
https://opengameart.org/content/ghost-breath
https://opengameart.org/sites/default/files/ghostbreath.flac

License: CC0 1.0 Universal.
https://creativecommons.org/publicdomain/zero/1.0/
Full legal text: forbidden_hex-audio-licenses/CC0-1.0.txt in META-INF.

The creator describes their own breathing, already slowed down in the source.
Changes: mono/32000Hz conversion, 90Hz high-pass/5200Hz low-pass, DC removal and
linear gain for the approved source; phrase selection, fades and arrangement
into an eight-second ambience and three 0.68-second one-shots; Vorbis encoding.
No new exclusive license is assigned to this CC0 source or these minor edits.
No oscillator, electronic drone, voice-cloning model or additional pitch shift
was used in the arrangement.

## life_fusion_anvil_hum.ogg — CC0 source

Source: "Scrapes" by AntumDeluge, archive member scrape-1.wav.
https://opengameart.org/content/scrapes
https://opengameart.org/node/81247
https://opengameart.org/sites/default/files/scrapes.zip

License: CC0 1.0 Universal.
https://creativecommons.org/publicdomain/zero/1.0/

The creator describes dragging an object across a cinder block and editing in
Audacity; the dragged object's material is not specified. Changes: a 0.60-second
selection, mono/32000Hz conversion, 40Hz high-pass/3000Hz low-pass, fades, linear
gain and Vorbis encoding. No new exclusive license is assigned to this CC0 source
or these minor edits. The event remains registered without introducing a new
machine gameplay or playback path.

Exact authoring input hashes, source information and recipes are supplied in
assets/forbidden_hex/audio/altar_sources.json and altar_synth.json. The authoring
tool requires the explicitly supplied local recording inputs; it does not
download them or generate electronic substitutes.

## sounds/spell/word/*.ogg — word-magic cues (added 2026-11-25)

The 46 files under assets/forbidden_hex/sounds/spell/word/ are layered mixes of
recordings. 82 of the 88 inputs are CC0 1.0 (no attribution required; full legal
text: forbidden_hex-audio-licenses/CC0-1.0.txt). The six inputs below are CC BY and
are credited here. These audio files are exceptions to the project's general All
Rights Reserved notice only to the extent these licenses require. No endorsement
by the authors is implied.

Changes common to every input: conversion to 48000Hz/24-bit, mono downmix, a
time excerpt, resampling within +/-4 semitones, high-pass/low-pass filtering,
peak normalisation, fades, mixing with other recordings, a room tail by
convolution with a recorded impulse response, and Ogg Vorbis encoding. No
synthesised or electronic layers were added.

- "rock_breaking" by Lamoot — CC BY 3.0
  https://opengameart.org/content/rockbreaking
  https://creativecommons.org/licenses/by/3.0/
  Used in blast.ogg: 1.30s excerpt from 4.99s, speed 0.94, 35Hz-4500Hz.
- "Mining Pick" (Pick Hitting Rock.wav) by spookymodem — CC BY 3.0
  https://opengameart.org/content/mining-pick
  https://creativecommons.org/licenses/by/3.0/
  Used in blast.ogg: 0.14s excerpt from 0.44s, speed 0.90, 500Hz-10000Hz.
- "Falling Rock" by spookymodem — CC BY 3.0
  https://opengameart.org/content/falling-rock
  https://creativecommons.org/licenses/by/3.0/
  Used in blast.ogg (1.25s from 1.00s, speed 1.06, 220Hz-8000Hz) and
  ward_break.ogg (1.00s from 1.00s, speed 1.00, 200Hz-8000Hz).
- "Water sounds" by Vinrax — CC BY 3.0
  https://opengameart.org/content/water-sounds
  https://creativecommons.org/licenses/by/3.0/
  Used in cleanse.ogg: 1.10s excerpt from 0.70s, speed 0.94, 150Hz-9000Hz.
- "Stream Sounds" (stream3.ogg) by kurt — CC BY 3.0
  https://opengameart.org/content/stream-sounds
  https://creativecommons.org/licenses/by/3.0/
  Used in heal.ogg: 2.20s excerpt from 2.00s, speed 0.96, 200Hz-7000Hz.
- "iron chain 1.wav" by klankbeeld — CC BY 4.0
  https://freesound.org/people/klankbeeld/sounds/622098/
  https://creativecommons.org/licenses/by/4.0/
  Used in bind.ogg: 1.05s excerpt from 0.30s, speed 0.94, 110Hz-7000Hz.

Per-layer offsets, gains, filters, source hashes and the authoring scripts are
kept in the project's audio working records (word-magic redo, drafts R04B-R05B).
