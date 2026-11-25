"""Bounded read-only checks for explicitly paired GeckoLib saved assets.

This is a static numeric subset checker, not a GeckoLib deserializer or a
Blockbench/Game client. It never discovers assets or evaluates expressions.
"""
from __future__ import annotations

import hashlib
import io
import json
import math
from pathlib import Path
import re


MAX_FILE_BYTES = 16 * 1024 * 1024
MAX_PROFILE_BYTES = 256 * 1024
MAX_ANIMATION_FILES = 8
MAX_JSON_DEPTH = 64
MAX_JSON_NODES = 400000
MAX_BONES = 8192
MAX_CUBES = 100000
MAX_CLIPS = 2048
MAX_ANIMATED_BONE_REFERENCES = 65536
MAX_KEYFRAMES = 200000
MAX_ISSUES = 2000
MAX_TEXTURE_DIMENSION = 4096
TIME_KEY = re.compile(r"[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?\Z")


def _page(items: list, offset: int, limit: int) -> dict:
    selected = items[offset:offset + limit]
    more = offset + len(selected) < len(items)
    return {"total_count": len(items), "offset": offset, "count": len(selected),
            "items": selected, "has_more": more,
            "next_offset": offset + len(selected) if more else None}


def _read(path: Path, maximum: int) -> bytes:
    if path.stat().st_size > maximum:
        raise ValueError(f"Input exceeds {maximum} byte limit")
    with path.open("rb") as stream:
        data = stream.read(maximum + 1)
    if len(data) > maximum:
        raise ValueError(f"Input exceeds {maximum} byte limit")
    return data


def _json(data: bytes) -> dict:
    text = data.decode("utf-8-sig")
    depth, quoted, escaped = 0, False, False
    for char in text:
        if quoted:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == '"':
                quoted = False
        elif char == '"':
            quoted = True
        elif char in "[{":
            depth += 1
            if depth > MAX_JSON_DEPTH:
                raise ValueError("JSON nesting exceeds safety limit")
        elif char in "]}":
            depth -= 1

    def pairs(entries):
        result = {}
        for key, value in entries:
            if key in result:
                raise ValueError("Duplicate JSON object key")
            result[key] = value
        return result

    def number(value):
        result = float(value)
        if not math.isfinite(result):
            raise ValueError("JSON number must be finite")
        return result

    def integer(value):
        if len(value) > 128:
            raise ValueError("JSON integer exceeds safety limit")
        return int(value)

    def constant(_value):
        raise ValueError("JSON non-finite constants are forbidden")

    try:
        result = json.loads(text, object_pairs_hook=pairs, parse_float=number,
                            parse_int=integer, parse_constant=constant)
    except (RecursionError, json.JSONDecodeError) as error:
        raise ValueError("Input must be bounded valid JSON") from error
    if not isinstance(result, dict):
        raise ValueError("JSON document must be an object")
    stack, nodes = [result], 0
    while stack:
        value = stack.pop()
        nodes += 1
        if nodes > MAX_JSON_NODES:
            raise ValueError("JSON node count exceeds safety limit")
        if isinstance(value, dict):
            stack.extend(value.values())
        elif isinstance(value, list):
            stack.extend(value)
    return result


def _inside(path: Path, roots: list[Path]) -> Path:
    try:
        resolved = path.resolve(strict=True)
    except (OSError, RuntimeError) as error:
        raise ValueError("Input cannot be resolved") from error
    if not any(resolved.is_relative_to(root) for root in roots):
        raise ValueError("Input resolves outside configured allowed_asset_roots")
    if not resolved.is_file():
        raise ValueError("Input must be an existing regular file")
    return resolved


def _finite(value) -> bool:
    return type(value) in (int, float) and (type(value) is int or math.isfinite(value))


def _vector(value, length=3) -> bool:
    return isinstance(value, list) and len(value) == length and all(_finite(v) for v in value)


def _name(value) -> bool:
    return isinstance(value, str) and 0 < len(value) <= 256 and bool(value.strip())


