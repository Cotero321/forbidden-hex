"""Read-only Forbidden Hex QA; JSON stdin/stdout, no report/cache writes."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sys

from check_localization import arguments, load_language


MAX_FILE_BYTES = 16 * 1024 * 1024
MAX_PIXELS = 4096 * 4096
MAX_REGION_PIXELS = MAX_PIXELS
MAX_RESOURCE_FILES = 20000
MAX_RESOURCE_BYTES = 512 * 1024 * 1024
MAX_REQUEST_BYTES = 64 * 1024


def checksum(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def inside(path: Path, roots: list[Path]) -> Path:
    resolved = path.resolve(strict=True)
    if not any(resolved.is_relative_to(root.resolve(strict=True)) for root in roots):
        raise ValueError("Input resolves outside the configured allowed roots")
    if not resolved.is_file():
        raise ValueError("Input must be an existing regular file")
    return resolved


def page(items: list, offset: int, limit: int) -> dict:
    if type(offset) is not int or offset < 0 or type(limit) is not int or not 1 <= limit <= 100:
        raise ValueError("offset must be >=0 and limit must be 1..100 integers")
    selected = items[offset:offset + limit]
    more = offset + len(selected) < len(items)
    return {"total_count": len(items), "offset": offset, "count": len(selected), "items": selected,
            "has_more": more, "next_offset": offset + len(selected) if more else None}


def load_profile(project_root: Path, profile_path: Path) -> dict:
    path = inside(profile_path, [project_root])
    if path.stat().st_size > 256 * 1024:
        raise ValueError("Project profile exceeds 256 KiB")
    result = json.loads(path.read_text(encoding="utf-8-sig"))
    if not isinstance(result, dict):
        raise ValueError("Project profile must be an object")
    for field in ("baseline", "resource_roots", "categories", "runtime", "allowed_gui_roots", "coverage"):
        if field not in result:
            raise ValueError(f"Project profile missing required field: {field}")
    return result


def resource_roots(project_root: Path, profile: dict) -> list[Path]:
    values = profile["resource_roots"]
    if not isinstance(values, list) or not values or len(values) > 8:
        raise ValueError("resource_roots must be a nonempty list of at most eight relative paths")
    roots = []
    for value in values:
        if not isinstance(value, str) or Path(value).is_absolute():
            raise ValueError("Resource roots must be project-relative strings")
        root = (project_root / value).resolve()
        if not root.is_relative_to(project_root.resolve()):
            raise ValueError("Resource root resolves outside project")
        roots.append(root)
    return roots


def get_profile(project_root: Path, profile_path: Path, category: str | None = None) -> dict:
    profile = load_profile(project_root, profile_path)
    categories = profile["categories"]
    if not isinstance(categories, dict) or (category is not None and category not in categories):
        raise ValueError("Unknown category; request the profile without category to list available categories")
    result = dict(profile)
    result["categories"] = {category: categories[category]} if category is not None else categories
    return {"status": "pass", "summary": "Project specifications loaded; this does not verify installed tools or game runtime.",
            "profile_sha256": checksum(profile_path), "profile": result,
            "not_checked": ["Current editor/MCP connectivity", "Game runtime", "Artistic or listening acceptance"]}


def check_localization(project_root: Path, profile_path: Path, offset=0, limit=30) -> dict:
    profile = load_profile(project_root, profile_path)
    namespaces, source_resources = {}, {}
    issues, inputs, duplicates = [], [], 0
    for root in resource_roots(project_root, profile):
        assets = root / "assets"
        if not assets.is_dir():
            continue
        for namespace_dir in sorted(assets.iterdir()):
            if not namespace_dir.is_dir():
                continue
            namespace = namespace_dir.name
            for language in ("en_us", "zh_cn"):
                candidate = namespace_dir / "lang" / f"{language}.json"
                if not candidate.exists():
                    continue
                path = inside(candidate, [root])
                if path.stat().st_size > MAX_FILE_BYTES:
                    raise ValueError("Language input exceeds 16 MiB")
                values = load_language(path)
                if not isinstance(values, dict):
                    raise ValueError(f"Language input must be a JSON object: {path.name}")
                source = candidate.relative_to(project_root).as_posix()
                resource_id = (namespace, language)
                if resource_id in source_resources:
                    issues.append({"kind": "duplicate_language_resource", "namespace": namespace,
                                   "language": language, "source": source,
                                   "previous_source": source_resources[resource_id],
                                   "message": "Same resource path in multiple roots; language JSON is not automatically merged by key."})
                source_resources[resource_id] = source
                merged = namespaces.setdefault(namespace, {"en_us": {}, "zh_cn": {}})
                inputs.append({"path": source, "namespace": namespace, "language": language,
                               "sha256": checksum(path), "keys": len(values)})
                for key, value in values.items():
                    if key in merged[language]:
                        duplicates += 1
                        prior = merged[language][key]
                        issues.append({"kind": "duplicate_source_key" if prior == value else "conflicting_source_key",
                                       "namespace": namespace, "language": language, "key": key, "source": source})
                    merged[language][key] = value
    namespace_reports = []
    if not namespaces:
        issues.append({"kind": "missing_language_inputs", "message": "Both en_us and zh_cn must contain translations"})
    for namespace, merged in sorted(namespaces.items()):
        en, zh = merged["en_us"], merged["zh_cn"]
        if not en or not zh:
            issues.append({"kind": "missing_language_inputs", "namespace": namespace,
                           "message": "Both en_us and zh_cn must contain translations in each namespace"})
        issues.extend({"kind": "missing_zh_cn", "namespace": namespace, "key": key} for key in sorted(en.keys() - zh.keys()))
        issues.extend({"kind": "argument_mismatch", "namespace": namespace, "key": key} for key in sorted(en.keys() & zh.keys())
                      if arguments(en[key]) != arguments(zh[key]))
        namespace_reports.append({"namespace": namespace, "en_keys": len(en), "zh_keys": len(zh),
                                  "zh_only_compatibility_key_count": len(zh.keys() - en.keys())})
    en_count = sum(item["en_keys"] for item in namespace_reports)
    zh_count = sum(item["zh_keys"] for item in namespace_reports)
    return {"status": "fail" if issues else "partial", "summary": f"Compared {en_count} English and {zh_count} Chinese keys across {len(namespaces)} namespaces; {len(issues)} issues.",
            "inputs": inputs, "en_keys": en_count, "zh_keys": zh_count, "namespaces": namespace_reports, "duplicate_source_keys": duplicates,
            "issues": page(issues, offset, limit),
            "zh_only_compatibility_key_count": sum(item["zh_only_compatibility_key_count"] for item in namespace_reports),
            "coverage": {"resource_roots": profile["resource_roots"], "namespaces": sorted(namespaces),
                         "checked": ["Duplicate/empty translation values", "Per-namespace main/generated key coverage", "Cross-root language resource collisions", "Minecraft %s/%d argument positions"],
                         "merge_policy": "Union only for diagnostics; resource collisions always fail and no packaged merge is implied"},
            "not_checked": ["Java dynamic translation IDs", "Rendered Chinese text/font/line breaks", "Other languages", "Packaged JAR and game runtime"]}


def load_png(path: Path):
    from PIL import Image

    if path.stat().st_size > MAX_FILE_BYTES:
        raise ValueError("PNG input exceeds 16 MiB")
    with path.open("rb") as stream:
        with Image.open(stream) as image:
            if image.format != "PNG" or getattr(image, "n_frames", 1) != 1:
                raise ValueError("Only single-frame PNG inputs are supported")
            width, height = image.size
            if width > 4096 or height > 4096 or width * height > MAX_PIXELS:
                raise ValueError("PNG dimensions exceed 4096x4096")
            image.load()
            return image.convert("RGBA")


def compare_gui_regions(project_root: Path, profile_path: Path, before: str, after: str, rectangles: list) -> dict:
    profile = load_profile(project_root, profile_path)
    allowed = profile["allowed_gui_roots"]
    if not isinstance(allowed, list) or not allowed or any(not isinstance(p, str) or not Path(p).is_absolute() for p in allowed):
        raise ValueError("allowed_gui_roots must contain absolute paths")
    roots = [Path(p) for p in allowed if Path(p).is_dir()]
    paths = [inside(Path(p) if Path(p).is_absolute() else project_root / p, roots) for p in (before, after)]
    if not isinstance(rectangles, list) or not 1 <= len(rectangles) <= 32:
        raise ValueError("Provide 1..32 protected rectangles; an empty selection cannot pass")
    images = [load_png(path) for path in paths]
    if images[0].size != images[1].size:
        raise ValueError("Before and after PNG dimensions must match")
    width, height = images[0].size
    total = 0
    for rect in rectangles:
        if not isinstance(rect, list) or len(rect) != 4 or any(type(v) is not int for v in rect):
            raise ValueError("Each rectangle must be [x,y,width,height] integers")
        x, y, w, h = rect
        if x < 0 or y < 0 or w <= 0 or h <= 0 or x + w > width or y + h > height:
            raise ValueError("Protected rectangles must be nonempty and within the PNG dimensions")
        total += w * h
    if total > MAX_REGION_PIXELS:
        raise ValueError("Combined protected rectangle area exceeds 16777216 pixels")
    regions = []
    for rect in rectangles:
        x, y, w, h = rect
        normalized = []
        for image in images:
            pixels = bytearray(image.crop((x, y, x + w, y + h)).tobytes())
            for index in range(0, len(pixels), 4):
                if pixels[index + 3] == 0:
                    pixels[index:index + 3] = b"\0\0\0"
            normalized.append(pixels)
        changed_count, coordinates = 0, []
        for index in range(0, len(normalized[0]), 4):
            if normalized[0][index:index + 4] != normalized[1][index:index + 4]:
                changed_count += 1
                if len(coordinates) < 32:
                    pixel = index // 4
                    coordinates.append([x + pixel % w, y + pixel // w])
        regions.append({"rectangle": rect, "changed_pixels": changed_count, "coordinates": coordinates,
                        "coordinates_truncated": changed_count > 32,
                        "normalized_rgba_sha256": [hashlib.sha256(p).hexdigest() for p in normalized]})
    changed_count = sum(r["changed_pixels"] for r in regions)
    return {"status": "fail" if changed_count else "partial", "summary": f"Protected regions contain {changed_count} changed pixels (overlapping regions counted separately).",
            "dimensions": [width, height], "inputs": [{"path": str(path), "sha256": checksum(path)} for path in paths],
            "regions": regions, "changed_pixels_sum": changed_count,
            "comparison": "Exact decoded RGBA; hidden RGB at alpha=0 ignored; x/y top-left, right/bottom exclusive; no resizing",
            "not_checked": ["Actual boss-name/font/outline/scale fitting", "Unselected pixels", "Visual quality", "Minecraft runtime integration"]}


def audit_visual_resources(project_root: Path, profile_path: Path, offset=0, limit=30) -> dict:
    from visual_resources import collect_audit, files

    profile = load_profile(project_root, profile_path)
    roots = resource_roots(project_root, profile)
    count, size = 0, 0
    for root, path in files(roots):
        resolved = inside(path, [root])
        count += 1
        size += resolved.stat().st_size
        if count > MAX_RESOURCE_FILES or size > MAX_RESOURCE_BYTES:
            raise ValueError("Resource scan exceeds 20000 files or 512 MiB")
        if resolved.suffix in (".png", ".json", ".mcmeta") and resolved.stat().st_size > MAX_FILE_BYTES:
            raise ValueError("Visual/JSON resource exceeds 16 MiB")
        if resolved.suffix == ".png":
            load_png(resolved)
    result = collect_audit(project_root=project_root, resource_roots=roots)
    issues = [{"severity": "error", "message": item} for item in result["errors"]]
    issues.extend({"severity": "warning", "message": item} for item in result["warnings"])
    return {"status": "fail" if result["errors"] else "partial",
            "summary": f"Existing visual checks: {count} files, {len(result['errors'])} errors, {len(result['warnings'])} warnings.",
            "error_count": len(result["errors"]), "warning_count": len(result["warnings"]), "issues": page(issues, offset, limit),
            "records": page(result["records"], offset, limit),
            "coverage": {"resource_roots": profile["resource_roots"], "namespace": "forbidden_hex", "scope": result["scope"],
                         "profile": profile["coverage"], "baseline_comparison": "not performed; no historical build baseline loaded"},
            "not_checked": ["Entity/altar semantic validation", "External namespace references", "Dynamic resources",
                            "Complete GeckoLib/animation schemas", "SoundEvent/sounds/Vorbis/subtitles chain", "Recipes/tags/loot semantics",
                            "Java registration order and dedicated server", "Packaged JAR coverage/excludes", "Client rendering and game runtime"]}


def dispatch(project_root: Path, profile_path: Path, action: str, payload: dict) -> dict:
    if not isinstance(payload, dict):
        raise ValueError("Payload must be a JSON object")
    if action == "gecko":
        from geckolib_asset_audit import audit_geckolib
        return audit_geckolib(project_root, profile_path, **payload)
    if action == "sounds":
        from sound_resource_audit import audit_sounds
        return audit_sounds(project_root, profile_path, **payload)
    if action == "library":
        from forbidden_hex_development import get_development_library
        return get_development_library(project_root, profile_path, **payload)
    if action == "requirements":
        from forbidden_hex_development import check_feature_requirements
        return check_feature_requirements(project_root, profile_path, **payload)
    if action == "vfx_math":
        from forbidden_hex_vfx import preview_vfx_math
        return preview_vfx_math(**payload)
    calls = {"profile": get_profile, "localization": check_localization, "visual": audit_visual_resources, "gui": compare_gui_regions}
    if action not in calls or not isinstance(payload, dict):
        raise ValueError("Unknown action or non-object payload")
    return calls[action](project_root, profile_path, **payload)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project-root", type=Path, required=True)
    parser.add_argument("--profile", type=Path, required=True)
    parser.add_argument("action", choices=("profile", "localization", "visual", "gui", "gecko", "sounds", "library", "requirements", "vfx_math"))
    args = parser.parse_args()
    try:
        raw = sys.stdin.buffer.read(MAX_REQUEST_BYTES + 1)
        if len(raw) > MAX_REQUEST_BYTES:
            raise ValueError("JSON request exceeds 64 KiB; no truncated prefix is accepted")
        from forbidden_hex_development import parse_bounded_json
        payload = parse_bounded_json(raw)
        result = dispatch(args.project_root.resolve(strict=True), args.profile.resolve(strict=True), args.action, payload)
    except (OSError, ValueError, TypeError, KeyError, AttributeError, RecursionError) as error:
        print(json.dumps({"status": "error", "summary": str(error), "not_checked": ["Requested audit did not complete"]}, ensure_ascii=False))
        return 2
    print(json.dumps(result, ensure_ascii=False))
    return 1 if result["status"] == "fail" else 0


if __name__ == "__main__":
    raise SystemExit(main())
