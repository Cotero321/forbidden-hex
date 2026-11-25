"""Format/conservation counterexamples; all writes confined to TemporaryDirectory."""
import json
from pathlib import Path
import struct
import tempfile
import unittest
import zlib

from convert_sheet import (SIGNATURE, _chunk, convert, decode_png, encode_png,
                           timeline, unpack_frames)
from fractions import Fraction


def fixture():
    # Non-square 2x1 frames, off-center origin and straight partial alpha.
    rgba = bytes([200, 80, 40, 128, 0, 0, 0, 0, 33, 66, 99, 255, 9, 7, 5, 64])
    entries = [{"frame": {"x": i * 2, "y": 0, "w": 2, "h": 1},
                "rotated": False, "trimmed": False,
                "sourceSize": {"w": 2, "h": 1},
                "spriteSourceSize": {"x": 0, "y": 0, "w": 2, "h": 1},
                "duration": 33} for i in range(2)]
    meta = {"frames": entries, "meta": {"image": "test.png", "format": "RGBA8888", "scale": "1",
            "size": {"w": 4, "h": 1}, "pixelfx": {"id": "test", "fps": 30,
            "frameSize": [2, 1], "frames": 2, "pivot": [0, -1], "loop": False}}}
    return rgba, meta


class ConversionTest(unittest.TestCase):
    def test_all_png_filters_and_straight_alpha(self):
        # Independently form filtered rows; reconstruct exact RGBA including hidden RGB.
        rows = [bytes((x * 19 + y * 31) % 256 for x in range(12)) for y in range(5)]
        raw = bytearray()
        for y, row in enumerate(rows):
            raw.append(y)
            for x, v in enumerate(row):
                a, b, c = row[x - 4] if x >= 4 else 0, rows[y - 1][x] if y else 0, rows[y - 1][x - 4] if y and x >= 4 else 0
                if y == 0: p = 0
                elif y == 1: p = a
                elif y == 2: p = b
                elif y == 3: p = (a + b) // 2
                else:
                    q = a + b - c
                    p = min([(abs(q - a), 0, a), (abs(q - b), 1, b), (abs(q - c), 2, c)])[2]
                raw.append((v - p) & 255)
        png = SIGNATURE + _chunk(b"IHDR", struct.pack(">IIBBBBB", 3, 5, 8, 6, 0, 0, 0)) + _chunk(b"IDAT", zlib.compress(raw)) + _chunk(b"IEND", b"")
        self.assertEqual(decode_png(png), (3, 5, b"".join(rows)))

    def test_crc_truncation_and_decompression_overrun_rejected(self):
        png = encode_png(1, 1, b"\x80\x40\x20\x80")
        corrupt = bytearray(png)
        corrupt[-1] ^= 1
        for bad in (bytes(corrupt), png[:-3], png + b"x",
                    SIGNATURE + _chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0)) + _chunk(b"IDAT", zlib.compress(bytes(500))) + _chunk(b"IEND", b"")):
            with self.subTest(size=len(bad)), self.assertRaises(ValueError):
                decode_png(bad)

    def test_30fps_has_no_rounded_millisecond_drift(self):
        indices, runs = timeline(301, Fraction(30))
        self.assertEqual(len(indices), 201)
        self.assertEqual(indices[:8], [0, 1, 3, 4, 6, 7, 9, 10])
        self.assertEqual(indices[-1], 300)
        self.assertEqual(sum(r["time"] for r in runs), 201)

    def test_slow_fractional_fps_repeats_ticks(self):
        indices, runs = timeline(3, Fraction("12.5"))
        self.assertEqual(indices, [0, 0, 1, 1, 2])
        self.assertEqual(runs, [{"index": 0, "time": 2}, {"index": 1, "time": 2}, {"index": 2, "time": 1}])

    def test_unsampled_terminal_frame_does_not_extend_playback(self):
        indices, _ = timeline(36, Fraction(30))
        self.assertEqual(len(indices), 24)
        self.assertEqual(indices[-1], 34)
        # Stop/delete on tick24; do not force frame35 and invent an extra tick.
        self.assertNotIn(35, indices)

    def test_unsupported_png_modes_and_huge_dimensions_rejected(self):
        for args in ((1, 1, 8, 2, 0, 0, 0), (1, 1, 8, 6, 0, 0, 1), (16385, 1, 8, 6, 0, 0, 0)):
            png = SIGNATURE + _chunk(b"IHDR", struct.pack(">IIBBBBB", *args)) + _chunk(b"IDAT", zlib.compress(bytes(5))) + _chunk(b"IEND", b"")
            with self.subTest(args=args), self.assertRaises(ValueError):
                decode_png(png)

    def test_unsupported_frame_contracts_fail(self):
        for mutate in (
            lambda m: m["frames"][0].update(rotated=True),
            lambda m: m["frames"][0].update(trimmed=True),
            lambda m: m["frames"][1]["frame"].update(x=0),
            lambda m: m["frames"][1]["frame"].update(x=4),
            lambda m: m["frames"][0]["sourceSize"].update(w=3),
            lambda m: m["meta"]["pixelfx"].update(fps=0),
            lambda m: m["meta"]["pixelfx"].update(fps=float("nan")),
            lambda m: m["meta"]["pixelfx"].update(frames=True),
            lambda m: m["meta"].update(scale="2"),
            lambda m: m["frames"][1].update(duration=66),
        ):
            rgba, meta = fixture()
            mutate(meta)
            with self.subTest(meta=meta), self.assertRaises(ValueError):
                unpack_frames(meta, 4, 1, rgba)

    def test_full_conversion_pixels_pivot_duration_and_no_overwrite(self):
        with tempfile.TemporaryDirectory(prefix="fh_pixelfx_") as tmp:
            root = Path(tmp)
            rgba, meta = fixture()
            sheet, data, out = root / "test.png", root / "test.json", root / "out"
            sheet.write_bytes(encode_png(4, 1, rgba))
            data.write_text(json.dumps(meta), encoding="utf-8")
            result = convert(sheet, data, out)
            self.assertEqual(decode_png((out / "test.png").read_bytes()), (2, 2, rgba))
            self.assertEqual(result["pivot_pixels"], [0, -1])
            self.assertTrue(result["requires_consumer_stop"])
            animation = json.loads((out / "test.png.mcmeta").read_text())["animation"]
            self.assertEqual([animation["width"], animation["height"]], [2, 1])
            before = {p.name: p.read_bytes() for p in out.iterdir()}
            with self.assertRaises(FileExistsError):
                convert(sheet, data, out)
            self.assertEqual(before, {p.name: p.read_bytes() for p in out.iterdir()})

    def test_bad_metadata_does_not_create_output(self):
        with tempfile.TemporaryDirectory(prefix="fh_pixelfx_") as tmp:
            root = Path(tmp)
            rgba, meta = fixture()
            meta["frames"][0]["trimmed"] = True
            (root / "test.png").write_bytes(encode_png(4, 1, rgba))
            (root / "test.json").write_text(json.dumps(meta), encoding="utf-8")
            with self.assertRaises(ValueError):
                convert(root / "test.png", root / "test.json", root / "out")
            self.assertFalse((root / "out").exists())


if __name__ == "__main__":
    unittest.main()