class _Report:
    def __init__(self):
        self.issues = []
        self.unknown_contexts = {}
        self.errors = 0
        self.warnings = 0
        self.not_checked = {
            "Native project save/reopen and editor connectivity",
            "UV mapping, texture binding, visual appearance and multi-view review",
            "Animation interpolation, evaluated poses, contacts and loop continuity",
            "Forge registration, renderer/controller selection and game/client/server runtime",
            "Undeclared assets, dynamic resources and encrypted YSM packages",
        }

    def issue(self, severity, kind, source, message, **fields):
        if len(self.issues) >= MAX_ISSUES:
            raise ValueError("Issue count exceeds safety limit; narrow the input contract")
        self.errors += severity == "error"
        self.warnings += severity == "warning"
        self.issues.append({"severity": severity, "kind": kind, "source": source,
                            "message": message, **fields})

    def unknown(self, kind, source, message, **fields):
        self.not_checked.add(message)
        context = (kind, source, message, json.dumps(fields, sort_keys=True, ensure_ascii=True))
        previous = self.unknown_contexts.get(context)
        if previous is not None:
            previous["occurrences"] += 1
            return
        self.issue("warning", kind, source, message, **fields)
        self.issues[-1]["occurrences"] = 1
        self.unknown_contexts[context] = self.issues[-1]


def _geometry(document: dict, source: str, report: _Report) -> tuple[list, dict | None, int]:
    if document.get("format_version") != "1.12.0":
        report.unknown("unsupported_geometry_version", source,
                       "Geometry schema compatibility for versions other than 1.12.0")
        return [], None, 0
    geometries = document.get("minecraft:geometry")
    if not isinstance(geometries, list) or not geometries:
        report.issue("error", "invalid_geometry_container", source,
                     "minecraft:geometry must be a nonempty array")
        return [], None, 0
    if len(geometries) != 1:
        report.unknown("geometry_selection_required", source,
                       "Multiple geometry entries require an explicit selection contract; none was selected")
        return [], None, 0
    geometry = geometries[0]
    if not isinstance(geometry, dict):
        report.issue("error", "invalid_geometry", source, "Geometry entry must be an object")
        return [], None, 0
    if any(field not in ("description", "bones") for field in geometry):
        report.unknown("unsupported_geometry_fields", source, "Geometry fields beyond description and bones are not checked")
    description = geometry.get("description")
    if not isinstance(description, dict):
        report.issue("error", "invalid_description", source, "Geometry description must be an object")
        description = {}
    if not _name(description.get("identifier")):
        report.issue("error", "invalid_identifier", source, "Geometry identifier must be a nonempty string")
    for field in ("texture_width", "texture_height"):
        if type(description.get(field)) is not int or description[field] <= 0:
            report.issue("error", "invalid_texture_dimensions", source,
                         "Description texture dimensions must be positive integers", field=field)
    bones = geometry.get("bones")
    if not isinstance(bones, list):
        report.issue("error", "invalid_bones", source, "Geometry bones must be an array")
        return [], description, 0
    if len(bones) > MAX_BONES:
        raise ValueError("Bone count exceeds safety limit")
    inventory, parents, cube_count = [], {}, 0
    for index, bone in enumerate(bones):
        if not isinstance(bone, dict) or not _name(bone.get("name")):
            report.issue("error", "invalid_bone", source, "Bone must have a nonempty name", bone_index=index)
            continue
        name, parent = bone["name"], bone.get("parent")
        if name in parents:
            report.issue("error", "duplicate_bone", source, "Bone name is duplicated", bone=name)
        else:
            parents[name] = parent
        inventory.append({"name": name, "parent": parent if _name(parent) else None})
        if parent is not None and not _name(parent):
            report.issue("error", "invalid_parent", source, "Bone parent must be a nonempty name", bone=name)
        for field in ("pivot", "rotation"):
            if field in bone and not _vector(bone[field]):
                report.issue("error", "invalid_bone_vector", source, "Bone vector must have three finite numbers", bone=name, field=field)
        if any(field in bone for field in ("poly_mesh", "mesh", "meshes", "locators", "binding")):
            report.unknown("unsupported_bone_data", source,
                           "Mesh, locator and binding semantics are not checked", bone=name)
        if any(field not in ("name", "parent", "pivot", "rotation", "cubes", "poly_mesh", "mesh", "meshes", "locators", "binding") for field in bone):
            report.unknown("unsupported_bone_fields", source, "Additional bone fields are not checked", bone=name)
        cubes = bone.get("cubes", [])
        if not isinstance(cubes, list):
            report.issue("error", "invalid_cubes", source, "Bone cubes must be an array", bone=name)
            continue
        cube_count += len(cubes)
        if cube_count > MAX_CUBES:
            raise ValueError("Cuboid count exceeds safety limit")
        for cube_index, cube in enumerate(cubes):
            if not isinstance(cube, dict):
                report.issue("error", "invalid_cube", source, "Cuboid must be an object", bone=name, cube_index=cube_index)
                continue
            for field in ("origin", "size", "pivot", "rotation"):
                if field in ("origin", "size") or field in cube:
                    value = cube.get(field)
                    if not _vector(value) or (field == "size" and any(v < 0 for v in value)):
                        report.issue("error", "invalid_cube_vector", source,
                                     "Cuboid needs finite three-number vectors and nonnegative size", bone=name, cube_index=cube_index, field=field)
            if "inflate" in cube and not _finite(cube["inflate"]):
                report.issue("error", "invalid_cube_inflate", source, "Cuboid inflate must be finite", bone=name, cube_index=cube_index)
            if "mirror" in cube and type(cube["mirror"]) is not bool:
                report.issue("error", "invalid_cube_mirror", source, "Cuboid mirror must be boolean", bone=name, cube_index=cube_index)
            if any(field not in ("origin", "size", "pivot", "rotation", "inflate", "mirror", "uv") for field in cube):
                report.unknown("unsupported_cube_fields", source, "Additional cuboid fields are not checked", bone=name, cube_index=cube_index)
    for name, parent in parents.items():
        if _name(parent) and parent not in parents:
            report.issue("error", "missing_parent", source, "Parent bone does not exist", bone=name, parent=parent)
    # Iterative coloring avoids recursion even for very long valid parent chains.
    complete = set()
    for name in parents:
        chain, position, current = [], {}, name
        while current in parents and current not in complete:
            if current in position:
                report.issue("error", "parent_cycle", source, "Bone parent chain contains a cycle", bone=current)
                break
            position[current] = len(chain)
            chain.append(current)
            parent = parents[current]
            if not isinstance(parent, str):
                break
            current = parent
        complete.update(chain)
    return inventory, description, cube_count


