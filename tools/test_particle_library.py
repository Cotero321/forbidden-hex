from copy import deepcopy
import io
import json
import unittest
from unittest.mock import patch
import warnings
from zipfile import ZipFile

import particle_library as library


class GlobalParticleLibraryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = json.loads((library.ROOT / 'tools/data/particle_library.json').read_bytes())
        cls.resources, errors = library.resource_map(library.ROOT, cls.catalog['notices'])
        if errors:
            raise AssertionError(errors)

    def test_real_repository_contract(self):
        self.assertEqual(library.inspect(library.ROOT)['errors'], [])

    def test_recipe_search_separates_ids_prose_and_registered_cards(self):
        text = (library.ROOT / 'docs/visual-resources/particle-recipes.md').read_text(encoding='utf-8')
        index = library.authoring_recipes(text)
        self.assertTrue({'R01', 'R04', 'R06', 'R07'}.issubset(card['id'] for card in index))
        self.assertNotIn('instructions', index[0])
        self.assertEqual([card['id'] for card in library.authoring_recipes(text, ' r02 ')], ['R02'])
        self.assertIn('R06', [card['id'] for card in library.authoring_recipes(text, '薄光')])
        self.assertEqual(library.authoring_recipes(text, 'R999'), [])
        self.assertEqual(library.authoring_recipes(text, 'rng-vfx'), [])
        with self.assertRaises(ValueError):
            library.locate(self.catalog, 'R06')

    def test_recipe_reader_keeps_continuations_and_refuses_duplicate_ids(self):
        entry = '**R01  Test** first\n\nsecond\n'
        section = '## 配方卡\n' + entry
        self.assertEqual(library.authoring_recipes(section + '## Other\nthird', 'R01')[0]['instructions'], 'first\n\nsecond')
        for invalid in ('missing', '## 配方卡\n', section + entry):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                library.authoring_recipes(invalid)

    def test_authoring_id_is_not_a_particle_registry_id(self):
        ward = library.locate(self.catalog, 'forbidden_hex:magic/ward_impact')
        self.assertEqual(ward['bindings'], ['textures/magic/rework/ward_impact.png'])
        star = library.locate(self.catalog, 'forbidden_hex:spell_mote_xing_beam')
        self.assertEqual((star['wire_slot'], star['type']), (64, 'forbidden_hex:spell_mote'))
        self.assertIn(star['png'], self.resources)
        with self.assertRaises(ValueError):
            library.locate(self.catalog, 'forbidden_hex:missing')

    def test_swapped_atlas_and_changed_ink_order_fail_independently(self):
        key = library.ASSETS + 'particles/spell_mote.json'
        sprites = json.loads(self.resources[key])['textures']
        sprites[4], sprites[5] = sprites[5], sprites[4]
        changed = dict(self.resources, **{key: json.dumps({'textures': sprites}).encode()})
        self.assertTrue(library.check_resources(changed, self.catalog))
        layout = deepcopy(self.catalog['legacy_mote'])
        layout['inks'].reverse()
        self.assertTrue(library.check_axes(library.ROOT, layout))

    def test_event_strip_and_license_are_independent_gates(self):
        raw = dict(self.resources)
        raw[library.ASSETS + 'textures/magic/rework/ward_impact.png.mcmeta'] = b'{}'
        raw['META-INF/licenses/pixelfx-usage.txt'] = b'MIT'
        errors = library.check_resources(raw, self.catalog)
        self.assertTrue(any('shared mcmeta' in error for error in errors))
        self.assertTrue(any('attribution' in error for error in errors))

    def test_archive_rejects_missing_duplicate_changed_and_stale_entries(self):
        key = library.ASSETS + 'textures/particle/example.png'
        blob = io.BytesIO()
        with ZipFile(blob, 'w') as archive:
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                for _ in range(2):
                    archive.writestr(key, b'new')
            archive.writestr(key + '.mcmeta', b'{}')
            archive.writestr('META-INF/example.txt', b'old')
            archive.writestr('META-INF/jarjar/metadata.json', b'{}')
            archive.writestr('assets/apricityui/old.html', b'old')
        with ZipFile(blob) as archive:
            errors = library.check_archive(archive, {key: b'new', 'missing': b'x', 'META-INF/example.txt': b'new'})
        for fragment in ('count 2', 'count 0', 'stale extra', 'archive differs', 'nested mod', 'ApricityUI', 'mod identity'):
            self.assertTrue(any(fragment in error for error in errors), fragment)

    def test_archive_rejects_hidden_legacy_menu_class(self):
        legacy_slot = 'com/example/akaishi/forbidden/gui/LegacyMenu$1$1.class'
        blob = io.BytesIO()
        with ZipFile(blob, 'w') as archive:
            archive.writestr(legacy_slot, b'\xca\xfe\xba\xbe\x00com/sighs/apricityui/screen/ApricityContainerMenu$UiSlot')
        with ZipFile(blob) as archive:
            errors = library.check_archive(archive, {})
        self.assertIn('unexpected ApricityUI class reference in the release artifact: ' + legacy_slot, errors)

    def test_old_magic_texture_cannot_disappear_alongside_its_notice(self):
        raw = dict(self.resources)
        key = 'META-INF/third_party_notices.txt'
        raw[key] = b'\n'.join(line for line in raw[key].splitlines() if b'magic/vfx_wisp.png' not in line)
        del raw[library.ASSETS + 'textures/magic/vfx_wisp.png']
        self.assertTrue(any('vfx_wisp' in error for error in library.check_resources(raw, self.catalog)))

    def test_relabeling_upstream_file_does_not_pass_attribution_check(self):
        raw = dict(self.resources)
        key = 'META-INF/third_party_notices.txt'
        raw[key] = raw[key].replace(b'<- star_streak.png', b'<- another.png')
        self.assertTrue(any('legacy source mapping changed' in error for error in library.check_resources(raw, self.catalog)))

    def test_wrong_ward_attribution_and_wire_regressions(self):
        raw = dict(self.resources)
        raw['META-INF/third_party_notices.txt'] += b'\n magic/rework/ward_impact.png <- carian_glint.png\n'
        self.assertTrue(any('incorrectly attributed' in error for error in library.check_resources(raw, self.catalog)))
        base = library.ROOT / library.JAVA / 'magic/particle'
        selection = (base / 'AkaishiMagicParticles.java').read_text(encoding='utf-8')
        codec = (base / 'SpellMoteOptions.java').read_text(encoding='utf-8')
        self.assertTrue(library.legacy_source_guard(selection.replace('ink * CARRIER_COUNT + carrier.ordinal()', 'carrier.ordinal() * INK_COUNT + ink'), codec))
        self.assertTrue(library.legacy_source_guard(selection, codec.replace('variant & 0xFF', 'variant & 0x3F')))

    def test_new_working_asset_is_not_an_approved_release_asset(self):
        key = library.ASSETS + 'textures/particle/new_glint.png'
        raw = dict(self.resources, **{key: b'candidate'})
        self.assertEqual(library.unaudited_assets(library.ROOT, raw, self.catalog), [key])

    def test_host_index_retains_uncataloged_calls_and_labels_fixtures(self):
        fixture = (library.JAVA / 'forge/client/visual/ClientSanityVisualSceneTest.java').as_posix()
        unknown = 'src/main/java/example/Ambient.java'
        with patch.object(library, 'find_calls', return_value={fixture: ['trail'], unknown: ['addParticle']}):
            hosts = {item['path']: item for item in library.host_index(library.ROOT, self.catalog)}
        self.assertEqual(hosts[fixture]['domain'], 'test')
        self.assertEqual(hosts[unknown]['effect_cards'], [])
        self.assertEqual(hosts[unknown]['domain'], 'unclassified')

    def test_wrong_same_domain_host_with_valid_method_fails(self):
        ward = library.locate(self.catalog, 'forbidden_hex:magic/ward_impact')
        path, symbol = ward['entry'].split('#')
        code = (library.ROOT / library.JAVA / path).read_text(encoding='utf-8')
        self.assertTrue(library.check_entry(code, symbol, self.catalog['entry_witness'][ward['id']]))
        self.assertFalse(library.check_entry(code, symbol, self.catalog['entry_witness']['forbidden_hex:magic/spell_impact']))
