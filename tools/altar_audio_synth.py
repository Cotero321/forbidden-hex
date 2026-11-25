"""Render editable altar SFX into a NEW explicit folder; never edits game resources.

Uses the existing audio-production Python environment (NumPy) and explicit local
FFmpeg/FFprobe. No recordings, external samples, voice models or network calls.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import sys
import wave

import numpy as np


def unit(values):
    return values / max(float(np.max(np.abs(values))), 1e-12)


def band_noise(size, rate, rng, center, width):
    # A periodic spectrum preserves the loop seam without erasing its last phrase.
    frequency = np.fft.rfftfreq(size, 1 / rate)
    spectrum = rng.normal(size=len(frequency)) + 1j * rng.normal(size=len(frequency))
    spectrum *= np.exp(-.5 * ((frequency - center) / width) ** 2)
    spectrum[0] = 0
    spectrum[-1] = 0
    return unit(np.fft.irfft(spectrum, n=size))


def render(spec, rate, seed):
    rng = np.random.default_rng(seed)
    size = round(spec['duration'] * rate)
    t = np.arange(size, dtype=np.float64) / rate
    duration = size / rate
    kind = spec['kind']
    if kind == 'heartbeat':
        body = np.zeros(size)
        texture = np.zeros(size)
        grain = band_noise(size, rate, rng, 170, 80)
        for beat in range(5):
            for delay, gain, frequency in [(.13, 1., 62.), (.34, .63, 79.)]:
                age = (t - beat - delay) % duration
                envelope = (1 - np.exp(-age * 180)) * np.exp(-age * 18)
                body += gain * envelope * (np.sin(2 * np.pi * frequency * age)
                        + .23 * np.sin(2 * np.pi * frequency * 2 * age))
                texture += grain * envelope * gain * .20
        bed = .025 * np.sin(2 * np.pi * 38 * t)
        layers = {'pulse': body, 'texture': texture, 'bed': bed}
    elif kind.startswith('whisper'):
        breath = band_noise(size, rate, rng, 1250, 700)
        low = band_noise(size, rate, rng, 410, 130)
        upper = band_noise(size, rate, rng, 2180, 260)
        if spec['loop']:
            phrase = (.5 + .5 * np.sin(2 * np.pi * t / duration * 3 + .4)) ** 2
            detail = .55 + .45 * np.sin(2 * np.pi * t / duration * 11 + 1.3) ** 2
            layers = {'breath': breath * (.10 + .22 * phrase) * detail,
                      'formant': (low * .18 + upper * .065) * phrase,
                      'undertone': .027 * np.sin(2 * np.pi * 47 * t) * (.4 + phrase)}
        else:
            envelope = np.sin(np.pi * t / duration) ** 2
            syllables = .4 + .6 * np.sin(2 * np.pi * (3.0 + rng.uniform(-.3, .3)) * t + .2) ** 2
            layers = {'breath': breath * envelope * syllables * .38,
                      'formant': (low * .27 + upper * .12) * envelope,
                      'undertone': np.sin(2 * np.pi * (91 + seed % 11) * t) * envelope * .05}
    elif kind == 'mechanical':
        envelope = np.sin(np.pi * t / duration) ** 2
        layers = {'body': (np.sin(2 * np.pi * 73 * t) + .35 * np.sin(2 * np.pi * 147 * t)) * envelope * .35,
                  'grain': band_noise(size, rate, rng, 620, 300) * envelope * .12}
    else:
        raise ValueError('Unknown synthesis kind')
    # Remove each layer's DC too, so recombining the editable stems preserves it.
    layers = {name: values - np.mean(values) for name, values in layers.items()}
    mixed = sum(layers.values())
    gain = spec['peak'] / max(float(np.max(np.abs(mixed))), 1e-12)
    # One common gain retains the relative layer balance in the editable stems.
    layers = {name: values * gain for name, values in layers.items()}
    mixed = sum(layers.values())
    if not spec['loop']:
        fade = min(round(.012 * rate), size // 2)
        mask = np.ones(size)
        mask[:fade] = np.linspace(0, 1, fade)
        mask[-fade:] = np.linspace(1, 0, fade)
        layers = {name: values * mask for name, values in layers.items()}
        mixed = sum(layers.values())
    return mixed, layers


def write_wave(path, values, rate):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists():
        raise FileExistsError(path)
    if not np.isfinite(values).all() or np.max(np.abs(values)) >= .95:
        raise ValueError('Non-finite or overloaded authoring signal')
    with wave.open(str(path), 'wb') as output:
        output.setnchannels(1)
        output.setsampwidth(2)
        output.setframerate(rate)
        output.writeframes(np.round(values * 32767).astype('<i2').tobytes())


def metrics(values, rate):
    delta = np.diff(values)
    return {'frames': len(values), 'seconds': len(values) / rate,
            'peak': float(np.max(np.abs(values))), 'rms': float(np.sqrt(np.mean(values ** 2))),
            'dc': float(np.mean(values)), 'boundary_jump': float(abs(values[0] - values[-1])),
            'interior_step_rms': float(np.sqrt(np.mean(delta ** 2)))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--spec', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--ffmpeg', type=Path, required=True)
    parser.add_argument('--ffprobe', type=Path, required=True)
    args = parser.parse_args()
    if args.output.exists():
        parser.error('Output must be a new directory; existing artifacts are never overwritten')
    spec_raw = args.spec.read_bytes()
    config = json.loads(spec_raw.decode('utf-8'))
    if config.get('authoring_mode') == 'recorded_layers':
        parser.error('This spec uses approved recording inputs; use tools/altar_audio_samples.py with an explicit --source-dir')
    rate = config['sample_rate']
    for item in config['events'].values():
        if not (0 < item['duration'] <= 15 and 1 <= item['variants'] <= 4 and 0 < item['peak'] <= .5):
            parser.error('Synthesis spec exceeds this tool scope')
    for binary in [args.ffmpeg, args.ffprobe]:
        if not binary.is_file():
            parser.error('Missing explicit audio executable')
    args.output.mkdir(parents=True)
    versions = {}
    for name, binary in [('ffmpeg', args.ffmpeg), ('ffprobe', args.ffprobe)]:
        result = subprocess.run([str(binary), '-version'], check=True, capture_output=True, encoding='utf-8')
        versions[name] = result.stdout.splitlines()[0]
    artifacts = []
    previews = []
    entries = {}
    for event, item in config['events'].items():
        paths = []
        for variant in range(item['variants']):
            asset = event + (f'_{variant + 1}' if item['variants'] > 1 else '')
            seed = int.from_bytes(hashlib.sha256(f'{config["seed"]}:{asset}'.encode()).digest()[:8], 'big')
            values, layers = render(item, rate, seed)
            repeated, _ = render(item, rate, seed)
            if not np.array_equal(values, repeated):
                raise ValueError('Non-deterministic authoring render')
            wav = args.output / 'native' / (asset + '.wav')
            write_wave(wav, values, rate)
            for name, layer in layers.items():
                write_wave(args.output / 'stems' / asset / (name + '.wav'), layer, rate)
            ogg = args.output / 'game' / (asset + '.ogg')
            ogg.parent.mkdir(exist_ok=True)
            # Preserve the full one-shot through short-file Vorbis tail trimming.
            # Loops are never padded; exact decoded loop frame counts remain required.
            padding = [] if item['loop'] else ['-af', 'apad=pad_len=256']
            subprocess.run([str(args.ffmpeg), '-n', '-nostdin', '-v', 'error', '-i', str(wav), *padding,
                            '-map_metadata', '-1', '-c:a', 'libvorbis', '-q:a', '5', str(ogg)], check=True, capture_output=True)
            if not ogg.is_file() or ogg.stat().st_size < 100:
                raise RuntimeError('Encoder did not create a real artifact')
            metadata = json.loads(subprocess.run([str(args.ffprobe), '-v', 'error', '-show_entries',
                    'stream=codec_name,channels,sample_rate', '-of', 'json', str(ogg)],
                    check=True, capture_output=True, encoding='utf-8').stdout)['streams']
            if len(metadata) != 1 or metadata[0] != {'codec_name': 'vorbis', 'sample_rate': str(rate), 'channels': 1}:
                raise ValueError('Invalid game codec/channel/rate')
            decoded_raw = subprocess.run([str(args.ffmpeg), '-nostdin', '-v', 'error', '-i', str(ogg),
                    '-f', 'f32le', '-ac', '1', '-ar', str(rate), 'pipe:1'], check=True, capture_output=True).stdout
            decoded = np.frombuffer(decoded_raw, dtype='<f4').astype(np.float64)
            valid_length = len(decoded) == len(values) if item['loop'] else len(values) <= len(decoded) <= len(values) + 256
            if not valid_length or not np.isfinite(decoded).all() or not .01 < np.max(np.abs(decoded)) < .8:
                raise ValueError('Decoded length, finite signal or headroom check failed')
            decoded_stats = metrics(decoded, rate)
            if item['loop'] and decoded_stats['boundary_jump'] > max(.008, 5 * decoded_stats['interior_step_rms']):
                raise ValueError('Encoded loop boundary requires revision')
            paths.append({'name': 'forbidden_hex:' + asset, 'attenuation_distance': 24})
            artifacts.append({'asset_id': asset, 'event_ids': ['forbidden_hex:' + event], 'origin': 'procedural',
                'source_spec_sha256': hashlib.sha256(spec_raw).hexdigest(), 'seed': seed,
                'native_path': str(wav), 'output_path': str(ogg), 'output_sha256': hashlib.sha256(ogg.read_bytes()).hexdigest(),
                'authoring': metrics(values, rate), 'decoded': decoded_stats, 'loop': item['loop'],
                'encoder_silent_padding_frames': 0 if item['loop'] else 256,
                'rights_status': 'original procedural project material; no external sample/model input; no new license assigned',
                'listening': 'not_checked', 'game': 'not_checked'})
            previews.append((asset, np.tile(decoded, 2 if item['loop'] else 1)))
        entries[event] = {'subtitle': 'subtitles.forbidden_hex.' + event, 'sounds': paths}
    joined = []
    timeline = []
    cursor = 0
    for asset, values in previews:
        timeline.append({'asset': asset, 'start_seconds': cursor / rate, 'duration_seconds': len(values) / rate})
        joined.extend([values, np.zeros(rate)])
        cursor += len(values) + rate
    write_wave(args.output / '试听合集.wav', np.concatenate(joined), rate)
    versions.update({'python': sys.version.split()[0], 'numpy': np.__version__,
                     'authoring_script_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest()})
    for name, value in [('audio-assets.json', {'tools': versions, 'assets': artifacts}),
                        ('sound-entries.json', entries), ('preview-timeline.json', timeline)]:
        (args.output / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'events': len(entries), 'files': len(artifacts), 'technical': 'pass', 'listening': 'not_checked'}, ensure_ascii=False))


if __name__ == '__main__':
    main()