def _channel(value, channel: str, length, source: str, clip: str, bone: str,
             report: _Report) -> int:
    def payload(data):
        if _vector(data) or (channel == "scale" and _finite(data)):
            return
        if _finite(data):
            report.unknown("unsupported_scalar_channel", source,
                           "Scalar rotation/position channel interpretation is not checked", clip=clip, bone=bone, channel=channel)
            return
        if isinstance(data, str) or (isinstance(data, list) and any(isinstance(v, str) for v in data)) or isinstance(data, dict):
            report.unknown("unsupported_keyframe_payload", source,
                           "Molang, expressions and custom keyframe payloads are not evaluated", clip=clip, bone=bone, channel=channel)
        else:
            report.issue("error", "invalid_keyframe_payload", source,
                         "Basic keyframe payload must be a finite numeric vector", clip=clip, bone=bone, channel=channel)

    if not isinstance(value, dict):
        payload(value)
        return 1
    # pre/post/easing objects are payloads, not timestamp maps.
    if not value or not all(TIME_KEY.fullmatch(key) for key in value):
        report.unknown("unsupported_channel_payload", source,
                       "Non-timestamp channel objects and custom keyframe expressions are not checked", clip=clip, bone=bone, channel=channel)
        return 1
    if len(value) > MAX_KEYFRAMES:
        raise ValueError("Animation keyframe count exceeds safety limit")
    numeric_times = set()
    for key, data in value.items():
        try:
            time = float(key)
        except ValueError:
            time = math.inf
        if not math.isfinite(time) or time < 0:
            report.issue("error", "invalid_keyframe_time", source, "Keyframe time must be finite and nonnegative", clip=clip, bone=bone)
            continue
        if time in numeric_times:
            report.issue("error", "duplicate_keyframe_time", source, "Timestamp strings resolve to the same numeric time", clip=clip, bone=bone)
        numeric_times.add(time)
        if length is not None and time > length:
            report.unknown("keyframe_after_length", source,
                           "Keyframes beyond animation_length may intentionally support trimming/interpolation; author intent and playback are not checked",
                           clip=clip, bone=bone, channel=channel)
        payload(data)
    return len(value)


