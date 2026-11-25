"""Sound-audit fixtures are synthetic headers, not decoded/playable audio."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from sound_resource_audit import audit_sounds


TEST_OUTPUT_ROOT = Path(os.environ.get(
    "FH_SOUND_TEST_ROOT", "E:/项目文件/协作资料/ForbiddenHex/技能强化/2026-11-06/验证"))


def ogg_page(packet: bytes, *, lacing: bytes | None = None, flags=2) -> bytes:
    """CRC intentionally zero: evidence covers header parsing, never Ogg decoding."""
    if lacing is None:
        lacing = bytes([255] * (len(packet) // 255) + [len(packet) % 255])
    return b"OggS" + bytes((0, flags)) + struct.pack("<QIIIB", 0, 1, 0, 0, len(lacing)) + lacing + packet


def vorbis_identification(*, channels=1, sample_rate=32000) -> bytes:
    return ogg_page(b"\x01vorbis" + struct.pack("<IBIiiiBB", 0, channels, sample_rate, 0, 0, 0, 0xB8, 1))


class SoundResourceAuditTests(unittest.TestCase):
    def setUp(self):
        TEST_OUTPUT_ROOT.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(prefix="sound-fixture-", dir=TEST_OUTPUT_ROOT)
        self.addCleanup(self.temporary.cleanup)
        self.base = Path(self.temporary.name)
        self.project = self.base / "project"
        self.project.mkdir()
        self.profile = self.project / "profile.json"
        self.write_json(self.profile, {"resource_roots": ["main", "generated"], "baseline": {"namespace": "forbidden_hex"}})
        for root in ("main", "generated"):
            (self.project / root).mkdir()

    @staticmethod
    def write_json(path, value):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value, ensure_ascii=False), encoding="utf-8")

    def resource(self, relative, *, root="main", namespace="forbidden_hex"):
        path = self.project / root / "assets" / namespace / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        return path

    def sounds(self, values, **options):
        self.write_json(self.resource("sounds.json", **options), values)

    def subtitles(self, values=None, **options):
        values = values or {"sub.test": "Sound"}
        for language in ("en_us", "zh_cn"):
            self.write_json(self.resource(f"lang/{language}.json", **options), values)

    def media(self, name="test", content=None, **options):
        path = self.resource(f"sounds/{name}.ogg", **options)
        path.write_bytes(vorbis_identification() if content is None else content)
        return path

    def valid(self, *, entry="forbidden_hex:test", event="test", subtitle=True):
        definition = {"sounds": [entry]}
        if subtitle:
            definition["subtitle"] = "sub.test"
            self.subtitles()
        self.sounds({event: definition})
        self.media()

    def audit(self, **options):
        return audit_sounds(self.project, self.profile, **options)

    @staticmethod
    def kinds(result):
        return {issue["kind"] for issue in result["issues"]["items"]}

    def test_valid_header_remains_partial_and_does_not_certify_audio(self):
        self.valid()
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])
        self.assertEqual(1, result["counts"]["vorbis_identification_headers"])
        headers = [item["header"] for item in result["inputs"]["items"] if "header" in item]
        self.assertEqual(("vorbis", 1, 32000), (headers[0]["codec"], headers[0]["channels"], headers[0]["sample_rate"]))
        self.assertFalse(headers[0]["complete_decode_checked"])
        self.assertTrue(any("listening" in entry for entry in result["not_checked"]))
        self.assertTrue(any("licenses" in entry for entry in result["not_checked"]))

    def test_missing_explicit_local_ogg_fails(self):
        self.valid(entry="forbidden_hex:missing")
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("missing_ogg", self.kinds(result))

    def test_main_generated_namespaces_are_both_checked(self):
        self.valid()
        self.sounds({"other": {"sounds": ["second:missing"]}}, root="generated", namespace="second")
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertEqual(["forbidden_hex", "second"], result["coverage"]["namespaces"])
        self.assertEqual(2, result["counts"]["definitions"])
        missing = next(issue for issue in result["issues"]["items"] if issue["kind"] == "missing_ogg")
        self.assertEqual("second:other", missing["event_id"])

    def test_cross_namespace_file_and_global_subtitle_lookup_are_valid(self):
        self.sounds({"test": {"subtitle": "sub.shared", "sounds": ["second:other"]}})
        self.media("other", namespace="second", root="generated")
        self.subtitles({"sub.shared": "Shared translation"}, namespace="language_only", root="generated")
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])
        self.assertEqual(1, result["counts"]["vorbis_identification_headers"])

    def test_global_translation_value_conflict_fails(self):
        self.valid()
        self.subtitles({"sub.test": "Conflicting"}, namespace="second", root="generated")
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("conflicting_translation_key", self.kinds(result))

    def test_event_reference_resolves_across_namespaces(self):
        self.sounds({"test": {"sounds": [{"type": "event", "name": "second:other"}]}})
        self.sounds({"other": {"sounds": ["second:clip"]}}, root="generated", namespace="second")
        self.media("clip", namespace="second", root="generated")
        result = self.audit(event_ids=["forbidden_hex:test"])
        self.assertEqual("partial", result["status"])
        self.assertEqual(2, result["events"]["total_count"])
        self.assertEqual(0, result["counts"]["errors"])

    def test_local_event_reference_cycle_fails(self):
        self.sounds({"a": {"sounds": [{"type": "event", "name": "forbidden_hex:b"}]},
                     "b": {"sounds": [{"type": "event", "name": "forbidden_hex:a"}]}})
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("event_reference_cycle", self.kinds(result))

    def test_long_event_chain_is_iterative_and_does_not_overflow(self):
        definitions = {f"e{i}": {"sounds": [{"type": "event", "name": f"forbidden_hex:e{i + 1}"}]}
                       for i in range(1500)}
        definitions["e1500"] = {"sounds": []}
        self.sounds(definitions)
        result = self.audit(event_ids=["forbidden_hex:e0"], limit=2)
        self.assertEqual("partial", result["status"])
        self.assertEqual(1501, result["events"]["total_count"])
        self.assertEqual(2, result["events"]["count"])
        self.assertTrue(result["events"]["has_more"])

    def test_missing_local_event_fails(self):
        self.sounds({"test": {"sounds": [{"name": "forbidden_hex:absent", "type": "event"}]}})
        self.assertIn("missing_event", self.kinds(self.audit()))

    def test_declared_subtitle_missing_chinese_key_fails(self):
        self.valid()
        self.write_json(self.resource("lang/zh_cn.json"), {"different": "Something else"})
        result = self.audit()
        self.assertEqual("fail", result["status"])
        missing = next(issue for issue in result["issues"]["items"] if issue["kind"] == "missing_subtitle_translation")
        self.assertEqual("zh_cn", missing["language"])

    def test_omitted_subtitle_and_sounds_are_valid_vanilla_fields(self):
        self.sounds({"silent": {"replace": False}})
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])
        self.assertEqual(1, result["counts"]["events_without_declared_subtitle"])

    def test_vanilla_subtitle_without_local_language_is_contract_error_only(self):
        self.sounds({"test": {"subtitle": "subtitles.block.note_block.harp", "sounds": ["minecraft:block/note_block/harp"]}})
        result = self.audit()
        self.assertEqual("fail", result["status"])
        missing = [issue for issue in result["issues"]["items"] if issue["kind"] == "missing_subtitle_translation"]
        self.assertEqual(2, len(missing))
        self.assertTrue(all("runtime absence is not established" in issue["message"] for issue in missing))
        self.assertIn("missing local keys do not prove runtime absence", result["coverage"]["subtitle_lookup"])
        self.assertTrue(any("Base-game/dependency language" in entry for entry in result["not_checked"]))

    def test_opus_is_not_approved_as_vorbis(self):
        self.valid()
        self.media(content=ogg_page(b"OpusHead" + bytes(11)))
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("opus_not_vorbis", self.kinds(result))
        self.assertEqual(0, result["counts"]["vorbis_identification_headers"])

    def test_fragmented_packet_is_partial_and_not_header_approval(self):
        self.valid()
        self.media(content=ogg_page(b"\x01vorbis" + bytes(248), lacing=b"\xff"))
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertIn("fragmented_identification_packet", self.kinds(result))
        self.assertEqual(0, result["counts"]["vorbis_identification_headers"])

    def test_unknown_ogg_codec_is_partial(self):
        self.valid()
        self.media(content=ogg_page(b"unknown-format"))
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertIn("unknown_ogg_codec", self.kinds(result))

    def test_external_references_are_not_claimed_missing(self):
        self.sounds({"test": {"sounds": ["external:some_sound", {"name": "minecraft:external_event", "type": "event"}]}})
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])
        self.assertIn("external_ogg_not_checked", self.kinds(result))
        self.assertIn("external_event_not_checked", self.kinds(result))
        self.assertEqual(["external", "minecraft"], result["external_namespaces"]["items"])

    def test_unqualified_sound_name_uses_minecraft_namespace(self):
        self.valid(entry="test")
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["vorbis_identification_headers"])
        issue = next(issue for issue in result["issues"]["items"] if issue["kind"] == "external_ogg_not_checked")
        self.assertEqual("minecraft:test", issue["reference"])

    def test_same_resource_path_conflict_fails_even_with_disjoint_keys(self):
        self.valid()
        self.sounds({"second": {"sounds": []}}, root="generated")
        self.subtitles({"different": "Disjoint"}, root="generated")
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("duplicate_resource_path", self.kinds(result))
        self.assertEqual(2, result["counts"]["definitions"])

    def test_duplicate_referenced_ogg_across_roots_fails(self):
        self.valid()
        self.media(root="generated")
        result = self.audit()
        self.assertEqual("fail", result["status"])
        duplicate = next(issue for issue in result["issues"]["items"] if issue["kind"] == "duplicate_resource_path")
        self.assertEqual("sounds/test.ogg", duplicate["resource"])

    def test_duplicate_json_keys_and_nonfinite_numbers_fail(self):
        for body in ('{"test":{"sounds":[]},"test":{"sounds":[]}}',
                     '{"test":{"sounds":[{"name":"forbidden_hex:test","volume":NaN}]}}',
                     '{"test":{"sounds":[{"name":"forbidden_hex:test","pitch":1e400}]}}'):
            with self.subTest(body=body):
                self.resource("sounds.json").write_text(body, encoding="utf-8")
                result = self.audit()
                self.assertEqual("fail", result["status"])
                self.assertIn("invalid_json", self.kinds(result))

    def test_unknown_entry_and_fields_are_partial(self):
        self.sounds({"test": {"future": True, "sounds": [17, {"name": "forbidden_hex:test", "type": "future"}]}})
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertTrue({"unknown_event_field", "unsupported_sound_entry", "unsupported_sound_type"} <= self.kinds(result))

    def test_vanilla_parameters_have_no_arbitrary_volume_distance_cap(self):
        self.valid(entry={"name": "forbidden_hex:test", "type": "file", "volume": 100,
                          "pitch": 25, "weight": 700, "stream": False, "preload": True,
                          "attenuation_distance": 100000})
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])

    def test_invalid_basic_parameters_fail(self):
        self.valid(entry={"name": "forbidden_hex:test", "volume": 0, "pitch": -1,
                          "weight": 0, "stream": "true", "attenuation_distance": 1.5})
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertEqual(5, result["counts"]["errors"])

    def test_stereo_music_is_valid_and_positional_sfx_is_only_advice(self):
        self.sounds({"music.test": {"sounds": [{"name": "forbidden_hex:music/test", "stream": True}]},
                     "sfx": {"sounds": ["forbidden_hex:test"]}})
        self.media("music/test", vorbis_identification(channels=2, sample_rate=44100))
        self.media(content=vorbis_identification(channels=2))
        result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["counts"]["errors"])
        reviews = [issue for issue in result["issues"]["items"] if issue["kind"] == "positional_channel_review"]
        self.assertEqual(1, len(reviews))
        self.assertEqual("sfx", reviews[0]["event_id"].split(":")[1])

    def test_pagination_is_consistent_for_all_paged_sections(self):
        self.sounds({f"e{i}": {"sounds": [f"external{i}:test"]} for i in range(7)})
        result = self.audit(offset=2, limit=2)
        for name in ("issues", "events", "external_namespaces"):
            with self.subTest(name=name):
                section = result[name]
                self.assertEqual((7, 2, 2, True, 4), (section["total_count"], section["count"], section["offset"], section["has_more"], section["next_offset"]))
        self.assertEqual(0, result["inputs"]["count"])
        self.assertFalse(result["inputs"]["has_more"])

    def test_bad_requests_and_profile_traversal_are_rejected(self):
        self.valid()
        for options in ({"event_ids": []}, {"event_ids": ["test"]}, {"event_ids": [":test"]}, {"event_ids": ["forbidden_hex:test"] * 101},
                        {"offset": True}, {"offset": -1}, {"limit": 101}, {"limit": 0}):
            with self.subTest(options=options), self.assertRaises(ValueError):
                self.audit(**options)
        self.write_json(self.profile, {"resource_roots": ["../outside"]})
        with self.assertRaises(ValueError):
            self.audit()

    def test_reference_traversal_is_rejected_without_reading_outside(self):
        self.sounds({"test": {"sounds": ["forbidden_hex:../outside"]}})
        result = self.audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("invalid_sound_reference", self.kinds(result))

    def test_file_byte_limit_is_enforced(self):
        self.valid()
        path = self.resource("sounds/test.ogg")
        with path.open("wb") as stream:
            stream.truncate(16 * 1024 * 1024 + 1)
        with self.assertRaises(ValueError):
            self.audit()

    def test_total_json_and_event_entry_limits_are_enforced(self):
        self.valid()
        with patch("sound_resource_audit.MAX_JSON_BYTES", 10), self.assertRaises(ValueError):
            self.audit()
        self.sounds({"test": {"sounds": ["forbidden_hex:test"] * 1001}})
        with self.assertRaises(ValueError):
            self.audit()

    def test_total_declaration_limit_counts_duplicate_source_definitions(self):
        self.sounds({"a": {"sounds": []}, "b": {"sounds": []}})
        self.sounds({"a": {"sounds": []}, "b": {"sounds": []}}, root="generated")
        with patch("sound_resource_audit.MAX_EVENTS", 3), self.assertRaises(ValueError):
            self.audit()

    def test_ogg_open_is_streamed_with_bounded_read_requests(self):
        self.valid()
        path = self.resource("sounds/test.ogg")
        with path.open("ab") as stream:
            stream.write(b"\0" * 200000)
        original = Path.open
        read_sizes = []

        class ObservedFile:
            def __init__(self, stream):
                self.stream = stream

            def __enter__(self):
                return self

            def __exit__(self, *args):
                self.stream.close()

            def fileno(self):
                return self.stream.fileno()

            def read(self, size=-1):
                read_sizes.append(size)
                return self.stream.read(size)

        def observed_open(candidate, *args, **kwargs):
            stream = original(candidate, *args, **kwargs)
            return ObservedFile(stream) if candidate.suffix == ".ogg" else stream

        with patch.object(Path, "open", observed_open):
            result = self.audit()
        self.assertEqual("partial", result["status"])
        self.assertGreater(len(read_sizes), 3)
        self.assertTrue(all(0 < size <= 65536 for size in read_sizes))

    def test_junction_or_symlink_escape_is_rejected(self):
        outside = self.base / "outside"
        outside.mkdir()
        self.write_json(outside / "sounds.json", {"test": {"sounds": []}})
        assets = self.project / "main" / "assets"
        assets.mkdir()
        link = assets / "forbidden_hex"
        if os.name == "nt":
            # cmd is used only to create a test junction, never for delete/move.
            completed = subprocess.run(["cmd", "/c", "mklink", "/J", str(link), str(outside)],
                                       capture_output=True, check=False)
            self.assertEqual(0, completed.returncode, completed.stderr.decode(errors="replace"))
            self.addCleanup(lambda: os.rmdir(link) if link.exists() else None)
        else:
            link.symlink_to(outside, target_is_directory=True)
            self.addCleanup(lambda: link.unlink(missing_ok=True))
        with self.assertRaisesRegex(ValueError, "outside"):
            self.audit()

    def test_source_files_and_directory_inventory_remain_identical(self):
        self.valid()

        def snapshot():
            return {path.relative_to(self.project).as_posix(): hashlib.sha256(path.read_bytes()).hexdigest()
                    for path in self.project.rglob("*") if path.is_file()}

        before = snapshot()
        result = self.audit()
        self.assertEqual(before, snapshot())
        for item in result["inputs"]["items"]:
            self.assertEqual(before[item["path"]], item["sha256"])
        self.assertEqual(before["profile.json"], result["profile_sha256"])


if __name__ == "__main__":
    unittest.main()
