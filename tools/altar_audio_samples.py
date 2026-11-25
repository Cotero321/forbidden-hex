"""Build altar audio from explicit, hashed recording inputs; no synthesized tones.

Outputs only a NEW directory. Source files and game resources are never overwritten.
Use the existing isolated NumPy + FFmpeg environment, with explicit executable paths.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess
import sys

import numpy as np
from altar_audio_synth import metrics, write_wave


def decode(source, rate, ffmpeg, filters=None):
    arguments = [str(ffmpeg), '-nostdin', '-v', 'error', '-i', str(source)]
    if filters:
        arguments += ['-af', filters]
    result = subprocess.run(arguments + ['-ac', '1', '-ar', str(rate), '-f', 'f32le', 'pipe:1'],
                            check=True, capture_output=True)
    values = np.frombuffer(result.stdout, dtype='<f4').astype(np.float64)
    if not len(values) or not np.isfinite(values).all():
        raise ValueError('Invalid decoded source')
    return values


def excerpt(values, offset, seconds, rate):
    start, count = round(offset * rate), round(seconds * rate)
    if start < 0 or start + count > len(values):
        raise ValueError('Source excerpt outside complete input')
    return values[start:start + count].copy()


def fade(values, seconds, rate):
    count = min(round(seconds * rate), len(values) // 2)
    if count:
        values[:count] *= np.linspace(0, 1, count)
        values[-count:] *= np.linspace(1, 0, count)
    return values


def render(recipe, source, rate, variant):
    if recipe['kind'] == 'source_loop':
        # Preserve the complete approved 5s source; no further mastering or fades.
        if len(source) != round(recipe['duration'] * rate):
            raise ValueError('Approved loop no longer matches contract')
        return source.copy(), {'approved_recording': source.copy()}
    if recipe['kind'] == 'breath_phrases':
        layers = {}
        for index, phrase in enumerate(recipe['phrases']):
            values = excerpt(source, phrase['offset'], phrase['duration'], rate)
            fade(values, recipe['fade_seconds'], rate)
            values *= phrase['gain']
            layer = np.zeros(round(recipe['duration'] * rate))
            start = round(phrase['start'] * rate)
            if start < 0 or start + len(values) > len(layer):
                raise ValueError('Breath phrase outside loop')
            layer[start:start + len(values)] = values
            layers['breath_' + str(index + 1)] = layer
    elif recipe['kind'] == 'source_excerpt':
        values = excerpt(source, recipe['offsets'][variant], recipe['duration'], rate)
        fade(values, recipe['fade_seconds'], rate)
        layers = {'recording': values}
    else:
        raise ValueError('Unknown recording recipe')
    mixed = sum(layers.values())
    gain = min(4.0, recipe['peak'] / max(float(np.max(np.abs(mixed))), 1e-12))
    layers = {key: value * gain for key, value in layers.items()}
    return sum(layers.values()), layers


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for flag in ['spec', 'sources', 'source-dir', 'output', 'ffmpeg', 'ffprobe']:
        parser.add_argument('--' + flag, type=Path, required=True)
    args = parser.parse_args()
    if args.output.exists():
        parser.error('Output must be a new directory')
    config = json.loads(args.spec.read_text(encoding='utf-8'))
    manifest = json.loads(args.sources.read_text(encoding='utf-8'))
    if config.get('authoring_mode') != 'recorded_layers':
        parser.error('This tool accepts the recorded_layers contract only')
    rate = config['sample_rate']
    source_root = args.source_dir.resolve()
    recordings = {}
    source_paths = {}
    for ident, row in manifest['sources'].items():
        path = (source_root / row['input_file']).resolve()
        if not path.is_relative_to(source_root) or not path.is_file():
            parser.error('Invalid explicit source path: ' + ident)
        if hashlib.sha256(path.read_bytes()).hexdigest() != row['input_sha256']:
            parser.error('Source identity mismatch: ' + ident)
        recordings[ident] = path
    for recipe in config['events'].values():
        if not 0 < recipe['duration'] <= 15 or not 1 <= recipe['variants'] <= 4:
            parser.error('Recipe exceeds bounded altar scope')
        if recipe['kind'] == 'source_loop' and recipe.get('filters'):
            parser.error('Approved source_loop cannot apply filters; native source must remain identical')
        source_paths[recipe['source']] = recordings[recipe['source']]
    for binary in [args.ffmpeg, args.ffprobe]:
        if not binary.is_file():
            parser.error('Missing explicit audio executable')
    args.output.mkdir(parents=True)
    versions = {}
    for name, binary in [('ffmpeg', args.ffmpeg), ('ffprobe', args.ffprobe)]:
        versions[name] = subprocess.run([str(binary), '-version'], check=True, capture_output=True,
                                       encoding='utf-8').stdout.splitlines()[0]
    artifacts, entries, previews = [], {}, []
    for event, recipe in config['events'].items():
        source_path = source_paths[recipe['source']]
        source = decode(source_path, rate, args.ffmpeg, recipe.get('filters'))
        sound_paths = []
        for variant in range(recipe['variants']):
            asset = event + (f'_{variant + 1}' if recipe['variants'] > 1 else '')
            values, layers = render(recipe, source, rate, variant)
            repeated, _ = render(recipe, source, rate, variant)
            if not np.array_equal(values, repeated):
                raise ValueError('Recording arrangement is not deterministic')
            wav = args.output / 'native' / (asset + '.wav')
            if recipe['kind'] == 'source_loop':
                wav.parent.mkdir(exist_ok=True)
                shutil.copyfile(source_path, wav)
            else:
                write_wave(wav, values, rate)
            for name, layer in layers.items():
                write_wave(args.output / 'stems' / asset / (name + '.wav'), layer, rate)
            ogg = args.output / 'game' / (asset + '.ogg')
            ogg.parent.mkdir(exist_ok=True)
            padding = [] if recipe['loop'] else ['-af', 'apad=pad_len=256']
            subprocess.run([str(args.ffmpeg), '-n', '-nostdin', '-v', 'error', '-i', str(wav), *padding,
                            '-map_metadata', '-1', '-c:a', 'libvorbis', '-q:a', '5', str(ogg)], check=True, capture_output=True)
            info = json.loads(subprocess.run([str(args.ffprobe), '-v', 'error', '-show_entries',
                'stream=codec_name,channels,sample_rate', '-of', 'json', str(ogg)], check=True,
                capture_output=True, encoding='utf-8').stdout)['streams']
            if len(info) != 1 or info[0] != {'codec_name': 'vorbis', 'sample_rate': str(rate), 'channels': 1}:
                raise ValueError('Wrong game audio format')
            decoded = decode(ogg, rate, args.ffmpeg)
            valid_length = len(decoded) == len(values) if recipe['loop'] else len(values) <= len(decoded) <= len(values) + 256
            if not valid_length or not .01 < np.max(np.abs(decoded)) < .8:
                raise ValueError('Decoded length or signal headroom failed')
            stats = metrics(decoded, rate)
            if recipe['loop'] and stats['boundary_jump'] > max(.008, 5 * stats['interior_step_rms']):
                raise ValueError('Loop boundary requires revision')
            sound_paths.append({'name': 'forbidden_hex:' + asset, 'attenuation_distance': 24})
            artifacts.append({'asset_id': asset, 'event_id': 'forbidden_hex:' + event,
                'source': manifest['sources'][recipe['source']], 'recipe': recipe, 'variant': variant,
                'native_path': str(wav), 'native_sha256': hashlib.sha256(wav.read_bytes()).hexdigest(),
                'output_path': str(ogg), 'output_sha256': hashlib.sha256(ogg.read_bytes()).hexdigest(),
                'decoded': stats, 'loop': recipe['loop'], 'encoder_silent_padding_frames': 0 if recipe['loop'] else 256,
                'listening': 'not_checked: new derived export; candidate04 source timbre accepted', 'game': 'not_checked'})
            previews.append((asset, np.tile(decoded, 2 if recipe['loop'] else 1)))
        entries[event] = {'subtitle': 'subtitles.forbidden_hex.' + event, 'sounds': sound_paths}
    timeline, joined, cursor = [], [], 0
    for asset, values in previews:
        timeline.append({'asset': asset, 'start_seconds': cursor / rate, 'seconds': len(values) / rate})
        joined.extend([values, np.zeros(rate)])
        cursor += len(values) + rate
    write_wave(args.output / '试听合集.wav', np.concatenate(joined), rate)
    versions.update({'python': sys.version.split()[0], 'numpy': np.__version__,
                     'authoring_script_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                     'shared_export_script_sha256': hashlib.sha256(Path(__file__).with_name('altar_audio_synth.py').read_bytes()).hexdigest()})
    for name, data in [('audio-assets.json', {'tools': versions, 'spec_sha256': hashlib.sha256(args.spec.read_bytes()).hexdigest(),
                'source_manifest_sha256': hashlib.sha256(args.sources.read_bytes()).hexdigest(), 'assets': artifacts}),
                ('sound-entries.json', entries), ('preview-timeline.json', timeline)]:
        (args.output / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'events': len(entries), 'files': len(artifacts), 'technical': 'pass', 'listening': 'not_checked'}))


if __name__ == '__main__':
    main()