def _animations(documents: list[tuple[str, dict]], bone_names: set | None,
                report: _Report) -> tuple[list, int, bool]:
    inventory, keyframes, bone_references, all_supported, seen_names = [], 0, 0, True, set()
    for source, document in documents:
        if document.get("format_version") != "1.8.0":
            all_supported = False
            report.unknown("unsupported_animation_version", source,
                           "Animation schema compatibility for versions other than 1.8.0")
            continue
        clips = document.get("animations")
        if not isinstance(clips, dict):
            report.issue("error", "invalid_animations", source, "animations must be an object")
            continue
        if len(inventory) + len(clips) > MAX_CLIPS:
            raise ValueError("Animation clip count exceeds safety limit")
        for name, clip in clips.items():
            if not _name(name) or not isinstance(clip, dict):
                report.issue("error", "invalid_clip", source, "Animation clip must have a name and object payload")
                continue
            if name in seen_names:
                report.unknown("ambiguous_clip_source", source,
                               "Duplicate clip names across declared files require explicit source-selection intent", clip=name)
            seen_names.add(name)
            length = clip.get("animation_length")
            if "animation_length" in clip and (not _finite(length) or length < 0):
                report.issue("error", "invalid_animation_length", source, "animation_length must be finite and nonnegative", clip=name)
                length = None
            if "loop" in clip and not (type(clip["loop"]) is bool or clip["loop"] == "hold_on_last_frame"):
                report.unknown("unsupported_loop", source, "Expression or custom loop semantics are not evaluated", clip=name)
            for field in ("timeline", "sound_effects", "particle_effects", "anim_time_update", "blend_weight", "start_delay", "loop_delay", "override_previous_animation"):
                if field in clip:
                    report.unknown("unsupported_clip_semantics", source, "Clip events, expressions and controller blending are not checked", clip=name, field=field)
            bones = clip.get("bones", {})
            if not isinstance(bones, dict):
                report.issue("error", "invalid_animation_bones", source, "Animation bones must be an object", clip=name)
                bones = {}
            if len(bones) > MAX_BONES:
                raise ValueError("Animated bone count exceeds safety limit")
            bone_references += len(bones)
            if bone_references > MAX_ANIMATED_BONE_REFERENCES:
                raise ValueError("Total animated bone references exceed safety limit")
            inventory.append({"name": name, "source": source, "animation_length": length,
                              "bones": len(bones)})
            for bone, channels in bones.items():
                if not _name(bone) or not isinstance(channels, dict):
                    report.issue("error", "invalid_animation_bone", source, "Animated bone needs a name and object channels", clip=name)
                    continue
                if bone_names is not None and bone not in bone_names:
                    report.unknown("unmatched_animation_bone", source,
                                   "Unmatched bones may belong to a shared animation; explicit pairing intent is required", clip=name, bone=bone)
                for channel, value in channels.items():
                    if channel not in ("rotation", "position", "scale"):
                        report.unknown("unsupported_animation_channel", source,
                                       "Animation channels other than rotation/position/scale are not checked", clip=name, bone=bone)
                        continue
                    keyframes += _channel(value, channel, length, source, name, bone, report)
                    if keyframes > MAX_KEYFRAMES:
                        raise ValueError("Animation keyframe count exceeds safety limit")
    return inventory, keyframes, all_supported


