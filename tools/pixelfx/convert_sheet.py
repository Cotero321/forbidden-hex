"""Bounded, dependency-free PixelFX RGBA8 atlas -> Minecraft animation converter.

This creates offline candidates, never installs game resources. Minecraft mcmeta
loops: a one-shot consumer MUST stop at manifest.playback_ticks.
"""
from __future__ import annotations

import argparse
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import struct
import zlib

SIGNATURE = b"\x89PNG\r\n\x1a\n"
MAX_PIXELS = 16_777_216
MAX_BYTES = 80_000_000
MAX_FRAMES = 4096


def integer(value, name, low=0, high=16384):
    if type(value) is not int or not low <= value <= high:
        raise ValueError(f"{name}: expected integer in [{low}, {high}]")
    return value


def _chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def encode_png(width, height, rgba):
    integer(width, "width", 1)
    integer(height, "height", 1)
    if width * height > MAX_PIXELS or len(rgba) != width * height * 4:
        raise ValueError("invalid RGBA buffer size")
    stride = width * 4
    raw = b"".join(b"\0" + rgba[y * stride:(y + 1) * stride] for y in range(height))
    return (SIGNATURE + _chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + _chunk(b"IDAT", zlib.compress(raw, 9)) + _chunk(b"IEND", b""))


def decode_png(blob):
    """Only noninterlaced RGBA8; CRC, stream size and all five filters checked."""
    if len(blob) > MAX_BYTES or not blob.startswith(SIGNATURE):
        raise ValueError("not a bounded PNG")
    pos, size, packed, ended, idat_closed = 8, None, bytearray(), False, False
    while pos < len(blob):
        if pos + 12 > len(blob):
            raise ValueError("truncated PNG chunk")
        n = struct.unpack_from(">I", blob, pos)[0]
        kind = blob[pos + 4:pos + 8]
        end = pos + 12 + n
        if end > len(blob):
            raise ValueError("truncated PNG data")
        data = blob[pos + 8:pos + 8 + n]
        crc = struct.unpack_from(">I", blob, pos + 8 + n)[0]
        if zlib.crc32(kind + data) != crc:
            raise ValueError("PNG CRC mismatch")
        if size is None and kind != b"IHDR":
            raise ValueError("IHDR must be first")
        if kind == b"IHDR":
            if size is not None or n != 13:
                raise ValueError("invalid IHDR")
            w, h, depth, mode, comp, filt, interlace = struct.unpack(">IIBBBBB", data)
            integer(w, "PNG width", 1)
            integer(h, "PNG height", 1)
            if w * h > MAX_PIXELS or (depth, mode, comp, filt, interlace) != (8, 6, 0, 0, 0):
                raise ValueError("only bounded, noninterlaced RGBA8 PNG supported")
            size = w, h
        elif kind == b"IDAT":
            if idat_closed:
                raise ValueError("non-contiguous IDAT")
            packed.extend(data)
        elif kind == b"IEND":
            if n or not packed or end != len(blob):
                raise ValueError("invalid IEND/trailing data")
            ended = True
            break
        else:
            if packed:
                idat_closed = True
            if not kind[0] & 32:
                raise ValueError(f"unsupported critical PNG chunk {kind!r}")
        pos = end
    if not ended or size is None:
        raise ValueError("incomplete PNG")
    w, h = size
    expected = h * (w * 4 + 1)
    dec = zlib.decompressobj()
    raw = dec.decompress(packed, expected + 1)
    if len(raw) != expected or not dec.eof or dec.unused_data or dec.unconsumed_tail:
        raise ValueError("invalid/bounded PNG decompressed size")
    out, stride, at = bytearray(w * h * 4), w * 4, 0
    for y in range(h):
        method = raw[at]
        at += 1
        if method > 4:
            raise ValueError("unknown PNG filter")
        base = y * stride
        for x in range(stride):
            a = out[base + x - 4] if x >= 4 else 0
            b = out[base + x - stride] if y else 0
            c = out[base + x - stride - 4] if y and x >= 4 else 0
            if method == 0:
                pred = 0
            elif method == 1:
                pred = a
            elif method == 2:
                pred = b
            elif method == 3:
                pred = (a + b) // 2
            else:
                p = a + b - c
                da, db, dc = abs(p - a), abs(p - b), abs(p - c)
                pred = a if da <= db and da <= dc else b if db <= dc else c
            out[base + x] = (raw[at + x] + pred) & 255
        at += stride
    return w, h, bytes(out)


