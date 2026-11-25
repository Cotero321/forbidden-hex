import io
import json
import shutil
import struct
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path
from unittest.mock import patch

import export_sources as source


class SourceCopiesTest(unittest.TestCase):
    def test_ora_preserves_hidden_rgb_and_partial_alpha(self):
        rgba = bytes((9, 7, 5, 0, 200, 80, 40, 128, 255, 1, 0, 255))
        png = source.encode_png(3, 1, rgba)
        ora = source.ora_bytes('test', png, 3, 1, rgba)
        source.verify_ora(ora, png, 3, 1)
        with zipfile.ZipFile(io.BytesIO(ora)) as archive:
            self.assertEqual(source.decode_png(archive.read(source.LAYER)), (3, 1, rgba))
        other = source.encode_png(3, 1, bytes((0,)) + rgba[1:])
        with self.assertRaisesRegex(ValueError, 'differs'):
            source.verify_ora(ora, other, 3, 1)

    def test_notice_maps_both_columns_rejects_duplicate_destinations(self):
        line = ' particle/a.png <- x.png   particle/b.png <- x.png'
        self.assertEqual(source.mapping(line), {'particle/a.png': ('x.png', 1), 'particle/b.png': ('x.png', 1)})
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            source.mapping(line + '\n' + line)

    def test_unlisted_is_unknown_not_family_attribution(self):
        item = source.record_source('magic/unlisted.png', {}, '', '')
        self.assertEqual(item['status'], 'unknown')
        self.assertIsNone(item['upstream_png'])
        self.assertEqual(item['notices'], [])

    def test_real_notices_pin_only_two_brewing_commits_and_ward_generator(self):
        iron = (source.ROOT / source.RES / source.IRON).read_text(encoding='utf-8')
        usage = (source.ROOT / source.RES / source.USAGE).read_text(encoding='utf-8')
        maps = source.mapping(iron)
        legacy = source.legacy_textures(source.ROOT)
        self.assertTrue(legacy <= maps.keys() <= set(source.inventory(source.ROOT, legacy)))
        records = {name: source.record_source(name, maps, iron, usage) for name in maps}
        pinned = {name for name, item in records.items() if item['upstream_commit']}
        self.assertEqual(pinned, source.BREWING)
        self.assertEqual({records[name]['upstream_commit'] for name in pinned}, {'b365fb78e8912623ff0e9bab2f4cd8f5117f9a89'})
        ward = source.record_source(source.WARD, maps, iron, usage)
        self.assertEqual(ward['generator_commit'], '5294518ce7c72e48b6100a744596e0acf57f2826')
        self.assertEqual(ward['notices'], list(source.PIXELFX))
        self.assertIsNone(ward['upstream_png'])
        with self.assertRaisesRegex(ValueError, 'attribution missing'):
            source.record_source(source.WARD, maps, iron, '')

    def test_preview_composites_only_on_checkerboard(self):
        rgba = bytes((200, 80, 40, 128))
        self.assertEqual(source.decode_png(source.sheet([(1, 1, rgba)], 1, 1)), (1, 1, bytes((117, 57, 37, 255))))

    def test_wide_preview_preserves_both_ends_and_centers_single_row(self):
        left, right = bytes((255, 0, 0, 255)), bytes((0, 255, 0, 255))
        _, _, preview = source.decode_png(source.sheet([(64, 1, left * 32 + right * 32)], 1, 8))
        self.assertEqual(preview[3 * 32:4 * 32], left * 4 + right * 4)
        self.assertEqual(preview[4 * 32:5 * 32], bytes((34, 34, 34, 255)) * 8)

    def test_existing_or_repository_output_refused_before_writes(self):
        with patch.object(source, 'write_new') as write:
            with self.assertRaisesRegex(ValueError, 'outside'):
                source.package(source.ROOT, source.ROOT / 'src', verify=False)
            with self.assertRaises(FileExistsError):
                source.package(source.ROOT / 'src', source.ROOT / 'tools', verify=False)
            write.assert_not_called()


class AdditionalTextureTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / 'fixture'
        self.out = Path(temp.name) / 'new-package'
        self.legacy = source.legacy_textures(source.ROOT)
        inputs = ([source.CATALOG] + [source.RES / name for name in (source.IRON, *source.PIXELFX)]
                  + [source.TEXTURES / name for name in self.legacy | {source.WARD}])
        for relative in inputs:
            destination = self.root / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source.ROOT / relative, destination)

    def test_92nd_tall_static_keeps_one_cell_all_pixels_and_unknown_source(self):
        name = 'magic/nested/new-shape.v2.png'
        width, height = 8, 120
        red, blue = bytes((255, 0, 0, 255)), bytes((0, 0, 255, 255))
        rgba = red * width + bytes((200, 80, 40, 128)) * width * (height - 2) + blue * width
        png = source.encode_png(width, height, rgba)
        source.write_new(self.root / source.TEXTURES / name, png)
        summary = source.package(self.root, self.out, verify=False)
        self.assertEqual(source.package(self.root, self.out, verify=True), summary)
        self.assertEqual((summary['assets'], summary['ward_frames']), (92, 15))
        self.assertEqual(summary['unknown_source_ids'], ['forbidden_hex:textures/' + name])
        manifest = json.loads((self.out / 'manifest.json').read_bytes())
        item = next(record for record in manifest['assets'] if record['texture_path'] == name)
        self.assertEqual((item['size'], item['preview']['cells'], item['provenance']['status']), ([width, height], 1, 'unknown'))
        self.assertNotIn('playback', item['provenance'])
        self.assertEqual(item['rgba_sha256'], source.sha(rgba))
        source.verify_ora((self.out / item['working_copy']).read_bytes(), png, width, height)
        self.assertIn(item['working_copy'], (self.out / 'index.html').read_text(encoding='utf-8'))
        preview = item['preview']
        sheet_w, _, pixels = source.decode_png((self.out / preview['sheet']).read_bytes())
        row, col = divmod(preview['first_cell'], manifest['previews'][preview['sheet']]['columns'])

        def pixel(dx, dy):
            offset = ((96 * row + dy) * sheet_w + 96 * col + dx) * 4
            return pixels[offset:offset+4]

        self.assertEqual((pixel(45, 0), pixel(50, 95)), (red, blue))
        for dx in (44, 51):
            self.assertEqual(len(set(pixel(dx, 0)[:3])), 1)

    def test_missing_or_resized_baseline_not_replaced_by_extra(self):
        base = self.root / source.TEXTURES
        existing = 'particle/spell_mote_san.png'
        (base / existing).rename(base / 'particle/another.png')
        with self.assertRaisesRegex(ValueError, 'missing baseline PNG: ' + existing):
            source.inventory(self.root, self.legacy)
        source.write_new(base / existing, source.encode_png(2, 1, bytes(8)))
        with self.assertRaisesRegex(ValueError, existing + ': expected baseline dimensions'):
            source.package(self.root, self.out, verify=False)

    def test_unsupported_png_or_animation_reports_asset_and_reason(self):
        def chunk(kind, data):
            return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))

        rgba = source.encode_png(1, 1, bytes(4))
        rgb = (rgba[:8] + chunk(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 2, 0, 0, 0))
               + chunk(b'IDAT', zlib.compress(bytes(4))) + chunk(b'IEND', b''))
        apng = rgba[:33] + chunk(b'acTL', struct.pack('>II', 1, 0)) + rgba[33:]
        for filename, data, reason in [('rgb.png', rgb, 'RGBA8'), ('anim.png', apng, 'APNG'), ('sidecar.png', rgba, 'mcmeta animation')]:
            name = 'particle/' + filename
            path = self.root / source.TEXTURES / name
            source.write_new(path, data)
            if filename == 'sidecar.png':
                source.write_new(path.with_suffix('.png.mcmeta'), b'{"animation":{}}')
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, name + ': .*' + reason):
                source.read_texture(path, name)


if __name__ == '__main__':
    unittest.main()