def audit_geckolib(project_root: Path, profile_path: Path, geometry: str,
                   animation_files: list[str] | None = None, texture: str | None = None,
                   required_animations: list[str] | None = None, offset: int = 0,
                   limit: int = 30) -> dict:
    """Audit declared files only; unsafe/out-of-contract inputs raise ValueError.

    Profile must reside within project_root and declare nonempty absolute
    allowed_asset_roots. Relative asset inputs resolve from project_root.
    No fallback to allowed_gui_roots is performed. Successful static checks
    always remain partial; semantic static errors return fail.
    """
    if type(offset) is not int or offset < 0 or type(limit) is not int or not 1 <= limit <= 100:
        raise ValueError("offset must be >=0 and limit must be 1..100 integers")
    animation_files = [] if animation_files is None else animation_files
    required_animations = [] if required_animations is None else required_animations
    if not isinstance(animation_files, list) or len(animation_files) > MAX_ANIMATION_FILES:
        raise ValueError("animation_files must contain at most eight explicit paths")
    if not isinstance(required_animations, list) or len(required_animations) > MAX_CLIPS or any(not _name(name) for name in required_animations):
        raise ValueError("required_animations must be a bounded list of nonempty names")
    root = Path(project_root).resolve(strict=True)
    if not root.is_dir():
        raise ValueError("project_root must be a directory")
    profile_candidate = Path(profile_path)
    if not profile_candidate.is_absolute():
        profile_candidate = root / profile_candidate
    profile_data = _read(_inside(profile_candidate, [root]), MAX_PROFILE_BYTES)
    profile = _json(profile_data)
    allowed = profile.get("allowed_asset_roots")
    if not isinstance(allowed, list) or not 1 <= len(allowed) <= 16:
        raise ValueError("Profile must declare 1..16 allowed_asset_roots; no root fallback is allowed")
    roots = []
    for value in allowed:
        if not isinstance(value, str) or not Path(value).is_absolute():
            raise ValueError("allowed_asset_roots must contain absolute directory paths")
        try:
            resolved = Path(value).resolve(strict=True)
        except (OSError, RuntimeError) as error:
            raise ValueError("Configured allowed_asset_root cannot be resolved") from error
        if not resolved.is_dir():
            raise ValueError("Configured allowed_asset_root must be a directory")
        roots.append(resolved)
    inputs, seen = [], set()

    def asset(value, role, extension):
        if not isinstance(value, str) or not value or Path(value).suffix.lower() != extension:
            raise ValueError(f"{role} must be an explicit {extension} file path")
        path = Path(value)
        path = _inside(path if path.is_absolute() else root / path, roots)
        if path in seen:
            raise ValueError("Each declared input file must be unique")
        seen.add(path)
        data = _read(path, MAX_FILE_BYTES)
        inputs.append({"role": role, "path": str(path), "bytes": len(data),
                       "sha256": hashlib.sha256(data).hexdigest(), "hash_type": "file_bytes_sha256"})
        return data, str(path)

    report = _Report()
    geo_data, geo_source = asset(geometry, "geometry", ".json")
    geo_document = _json(geo_data)
    bones, description, cube_count = _geometry(geo_document, geo_source, report)
    selected = description is not None
    animation_documents = []
    for value in animation_files:
        data, source = asset(value, "animation", ".json")
        animation_documents.append((source, _json(data)))
    clips, keyframes, animation_supported = _animations(animation_documents,
                                                       {b["name"] for b in bones} if selected else None, report)
    if not selected and animation_documents:
        report.not_checked.add("Geometry-to-animation bone matching without a selected supported geometry")
    names = {clip["name"] for clip in clips}
    for required in sorted(set(required_animations) - names):
        if animation_supported:
            report.issue("error", "missing_required_animation", geo_source, "Required animation clip is absent from the declared files", clip=required)
        else:
            report.unknown("required_animation_unverifiable", geo_source,
                           "Required animation presence in unsupported animation formats is not checked", clip=required)
    texture_dimensions = None
    if texture is not None:
        data, source = asset(texture, "texture", ".png")
        try:
            from PIL import Image
        except ImportError:
            report.unknown("png_decoder_unavailable", source, "PNG decoding unavailable; use the existing QA Pillow runtime")
        else:
            try:
                with Image.open(io.BytesIO(data)) as image:
                    width, height = image.size
                    if image.format != "PNG" or getattr(image, "n_frames", 1) != 1:
                        raise ValueError("Texture must be a single-frame PNG")
                    if width > MAX_TEXTURE_DIMENSION or height > MAX_TEXTURE_DIMENSION:
                        raise ValueError("Texture dimensions exceed decoder safety limit")
                    image.load()
                    texture_dimensions = [width, height]
                if description and all(type(description.get(k)) is int and description[k] > 0 for k in ("texture_width", "texture_height")):
                    if texture_dimensions != [description["texture_width"], description["texture_height"]]:
                        report.issue("warning", "texture_dimension_difference", source,
                                     "PNG dimensions differ from geometry UV coordinate dimensions; intentional scaling requires explicit review")
            except (OSError, ValueError, Image.DecompressionBombError) as error:
                report.issue("error", "invalid_png", source, f"PNG cannot be decoded within the texture contract: {type(error).__name__}")
    else:
        report.not_checked.add("PNG decode and dimensions (no texture explicitly supplied)")
    return {"status": "fail" if report.errors else "partial",
            "summary": f"Declared GeckoLib static subset: {len(bones)} bones, {cube_count} cuboids, {len(clips)} clips; {report.errors} errors, {report.warnings} warnings. Runtime compatibility remains unverified.",
            "inputs": inputs, "profile_sha256": hashlib.sha256(profile_data).hexdigest(),
            "profile_hash_type": "file_bytes_sha256", "error_count": report.errors, "warning_count": report.warnings,
            "issues": _page(report.issues, offset, limit), "bones": _page(bones, offset, limit),
            "clips": _page(clips, offset, limit), "cube_count": cube_count,
            "keyframe_count": keyframes, "texture_dimensions": texture_dimensions,
            "coverage": {"scope": "Explicit declared files only; no discovery or filename pairing",
                         "geometry_version": geo_document.get("format_version") if _name(geo_document.get("format_version")) else "unknown",
                         "supported_geometry_selected": selected,
                         "geometry_schema": "1.12.0 single geometry cuboids/basic bone tree",
                         "animation_schema": "1.8.0 finite numeric rotation/position/scale subset",
                         "animation_files": len(animation_documents),
                         "required_animations": sorted(set(required_animations)),
                         "limits_are": "Parser safety bounds, not artistic or game-performance budgets",
                         "checked": ["Bounded safe JSON and explicit resolved allowed paths", "Unique bones, parent existence and iterative parent-cycle detection", "Description dimensions and cuboid numeric vectors", "Declared clips, basic numeric keyframe times and required clip presence"]},
            "not_checked": sorted(report.not_checked)}
