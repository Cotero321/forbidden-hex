"""Synthetic bounded GeckoLib contracts; fixtures stay in the E-drive evidence root."""
from __future__ import annotations

import copy
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image

import geckolib_asset_audit as audit


TEST_ROOT = Path("E:/项目文件/协作资料/ForbiddenHex/技能强化/2026-11-06/验证/gecko-fixtures")


def digest_tree(root):
    return {path.relative_to(root).as_posix(): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in root.rglob("*") if path.is_file()}


class GeckoLibAuditTests(unittest.TestCase):
    def setUp(self):
        TEST_ROOT.mkdir(parents=True, exist_ok=True)
        self.workspace = tempfile.TemporaryDirectory(prefix="contract-", dir=TEST_ROOT)
        self.addCleanup(self.workspace.cleanup)
        self.root = Path(self.workspace.name).resolve()
        self.assertTrue(self.root.is_relative_to(TEST_ROOT.resolve()))
        self.assets = self.root / "assets"
        self.assets.mkdir()
        self.profile = self.root / "profile.json"
        self.write(self.profile, {"allowed_asset_roots": [str(self.assets)]})
        self.geometry = self.assets / "test.geo.json"
        self.animation = self.assets / "test.animation.json"
        self.texture = self.assets / "atlas.png"
        self.geo = {"format_version": "1.12.0", "minecraft:geometry": [{
            "description": {"identifier": "geometry.test", "texture_width": 32, "texture_height": 32},
            "bones": [{"name": "root", "pivot": [0, 0, 0]},
                      {"name": "head", "parent": "root", "cubes": [
                          {"origin": [-1, 0, -1], "size": [2, 2, 2], "uv": [0, 0]}]}]}]}
        self.anim = {"format_version": "1.8.0", "animations": {"animation.test.idle": {
            "animation_length": 1, "loop": True, "bones": {"head": {"rotation": {
                "0": [0, 0, 0], "0.5": [10, 0, 0], "1": [0, 0, 0]}}}}}}
        self.write(self.geometry, self.geo)
        self.write(self.animation, self.anim)
        Image.new("RGBA", (32, 32), (3, 4, 5, 255)).save(self.texture)

    @staticmethod
    def write(path, value):
        path.write_text(json.dumps(value), encoding="utf-8")

    def run_audit(self, **kwargs):
        return audit.audit_geckolib(self.root, self.profile, str(self.geometry),
                                    [str(self.animation)], str(self.texture), **kwargs)

    @staticmethod
    def kinds(result):
        return {issue["kind"] for issue in result["issues"]["items"]}

    def test_positive_is_partial_hashes_actual_bytes_and_preserves_sources(self):
        before = digest_tree(self.root)
        result = self.run_audit(required_animations=["animation.test.idle"])
        self.assertEqual(("partial", 0, 0), (result["status"], result["error_count"], result["warning_count"]))
        self.assertEqual((2, 1, 1, 3), (result["bones"]["total_count"], result["cube_count"],
                                      result["clips"]["total_count"], result["keyframe_count"]))
        self.assertEqual([32, 32], result["texture_dimensions"])
        self.assertTrue(result["not_checked"])
        for item in result["inputs"]:
            self.assertEqual(hashlib.sha256(Path(item["path"]).read_bytes()).hexdigest(), item["sha256"])
            self.assertEqual("file_bytes_sha256", item["hash_type"])
        self.assertEqual(before, digest_tree(self.root))

    def test_parent_cycle_and_missing_parent_fail(self):
        bones = self.geo["minecraft:geometry"][0]["bones"]
        bones[0]["parent"] = "head"
        self.write(self.geometry, self.geo)
        self.assertIn("parent_cycle", self.kinds(self.run_audit()))
        bones[0]["parent"] = "missing"
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("missing_parent", self.kinds(result))

    def test_duplicate_bone_fails(self):
        self.geo["minecraft:geometry"][0]["bones"].append({"name": "head"})
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("fail", result["status"])
        self.assertIn("duplicate_bone", self.kinds(result))

    def test_required_clip_missing_is_error(self):
        result = self.run_audit(required_animations=["animation.test.attack"])
        self.assertEqual("fail", result["status"])
        self.assertIn("missing_required_animation", self.kinds(result))

    def test_shared_animation_extra_bone_is_warning_and_requires_intent(self):
        self.anim["animations"]["animation.test.idle"]["bones"]["other_model_bone"] = {"rotation": [0, 0, 0]}
        self.write(self.animation, self.anim)
        result = self.run_audit()
        self.assertEqual(("partial", 0, 1), (result["status"], result["error_count"], result["warning_count"]))
        self.assertIn("unmatched_animation_bone", self.kinds(result))
        self.assertTrue(any("explicit pairing intent" in value for value in result["not_checked"]))

    def test_expressions_custom_keyframes_and_mesh_remain_unknown(self):
        self.anim["animations"]["animation.test.idle"]["bones"]["head"]["rotation"] = {
            "0": ["query.anim_time * 10", 0, 0],
            "1": {"pre": [0, 0, 0], "post": [0, 0, 0], "lerp_mode": "bezier"}}
        self.geo["minecraft:geometry"][0]["bones"][0]["poly_mesh"] = {"positions": []}
        self.write(self.animation, self.anim)
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual(("partial", 0), (result["status"], result["error_count"]))
        self.assertTrue({"unsupported_keyframe_payload", "unsupported_bone_data"} <= self.kinds(result))
        self.assertTrue(any("Molang" in value for value in result["not_checked"]))

    def test_repeated_pre_post_payload_warnings_aggregate_without_losing_inventory(self):
        clip = self.anim["animations"]["animation.test.idle"]
        clip["animation_length"] = 3000
        clip["bones"]["head"]["rotation"] = {
            str(index): {"pre": [0, 0, 0], "post": [1, 0, 0]} for index in range(3000)}
        clip["bones"]["head"]["position"] = {"0": {"pre": [0, 0, 0], "post": [0, 1, 0]}}
        clip["bones"]["root"] = {"rotation": {"0": {"pre": [0, 0, 0], "post": [1, 0, 0]}}}
        self.write(self.animation, self.anim)
        result = self.run_audit()
        self.assertEqual(("partial", 0, 3), (result["status"], result["error_count"], result["warning_count"]))
        self.assertEqual((2, 1, 3002), (result["bones"]["total_count"], result["clips"]["total_count"], result["keyframe_count"]))
        issues = result["issues"]["items"]
        self.assertEqual([1, 1, 3000], sorted(issue["occurrences"] for issue in issues))
        self.assertEqual(3, len({(issue["bone"], issue["channel"]) for issue in issues}))
        self.assertTrue(any("Molang" in value for value in result["not_checked"]))

    def test_real_errors_remain_individual_after_unknown_aggregation(self):
        clip = self.anim["animations"]["animation.test.idle"]
        clip["bones"]["head"]["rotation"] = {
            "0": {"pre": [0, 0, 0]}, "-1": [0, 0, 0], "-2": [0, 0, 0]}
        self.write(self.animation, self.anim)
        result = self.run_audit()
        errors = [issue for issue in result["issues"]["items"] if issue["severity"] == "error"]
        self.assertEqual(("fail", 2, 2), (result["status"], result["error_count"], len(errors)))
        self.assertEqual(["invalid_keyframe_time"] * 2, [issue["kind"] for issue in errors])

    def test_keyframe_after_explicit_length_is_author_intent_review(self):
        clip = self.anim["animations"]["animation.test.idle"]
        clip["bones"]["head"]["rotation"] = {"0": [0, 0, 0], "2": [10, 0, 0]}
        self.write(self.animation, self.anim)
        result = self.run_audit()
        self.assertEqual(("partial", 0, 1), (result["status"], result["error_count"], result["warning_count"]))
        self.assertEqual("keyframe_after_length", result["issues"]["items"][0]["kind"])
        self.assertEqual("warning", result["issues"]["items"][0]["severity"])
        self.assertTrue(any("author intent" in value for value in result["not_checked"]))

    def test_multiple_geometries_are_not_arbitrarily_selected(self):
        other = copy.deepcopy(self.geo["minecraft:geometry"][0])
        other["description"]["identifier"] = "geometry.other"
        self.geo["minecraft:geometry"].append(other)
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("partial", result["status"])
        self.assertFalse(result["coverage"]["supported_geometry_selected"])
        self.assertEqual(0, result["bones"]["total_count"])
        self.assertIn("geometry_selection_required", self.kinds(result))
        self.assertNotIn("unmatched_animation_bone", self.kinds(result))

    def test_unknown_versions_do_not_claim_clip_missing_or_bone_compatibility(self):
        self.geo["format_version"] = "9.99.0"
        self.anim["format_version"] = "2.0"
        self.write(self.geometry, self.geo)
        self.write(self.animation, self.anim)
        result = self.run_audit(required_animations=["animation.test.attack"])
        self.assertEqual(("partial", 0), (result["status"], result["error_count"]))
        self.assertTrue({"unsupported_geometry_version", "unsupported_animation_version",
                         "required_animation_unverifiable"} <= self.kinds(result))

    def test_scalar_channels_and_duplicate_clip_sources_require_review(self):
        self.anim["animations"]["animation.test.idle"]["bones"]["head"]["rotation"] = 0
        self.write(self.animation, self.anim)
        second = self.assets / "shared.animation.json"
        self.write(second, self.anim)
        result = audit.audit_geckolib(self.root, self.profile, str(self.geometry),
                                      [str(self.animation), str(second)])
        self.assertEqual(("partial", 0), (result["status"], result["error_count"]))
        self.assertTrue({"unsupported_scalar_channel", "ambiguous_clip_source"} <= self.kinds(result))

    def test_invalid_user_fields_are_not_echoed_unbounded(self):
        self.geo["minecraft:geometry"][0]["bones"][0]["parent"] = "x" * 10000
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("fail", result["status"])
        self.assertLess(len(json.dumps(result)), 20000)
        self.geo["format_version"] = {"nested": "x" * 10000}
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("unknown", result["coverage"]["geometry_version"])
        self.assertLess(len(json.dumps(result)), 20000)

    def test_geometry_container_dimensions_cuboid_and_bone_vectors_fail(self):
        geometry = self.geo["minecraft:geometry"][0]
        geometry["description"]["texture_width"] = True
        geometry["bones"][0]["pivot"] = [0, 1]
        geometry["bones"][1]["cubes"][0]["size"] = [-1, 2, 2]
        self.write(self.geometry, self.geo)
        result = self.run_audit()
        self.assertEqual("fail", result["status"])
        self.assertTrue({"invalid_texture_dimensions", "invalid_bone_vector", "invalid_cube_vector"} <= self.kinds(result))
        self.geo["minecraft:geometry"] = []
        self.write(self.geometry, self.geo)
        self.assertIn("invalid_geometry_container", self.kinds(self.run_audit()))

    def test_numeric_times_negative_duplicate_and_after_length_fail(self):
        clip = self.anim["animations"]["animation.test.idle"]
        clip["bones"]["head"]["rotation"] = {"-1": [0, 0, 0], "0": [0, 0, 0],
                                              "0.0": [0, 0, 0], "2": [0, 0, 0]}
        self.write(self.animation, self.anim)
        result = self.run_audit()
        self.assertEqual("fail", result["status"])
        self.assertTrue({"invalid_keyframe_time", "duplicate_keyframe_time", "keyframe_after_length"} <= self.kinds(result))

    def test_duplicate_json_keys_nonfinite_and_deep_json_rejected(self):
        for data in ('{"a": 1, "a": 2}', '{"a": NaN}', '{"a": Infinity}',
                     '{"a": 1e999}', '{"a":' + '[' * 100 + '0' + ']' * 100 + '}'):
            with self.subTest(data=data[:50]):
                self.geometry.write_text(data, encoding="utf-8")
                before = digest_tree(self.root)
                with self.assertRaises(ValueError):
                    self.run_audit()
                self.assertEqual(before, digest_tree(self.root))

    def test_input_boundaries_and_no_gui_root_fallback(self):
        with self.assertRaises(ValueError):
            self.run_audit(limit=0)
        with self.assertRaises(ValueError):
            self.run_audit(offset=True)
        with self.assertRaises(ValueError):
            audit.audit_geckolib(self.root, self.profile, str(self.geometry), [str(self.animation)] * 9)
        with self.assertRaises(ValueError):
            audit.audit_geckolib(self.root, self.profile, str(self.geometry), [str(self.animation)] * 2)
        self.write(self.profile, {"allowed_gui_roots": [str(self.assets)]})
        with self.assertRaisesRegex(ValueError, "allowed_asset_roots"):
            self.run_audit()

    def test_oversized_file_and_total_bone_clip_keyframe_bounds(self):
        with patch.object(audit, "MAX_FILE_BYTES", self.geometry.stat().st_size - 1):
            with self.assertRaises(ValueError):
                self.run_audit()
        with patch.object(audit, "MAX_BONES", 1):
            with self.assertRaises(ValueError):
                self.run_audit()
        with patch.object(audit, "MAX_CLIPS", 0):
            with self.assertRaises(ValueError):
                self.run_audit()
        with patch.object(audit, "MAX_KEYFRAMES", 2):
            with self.assertRaises(ValueError):
                self.run_audit()
        with patch.object(audit, "MAX_ANIMATED_BONE_REFERENCES", 0):
            with self.assertRaises(ValueError):
                self.run_audit()

    def test_long_parent_chain_is_iterative(self):
        self.geo["minecraft:geometry"][0]["bones"] = [
            {"name": f"bone_{i}", **({"parent": f"bone_{i + 1}"} if i < 1999 else {})}
            for i in range(2000)]
        self.write(self.geometry, self.geo)
        result = audit.audit_geckolib(self.root, self.profile, str(self.geometry))
        self.assertEqual(("partial", 0, 2000), (result["status"], result["error_count"], result["bones"]["total_count"]))

    def test_issues_and_inventory_paginate_without_erasing_error_counts(self):
        self.geo["minecraft:geometry"][0]["bones"][0]["parent"] = "missing"
        self.write(self.geometry, self.geo)
        first = self.run_audit(required_animations=["missing"], limit=1)
        second = self.run_audit(required_animations=["missing"], offset=1, limit=1)
        self.assertEqual(("fail", 2, 2), (first["status"], first["error_count"], first["issues"]["total_count"]))
        self.assertTrue(first["issues"]["has_more"])
        self.assertEqual(1, first["bones"]["count"])
        self.assertEqual(1, second["issues"]["count"])
        self.assertNotEqual(first["issues"]["items"], second["issues"]["items"])

    def test_texture_scaling_warns_and_bad_png_fails(self):
        Image.new("RGBA", (64, 64)).save(self.texture)
        result = self.run_audit()
        self.assertEqual(("partial", 0), (result["status"], result["error_count"]))
        self.assertIn("texture_dimension_difference", self.kinds(result))
        self.texture.write_bytes(b"not a PNG")
        self.assertEqual("fail", self.run_audit()["status"])

    def test_direct_and_junction_escape_rejected_with_source_preserved(self):
        outside = self.root / "outside"
        outside.mkdir()
        target = outside / "escape.geo.json"
        self.write(target, self.geo)
        original = target.read_bytes()
        with self.assertRaisesRegex(ValueError, "outside"):
            audit.audit_geckolib(self.root, self.profile, str(target))
        link = self.assets / "junction"
        if os.name == "nt":
            script = "New-Item -ItemType Junction -Path '{}' -Target '{}' -ErrorAction Stop | Out-Null".format(
                str(link).replace("'", "''"), str(outside).replace("'", "''"))
            process = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script],
                                     capture_output=True, text=True)
            self.assertEqual(0, process.returncode, process.stderr)
        else:
            link.symlink_to(outside, target_is_directory=True)
        self.addCleanup(lambda: os.rmdir(link) if os.name == "nt" else link.unlink())
        with self.assertRaisesRegex(ValueError, "outside"):
            audit.audit_geckolib(self.root, self.profile, str(link / target.name))
        self.assertEqual(original, target.read_bytes())


if __name__ == "__main__":
    unittest.main()
