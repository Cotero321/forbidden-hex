"""Isolated behavioral tests for project read-only QA; no Minecraft/app launches."""
from __future__ import annotations

import contextlib
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image

import forbidden_hex_qa as qa
import visual_resources as visual


TEST_ROOT = Path(os.environ.get("FH_TEST_ROOT", "E:/项目文件/协作资料/ForbiddenHex/项目专项化/2026-11-05/验证"))


def snapshot(root):
    return {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
            for p in root.rglob("*") if p.is_file()}


class ReadonlyQATests(unittest.TestCase):
    def setUp(self):
        TEST_ROOT.mkdir(parents=True, exist_ok=True)
        self.workspace = tempfile.TemporaryDirectory(prefix="qa-fixture-", dir=TEST_ROOT)
        self.addCleanup(self.workspace.cleanup)
        self.root = Path(self.workspace.name).resolve()
        if not self.root.is_relative_to(TEST_ROOT.resolve()):
            raise ValueError("Test workspace must resolve within its explicit output root")
        self.roots = [self.root / p for p in ("src/main/resources", "src/generated/resources")]
        for root in self.roots:
            root.mkdir(parents=True)
        self.profile = self.root / "profile.json"
        self.profile.write_text(json.dumps({"baseline": {"forge": "47.4.10"}, "resource_roots": [p.relative_to(self.root).as_posix() for p in self.roots],
                                           "allowed_gui_roots": [str(self.roots[0])], "runtime": {}, "coverage": {}, "categories": {"gui": {}}}), encoding="utf-8")

    def language(self, root, name, value, namespace="forbidden_hex"):
        path = root / "assets" / namespace / "lang" / f"{name}.json"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value), encoding="utf-8")

    def png(self, name, color=(1, 2, 3, 255), size=(16, 16)):
        path = self.roots[0] / name
        path.parent.mkdir(parents=True, exist_ok=True)
        Image.new("RGBA", size, color).save(path)
        return path

    def test_language_generated_namespace_isolation_and_no_writes(self):
        self.language(self.roots[0], "en_us", {"a": "Count %s"})
        self.language(self.roots[0], "zh_cn", {"a": "Count %s"})
        self.language(self.roots[1], "en_us", {"a": "Extra %1$d"}, "forbidden_hex_alchemy")
        self.language(self.roots[1], "zh_cn", {"a": "Extra %1$d"}, "forbidden_hex_alchemy")
        before = snapshot(self.root)
        result = qa.check_localization(self.root, self.profile)
        self.assertEqual("partial", result["status"])
        self.assertEqual((2, 2, 0), (result["en_keys"], result["zh_keys"], result["issues"]["total_count"]))
        self.assertEqual(["forbidden_hex", "forbidden_hex_alchemy"], result["coverage"]["namespaces"])
        self.assertEqual(4, len(result["inputs"]))
        self.assertEqual(before, snapshot(self.root))

    def test_generated_namespace_missing_translation_detected(self):
        for language in ("en_us", "zh_cn"):
            self.language(self.roots[0], language, {"a": "Known"})
        self.language(self.roots[1], "en_us", {"a": "Known", "missing": "Extra"}, "forbidden_hex_alchemy")
        self.language(self.roots[1], "zh_cn", {"a": "Known"}, "forbidden_hex_alchemy")
        result = qa.check_localization(self.root, self.profile)
        self.assertEqual("fail", result["status"])
        self.assertEqual([{"kind": "missing_zh_cn", "namespace": "forbidden_hex_alchemy", "key": "missing"}], result["issues"]["items"])

    def test_cross_root_language_files_cannot_merge_disjoint_keys(self):
        for language in ("en_us", "zh_cn"):
            self.language(self.roots[0], language, {"a": "Known"})
            self.language(self.roots[1], language, {"b": "Different"})
        result = qa.check_localization(self.root, self.profile)
        self.assertEqual("fail", result["status"])
        self.assertEqual(0, result["duplicate_source_keys"])
        self.assertEqual(["duplicate_language_resource"] * 2, [item["kind"] for item in result["issues"]["items"]])

    def test_language_conflict_missing_arguments_and_pagination(self):
        self.language(self.roots[0], "en_us", {"a": "%s", "b": "Missing", "c": "first"})
        self.language(self.roots[0], "zh_cn", {"a": "%d", "c": "first"})
        self.language(self.roots[1], "zh_cn", {"c": "different"})
        result = qa.check_localization(self.root, self.profile, limit=1)
        self.assertEqual("fail", result["status"])
        self.assertEqual(4, result["issues"]["total_count"])
        self.assertTrue(result["issues"]["has_more"])
        self.assertEqual(1, result["issues"]["next_offset"])

    def test_duplicate_identical_source_is_explicit(self):
        for root in self.roots:
            for language in ("en_us", "zh_cn"):
                self.language(root, language, {"a": "same"})
        result = qa.check_localization(self.root, self.profile)
        self.assertEqual(2, result["duplicate_source_keys"])
        self.assertEqual({"duplicate_source_key", "duplicate_language_resource"}, {item["kind"] for item in result["issues"]["items"]})

    def test_cli_refuses_oversized_json_prefix_and_invalid_utf8(self):
        before = snapshot(self.root)
        requests = [b'{"category":"gui"}' + b' ' * qa.MAX_REQUEST_BYTES + b' {"extra":1}', b'\xff']
        for request in requests:
            process = subprocess.run([sys.executable, "-B", "-X", "utf8", str(Path(qa.__file__).resolve()),
                                      "--project-root", str(self.root), "--profile", str(self.profile), "profile"],
                                     input=request, capture_output=True, shell=False, timeout=10)
            self.assertEqual(2, process.returncode)
            self.assertEqual("error", json.loads(process.stdout)["status"])
        self.assertEqual(before, snapshot(self.root))

    def test_gui_exact_protection_and_hidden_rgb(self):
        before = self.png("before.png", (5, 2, 3, 0))
        after = self.png("after.png", (9, 8, 7, 0))
        baseline = snapshot(self.root)
        result = qa.compare_gui_regions(self.root, self.profile, str(before), str(after), [[0, 0, 16, 16]])
        self.assertEqual("partial", result["status"])
        self.assertEqual(0, result["changed_pixels_sum"])
        self.assertEqual(baseline, snapshot(self.root))
        with Image.open(after) as image:
            image.putpixel((2, 3), (1, 2, 3, 255))
            image.save(after)
        result = qa.compare_gui_regions(self.root, self.profile, str(before), str(after), [[1, 2, 3, 3]])
        self.assertEqual("fail", result["status"])
        self.assertEqual([[2, 3]], result["regions"][0]["coordinates"])

    def test_gui_refuses_empty_invalid_dimensions_and_paths(self):
        before = self.png("before.png")
        after = self.png("after.png", size=(8, 8))
        for rects in ([], [[-1, 0, 2, 2]], [[0, 0, 0, 2]], [[0, 0, True, 2]]):
            with self.assertRaises(ValueError):
                qa.compare_gui_regions(self.root, self.profile, str(before), str(before), rects)
        with self.assertRaisesRegex(ValueError, "dimensions must match"):
            qa.compare_gui_regions(self.root, self.profile, str(before), str(after), [[0, 0, 1, 1]])
        outside = self.root / "outside.png"
        Image.new("RGBA", (1, 1)).save(outside)
        with self.assertRaisesRegex(ValueError, "outside"):
            qa.compare_gui_regions(self.root, self.profile, str(outside), str(before), [[0, 0, 1, 1]])

    def test_resolved_link_escape_rejected(self):
        outside_dir = self.root / "outside"
        outside_dir.mkdir()
        outside = outside_dir / "image.png"
        Image.new("RGBA", (1, 1)).save(outside)
        linked_dir = self.roots[0] / "escape"
        try:
            linked_dir.symlink_to(outside_dir, target_is_directory=True)
        except OSError as error:
            if os.name != "nt":
                self.skipTest(f"Host does not permit symlink creation: {error}")
            result = subprocess.run(["cmd.exe", "/d", "/c", "mklink", "/J", str(linked_dir), str(outside_dir)],
                                    capture_output=True, timeout=10, shell=False)
            if result.returncode:
                self.skipTest("Host permits neither symlink nor directory junction creation")
        # Remove only the link itself before TemporaryDirectory cleans this verified workspace.
        self.assertEqual(self.roots[0].resolve(), linked_dir.parent.resolve())
        self.addCleanup(linked_dir.rmdir)
        linked = linked_dir / outside.name
        with self.assertRaisesRegex(ValueError, "outside"):
            qa.compare_gui_regions(self.root, self.profile, str(linked), str(linked), [[0, 0, 1, 1]])

    def test_visual_collect_and_cli_reports_parity(self):
        texture = self.png("assets/forbidden_hex/textures/item/example.png")
        model = self.roots[0] / "assets/forbidden_hex/models/item/example.json"
        model.parent.mkdir(parents=True)
        model.write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": "forbidden_hex:item/example"}}), encoding="utf-8")
        before = snapshot(self.root)
        collected = visual.collect_audit(project_root=self.root, resource_roots=self.roots)
        self.assertEqual([], collected["errors"])
        self.assertEqual(before, snapshot(self.root))
        review = self.root / "report-output"
        with patch.multiple(visual, ROOT=self.root, ROOTS=tuple(self.roots), REVIEW=review,
                            INVENTORY=review / "inventory.json", BASELINE=review / "baseline.json"), contextlib.redirect_stdout(io.StringIO()):
            # Defaults bind the real root at definition time; explicitly bind the collector for the isolated CLI fixture.
            original = visual.collect_audit
            with patch.object(visual, "collect_audit", side_effect=lambda **kwargs: original(project_root=self.root, resource_roots=self.roots, **kwargs)):
                self.assertEqual(0, visual.audit())
                self.assertEqual(collected, json.loads((review / "inventory.json").read_text(encoding="utf-8")))
                texture.unlink()
                self.assertEqual(1, visual.audit())
        self.assertTrue((review / "audit.json").is_file())

    def test_profile_unknown_category_and_visual_missing_reference(self):
        with self.assertRaisesRegex(ValueError, "Unknown category"):
            qa.get_profile(self.root, self.profile, "nonexistent")
        model = self.roots[0] / "assets/forbidden_hex/models/item/missing.json"
        model.parent.mkdir(parents=True)
        model.write_text('{"parent":"forbidden_hex:item/nonexistent"}', encoding="utf-8")
        before = snapshot(self.root)
        result = qa.audit_visual_resources(self.root, self.profile)
        self.assertEqual("fail", result["status"])
        self.assertEqual(1, result["error_count"])
        self.assertIn("Game", " ".join(result["not_checked"]).title())
        self.assertEqual(before, snapshot(self.root))


if __name__ == "__main__":
    unittest.main(verbosity=2)