def unpack_frames(meta, width, height, rgba):
    m = meta["meta"]
    fx = m["pixelfx"]
    if m.get("format") != "RGBA8888" or m.get("scale") != "1" or m["size"] != {"w": width, "h": height}:
        raise ValueError("atlas format/scale/size mismatch")
    fw, fh = fx["frameSize"]
    integer(fw, "frame width", 1)
    integer(fh, "frame height", 1)
    frames = meta["frames"]
    if not isinstance(frames, list) or not 1 <= len(frames) <= MAX_FRAMES:
        raise ValueError("expected bounded ordered frames array")
    if integer(fx["frames"], "frame count", 1, MAX_FRAMES) != len(frames) or fw * fh * len(frames) > MAX_PIXELS:
        raise ValueError("frame count/pixel limit")
    integer(fh * len(frames), "Minecraft strip height", 1)
    px, py = fx["pivot"]
    # Explicit pivot, including legitimate off-canvas origins; never silently center.
    for v in (px, py):
        if type(v) not in (int, float) or not -16384 <= v <= 16384:
            raise ValueError("invalid pivot")
    if type(fx["loop"]) is not bool:
        raise ValueError("loop must be boolean")
    fps_value = fx["fps"]
    if type(fps_value) not in (int, float):
        raise ValueError("numeric fps required")
    fps = Fraction(str(fps_value))
    if not 0 < fps <= 240:
        raise ValueError("fps outside (0,240]")
    result, occupied = [], set()
    for f in frames:
        if f.get("rotated") is not False or f.get("trimmed") is not False:
            raise ValueError("rotated/trimmed frames unsupported")
        if f["sourceSize"] != {"w": fw, "h": fh} or f["spriteSourceSize"] != {"x": 0, "y": 0, "w": fw, "h": fh}:
            raise ValueError("source rectangle mismatch")
        r = f["frame"]
        x, y = integer(r["x"], "x"), integer(r["y"], "y")
        if integer(r["w"], "rect width", 1) != fw or integer(r["h"], "rect height", 1) != fh or x + fw > width or y + fh > height:
            raise ValueError("frame outside atlas or inconsistent dimensions")
        # PixelFX grid contract permits variable column counts, no overlap/crops.
        if x % fw or y % fh or (x, y) in occupied:
            raise ValueError("not a unique aligned frame cell")
        occupied.add((x, y))
        duration = integer(f["duration"], "source frame duration", 1, 1_000_000)
        if duration != int(Fraction(1000, 1) / fps + Fraction(1, 2)):
            raise ValueError("variable/edited duration unsupported: expected PixelFX rounded 1000/fps")
        result.append(b"".join(rgba[((y + row) * width + x) * 4:((y + row) * width + x + fw) * 4] for row in range(fh)))
    return fw, fh, result, fps, [px, py], fx["loop"]


def timeline(count, fps):
    total = Fraction(count * 20, 1) / fps
    ticks = (total.numerator + total.denominator - 1) // total.denominator
    if ticks > 24000:
        raise ValueError("animation exceeds 20-minute offline limit")
    indices = [min(count - 1, int(Fraction(j, 20) * fps)) for j in range(ticks)]
    runs = []
    for i in indices:
        if runs and runs[-1]["index"] == i:
            runs[-1]["time"] += 1
        else:
            runs.append({"index": i, "time": 1})
    return indices, runs


def convert(sheet: Path, metadata: Path, output: Path):
    if output.exists():
        raise FileExistsError(f"refusing existing output: {output}")
    if sheet.stat().st_size > MAX_BYTES or metadata.stat().st_size > 4_000_000:
        raise ValueError("input file limit")
    png = sheet.read_bytes()
    source_json = metadata.read_bytes()
    meta = json.loads(source_json.decode("utf-8-sig"))
    if meta["meta"]["image"] != sheet.name:
        raise ValueError("metadata image does not match explicit input")
    w, h, rgba = decode_png(png)
    fw, fh, frames, fps, pivot, loop = unpack_frames(meta, w, h, rgba)
    mapping, runs = timeline(len(frames), fps)
    strip = encode_png(fw, fh * len(frames), b"".join(frames))
    name = sheet.stem + ".png"
    mcmeta = {"animation": {"width": fw, "height": fh, "frametime": 1, "interpolate": False, "frames": runs}}
    manifest = {
        "schema_version": 1, "pixelfx_id": meta["meta"]["pixelfx"]["id"],
        "source_png_sha256": hashlib.sha256(png).hexdigest(),
        "source_json_sha256": hashlib.sha256(source_json).hexdigest(),
        "output_png_sha256": hashlib.sha256(strip).hexdigest(),
        "frame_size": [fw, fh], "source_frames": len(frames), "pivot_pixels": pivot,
        "source_fps": str(fps), "target_tps": 20, "source_loop": loop,
        "playback_ticks": len(mapping), "tick_to_source_frame": mapping,
        "source_duration_seconds": str(Fraction(len(frames), 1) / fps),
        "mcmeta_always_loops": True, "requires_consumer_stop": not loop,
        "alpha_policy": "RGBA copied unchanged; source must encode straight alpha",
        "timing_policy": "uniform fps authoritative; rounded millisecond duration validated",
        "all_source_frames_preserved": True,
        "game_validation": "not_checked",
    }
    # Complete validation/encoding before first write. A concurrent creator fails.
    output.mkdir(parents=True, exist_ok=False)
    (output / name).write_bytes(strip)
    for target, value in [(name + ".mcmeta", mcmeta), ("conversion.json", manifest)]:
        (output / target).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sheet", type=Path, required=True)
    parser.add_argument("--metadata", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True, help="new directory; never overwrites")
    args = parser.parse_args()
    try:
        result = convert(args.sheet, args.metadata, args.out)
    except (ValueError, KeyError, TypeError, OSError, zlib.error) as exc:
        parser.exit(2, f"conversion rejected: {exc}\n")
    print(json.dumps(result, ensure_ascii=True))


if __name__ == "__main__":
    main()
