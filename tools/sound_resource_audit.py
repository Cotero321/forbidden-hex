"""Bounded, read-only Minecraft 1.20.1 sound resource checks (stdlib only).

Vorbis identification headers are inspected, never decoded or played. This module
does not import the QA CLI, execute Java/FFmpeg, write reports, or scan registries.
"""
from __future__ import annotations

import hashlib
import json
import math
import os
from pathlib import Path, PureWindowsPath
import re
import stat


MAX_FILE_BYTES = 16 * 1024 * 1024
MAX_PROFILE_BYTES = 256 * 1024
MAX_JSON_BYTES = 32 * 1024 * 1024
MAX_TOTAL_BYTES = 512 * 1024 * 1024
MAX_FILES = 20000
MAX_EVENTS = 20000
MAX_SOUND_ENTRIES = 100000
MAX_ENTRIES_PER_EVENT = 1000
MAX_LANGUAGE_KEYS = 200000
MAX_DIRECTORY_ENTRIES = 4096
MAX_NAMESPACES = 256
MAX_ISSUES = 20000
MAX_ID_LENGTH = 512
OGG_PREFIX_BYTES = 65536
_NAMESPACE = re.compile(r"[a-z0-9_.-]+\Z")
_RESOURCE_PATH = re.compile(r"[a-z0-9/._-]+\Z")
_NOT_CHECKED = [
    "Runtime SoundEvent registration and Java/dynamic resource IDs",
    "Playback, positional attenuation, trigger deduplication and start/stop lifecycle",
    "Complete audio decoding, later Ogg pages/packets and Ogg CRC validation",
    "Duration, peak/silence, loop boundaries and actual listening",
    "Source ownership, licenses, attribution and permitted game/commercial use",
    "Packaged JAR, resource-pack priority and Minecraft client/server runtime",
    "Base-game/dependency language resources are unavailable; missing local subtitle keys do not prove runtime absence",
]


def _page(items: list, offset: int, limit: int) -> dict:
    selected = items[offset:offset + limit]
    more = offset + len(selected) < len(items)
    return {"total_count": len(items), "count": len(selected), "offset": offset,
            "items": selected, "has_more": more,
            "next_offset": offset + len(selected) if more else None}


def _json_object(pairs: list[tuple]) -> dict:
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("Duplicate JSON object key: " + key[:128])
        result[key] = value
    return result


def _json_float(value: str) -> float:
    result = float(value)
    if not math.isfinite(result):
        raise ValueError("Non-finite JSON number")
    return result


def _bad_constant(value: str):
    raise ValueError("Non-finite JSON constant: " + value)


def _parse_json(raw: bytes):
    return json.loads(raw.decode("utf-8-sig"), object_pairs_hook=_json_object,
                      parse_float=_json_float, parse_constant=_bad_constant)


def _resource_id(value, *, explicit=False) -> str:
    if not isinstance(value, str) or not value or len(value) > MAX_ID_LENGTH:
        raise ValueError("Resource ID must be a nonempty string of at most 512 characters")
    if explicit and ":" not in value:
        raise ValueError("event_ids must use explicit namespace:path IDs")
    if ":" in value:
        namespace, name = value.split(":", 1)
        if explicit and not namespace:
            raise ValueError("event_ids must specify a nonempty namespace")
        namespace = namespace or "minecraft"
    else:
        namespace, name = "minecraft", value
    if (not _NAMESPACE.fullmatch(namespace) or not _RESOURCE_PATH.fullmatch(name)
            or name.startswith("/") or any(part in (".", "..") for part in name.split("/"))):
        raise ValueError("Invalid or unsafe Minecraft resource ID")
    return namespace + ":" + name


def _contained(path: Path, root: Path, *, strict=True) -> Path:
    try:
        resolved = path.resolve(strict=strict)
    except (OSError, RuntimeError) as exc:
        raise ValueError("Cannot resolve resource path") from exc
    if not resolved.is_relative_to(root):
        raise ValueError("Resource path resolves outside its allowed root")
    return resolved


def _signature(info: os.stat_result) -> tuple:
    return info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns


def _read_file(path: Path, root: Path, maximum: int, *, keep: bool) -> tuple[bytes, str, int]:
    """Bound reads and hash bytes from one open regular file; do not follow escapes."""
    resolved = _contained(path, root)
    before = resolved.stat()
    if not stat.S_ISREG(before.st_mode):
        raise ValueError("Input must be a regular file")
    if before.st_size > maximum:
        raise ValueError("Input exceeds the configured byte limit")
    digest, captured, size = hashlib.sha256(), bytearray(), 0
    with resolved.open("rb") as stream:
        opened = os.fstat(stream.fileno())
        if _signature(opened) != _signature(before):
            raise ValueError("Input changed before reading")
        while True:
            block = stream.read(min(65536, maximum + 1 - size))
            if not block:
                break
            size += len(block)
            if size > maximum:
                raise ValueError("Input exceeds the configured byte limit")
            digest.update(block)
            remaining = maximum if keep else OGG_PREFIX_BYTES - len(captured)
            if remaining > 0:
                captured.extend(block[:remaining])
        if _signature(os.fstat(stream.fileno())) != _signature(opened):
            raise ValueError("Input changed while reading")
    if (size != before.st_size or _contained(path, root) != resolved
            or _signature(resolved.stat()) != _signature(before)):
        raise ValueError("Input identity or contents changed while reading")
    return bytes(captured), digest.hexdigest(), size


def _vorbis_header(prefix: bytes) -> dict:
    """Inspect only a complete first identification packet on the first Ogg page."""
    if len(prefix) < 27 or prefix[:4] != b"OggS":
        return {"status": "fail", "kind": "invalid_ogg_header", "message": "Missing Ogg capture/header."}
    if prefix[4] != 0:
        return {"status": "partial", "kind": "unsupported_ogg_version", "message": "Unknown Ogg version."}
    if prefix[5] & 1:
        return {"status": "partial", "kind": "fragmented_identification_packet",
                "message": "Continued first packet is unsupported; no codec approval."}
    if not prefix[5] & 2 or int.from_bytes(prefix[18:22], "little") != 0:
        return {"status": "fail", "kind": "invalid_ogg_bos", "message": "Expected the first beginning-of-stream page."}
    segments = prefix[26]
    if len(prefix) < 27 + segments or segments == 0:
        return {"status": "fail", "kind": "invalid_ogg_lacing", "message": "Missing first-page lacing table."}
    lacing = prefix[27:27 + segments]
    if len(prefix) < 27 + segments + sum(lacing):
        return {"status": "fail", "kind": "truncated_ogg_page", "message": "First Ogg page is truncated."}
    packet_size = 0
    for size in lacing:
        packet_size += size
        if size < 255:
            break
    else:
        return {"status": "partial", "kind": "fragmented_identification_packet",
                "message": "Identification packet spans pages; this header checker does not reassemble packets."}
    packet = prefix[27 + segments:27 + segments + packet_size]
    if packet.startswith(b"OpusHead"):
        return {"status": "fail", "kind": "opus_not_vorbis", "codec": "opus",
                "message": "Ogg Opus is not Minecraft Ogg Vorbis delivery."}
    if not packet.startswith(b"\x01vorbis"):
        return {"status": "partial", "kind": "unknown_ogg_codec",
                "message": "First packet is not a recognized Vorbis identification header."}
    if len(packet) != 30:
        return {"status": "fail", "kind": "invalid_vorbis_header", "message": "Vorbis identification packet must contain 30 bytes."}
    if int.from_bytes(packet[7:11], "little") != 0:
        return {"status": "partial", "kind": "unsupported_vorbis_version", "codec": "vorbis",
                "message": "Unknown Vorbis version; compatibility not checked."}
    channels, sample_rate = packet[11], int.from_bytes(packet[12:16], "little")
    small, large = packet[28] & 15, packet[28] >> 4
    if channels == 0 or sample_rate == 0 or not (6 <= small <= large <= 13) or not packet[29] & 1:
        return {"status": "fail", "kind": "invalid_vorbis_header",
                "message": "Invalid channels, sample rate, block sizes or framing bit."}
    return {"status": "partial", "codec": "vorbis", "channels": channels, "sample_rate": sample_rate,
            "identification_header_checked": True, "complete_decode_checked": False}


class _Audit:
    def __init__(self, project: Path):
        self.project = project
        self.roots: list[Path] = []
        self.inputs: list[dict] = []
        self.issues: list[dict] = []
        self.definitions: dict[str, tuple[dict, str]] = {}
        self.namespaces: set[str] = set()
        self.local_namespaces: set[str] = set()
        self.languages: dict[str, dict[str, tuple[str, str, str]]] = {"en_us": {}, "zh_cn": {}}
        self.resource_sources: dict[tuple, str] = {}
        self.media: dict[str, dict] = {}
        self.external: set[str] = set()
        self.bytes_read = self.json_bytes = self.language_keys = self.entries = 0
        self.sound_documents = self.header_count = self.subtitle_absent = self.declarations = 0

    def issue(self, kind: str, message: str, *, severity="error", **details):
        if len(self.issues) >= MAX_ISSUES:
            raise ValueError("Sound audit exceeds 20000 issues; narrow or repair the inputs")
        # Never reflect unbounded user JSON strings into the response.
        clipped = {key: value[:1024] if isinstance(value, str) else value for key, value in details.items()}
        self.issues.append({"kind": kind, "severity": severity, "message": message, **clipped})

    def source(self, path: Path) -> str:
        return path.relative_to(self.project).as_posix()

    def read(self, path: Path, root: Path, *, kind: str, **details) -> bytes:
        if len(self.inputs) >= MAX_FILES:
            raise ValueError("Sound audit exceeds 20000 input files")
        is_json = kind != "ogg"
        size = _contained(path, root).stat().st_size
        if self.bytes_read + size > MAX_TOTAL_BYTES or (is_json and self.json_bytes + size > MAX_JSON_BYTES):
            raise ValueError("Sound audit exceeds total byte budget (512 MiB, JSON 32 MiB)")
        data, digest, size = _read_file(path, root, MAX_FILE_BYTES, keep=is_json)
        self.bytes_read += size
        self.json_bytes += size if is_json else 0
        self.inputs.append({"path": self.source(path), "kind": kind, "sha256": digest,
                            "hash_type": "file_bytes_sha256", "bytes": size, **details})
        return data

    def json(self, path: Path, root: Path, *, kind: str, **details):
        data = self.read(path, root, kind=kind, **details)
        try:
            value = _parse_json(data)
        except (UnicodeError, ValueError, RecursionError) as exc:
            self.issue("invalid_json", str(exc)[:256], source=self.source(path))
            return None
        if not isinstance(value, dict):
            self.issue("invalid_json_root", "Resource JSON must be an object.", source=self.source(path))
            return None
        return value

    def collision(self, namespace: str, relative: str, path: Path):
        key, source = (namespace, relative), self.source(path)
        if key in self.resource_sources:
            self.issue("duplicate_resource_path", "Same resource path exists in multiple configured roots; effective pack layering is not simulated.",
                       namespace=namespace, resource=relative, source=source,
                       previous_source=self.resource_sources[key])
        else:
            self.resource_sources[key] = source

    def scan(self):
        for root in self.roots:
            assets = _contained(root / "assets", root, strict=False)
            if not assets.is_dir():
                continue
            with os.scandir(assets) as stream:
                entries = []
                for entry in stream:
                    if len(entries) >= MAX_DIRECTORY_ENTRIES:
                        raise ValueError("assets directory exceeds 4096 entries")
                    entries.append(entry)
            for entry in sorted(entries, key=lambda value: value.name):
                if not entry.is_dir():
                    continue
                folder = _contained(Path(entry.path), root)
                namespace = entry.name
                if not _NAMESPACE.fullmatch(namespace):
                    self.issue("unsupported_namespace_directory", "Directory is not a Minecraft namespace; skipped.",
                               severity="unknown", source=self.source(folder))
                    continue
                self.namespaces.add(namespace)
                if len(self.namespaces) > MAX_NAMESPACES:
                    raise ValueError("Sound audit exceeds 256 namespaces")
                self.local_namespaces.add(namespace)
                for relative, language in (("sounds.json", None), ("lang/en_us.json", "en_us"), ("lang/zh_cn.json", "zh_cn")):
                    candidate = folder / relative
                    _contained(candidate, root, strict=False)
                    if not candidate.exists():
                        continue
                    self.collision(namespace, relative, candidate)
                    kind = "language" if language else "sounds"
                    values = self.json(candidate, root, kind=kind, namespace=namespace,
                                       **({"language": language} if language else {}))
                    if values is None:
                        continue
                    source = self.source(candidate)
                    if language:
                        self.load_language(values, namespace, language, source)
                    else:
                        self.sound_documents += 1
                        self.declarations += len(values)
                        if self.declarations > MAX_EVENTS:
                            raise ValueError("Sound audit exceeds 20000 event declarations")
                        for name, definition in values.items():
                            try:
                                if ":" in name:
                                    raise ValueError("sounds.json keys are paths within their assets namespace")
                                event_id = _resource_id(namespace + ":" + name, explicit=True)
                            except ValueError as exc:
                                self.issue("invalid_event_id", str(exc), source=source, event_id=name)
                                continue
                            if event_id in self.definitions:
                                self.issue("duplicate_event_definition", "Event is declared by multiple sources; first declaration used for diagnostics.",
                                           event_id=event_id, source=source, previous_source=self.definitions[event_id][1])
                            else:
                                self.definitions[event_id] = (definition, source)

    def load_language(self, values: dict, namespace: str, language: str, source: str):
        self.language_keys += len(values)
        if self.language_keys > MAX_LANGUAGE_KEYS:
            raise ValueError("Sound audit exceeds 200000 language keys")
        table = self.languages[language]
        for key, value in values.items():
            if not isinstance(value, str) or not value.strip():
                self.issue("invalid_translation", "Translation must be a nonempty string.", source=source, language=language, key=key)
                continue
            previous = table.get(key)
            if previous and previous[0] != value:
                self.issue("conflicting_translation_key", "Global language key has conflicting values across local resources.",
                           source=source, previous_source=previous[1], language=language, key=key,
                           namespace=namespace, previous_namespace=previous[2])
            else:
                table[key] = (value, source, namespace)

    def is_local(self, namespace: str) -> bool:
        # Base-game resources are not an exhaustive input even if a local pack
        # overrides a few assets/minecraft entries.
        return namespace in self.local_namespaces and namespace != "minecraft"

    def missing(self, resource_id: str, *, event_id: str, kind: str):
        namespace = resource_id.split(":", 1)[0]
        if self.is_local(namespace):
            self.issue("missing_" + kind, "Explicit local resource is missing from configured roots.", event_id=event_id, reference=resource_id)
        else:
            self.external.add(namespace)
            self.issue("external_" + kind + "_not_checked", "No supplied source proves this external resource; it is not declared missing.",
                       severity="unknown", event_id=event_id, reference=resource_id)

    def sound_file(self, resource_id: str, event_id: str) -> dict:
        if resource_id in self.media:
            return self.media[resource_id]
        namespace, name = resource_id.split(":", 1)
        paths = []
        for root in self.roots:
            candidate = root / "assets" / namespace / "sounds" / (name + ".ogg")
            resolved = _contained(candidate, root, strict=False)
            if resolved.exists():
                paths.append((candidate, root))
        if not paths:
            self.missing(resource_id, event_id=event_id, kind="ogg")
            result = {"status": "fail" if self.is_local(namespace) else "partial"}
        else:
            results = []
            for path, root in paths:
                self.collision(namespace, "sounds/" + name + ".ogg", path)
                prefix = self.read(path, root, kind="ogg", resource_id=resource_id)
                info = _vorbis_header(prefix)
                if "kind" in info:
                    self.issue(info["kind"], info["message"], severity="error" if info["status"] == "fail" else "unknown",
                               source=self.source(path), event_id=event_id, reference=resource_id)
                if info.get("identification_header_checked"):
                    self.header_count += 1
                    self.inputs[-1]["header"] = info
                results.append(info)
            result = results[0]
        self.media[resource_id] = result
        return result

    def parse_event(self, event_id: str) -> tuple[dict, list[str]]:
        definition, source = self.definitions[event_id]
        report = {"event_id": event_id, "source": source, "subtitle": None,
                  "sound_count": 0, "file_reference_count": 0, "event_reference_count": 0,
                  "vorbis_identification_header_count": 0}
        references = []
        if not isinstance(definition, dict):
            self.issue("invalid_event_schema", "Sound event definition must be an object.", event_id=event_id, source=source)
            return report, references
        for key in definition.keys() - {"sounds", "subtitle", "replace"}:
            self.issue("unknown_event_field", "Unknown field is outside this checker's schema coverage.",
                       severity="unknown", event_id=event_id, field=key)
        if "replace" in definition and type(definition["replace"]) is not bool:
            self.issue("invalid_replace", "replace must be boolean.", event_id=event_id)
        subtitle = definition.get("subtitle")
        if "subtitle" not in definition:
            self.subtitle_absent += 1  # Vanilla allows events without subtitles.
        elif not isinstance(subtitle, str) or not subtitle or len(subtitle) > 1024:
            self.issue("invalid_subtitle", "subtitle must be a nonempty translation key of at most 1024 characters.", event_id=event_id)
        else:
            report["subtitle"] = subtitle
            for language, table in self.languages.items():
                if subtitle not in table:
                    self.issue("missing_subtitle_translation", "Project contract requires this subtitle in supplied local language resources; base-game/dependency languages are unavailable, so runtime absence is not established.",
                               event_id=event_id, key=subtitle, language=language)
        sounds = definition.get("sounds", [])
        if not isinstance(sounds, list):
            self.issue("invalid_sounds_list", "sounds must be an array when present.", event_id=event_id)
            return report, references
        if len(sounds) > MAX_ENTRIES_PER_EVENT:
            raise ValueError("One event exceeds 1000 sound entries")
        self.entries += len(sounds)
        if self.entries > MAX_SOUND_ENTRIES:
            raise ValueError("Sound audit exceeds 100000 checked entries")
        report["sound_count"] = len(sounds)
        for index, entry in enumerate(sounds):
            if isinstance(entry, str):
                entry = {"name": entry}
            if not isinstance(entry, dict):
                self.issue("unsupported_sound_entry", "Sound entry is neither a string nor an object.",
                           severity="unknown", event_id=event_id, index=index)
                continue
            for key in entry.keys() - {"name", "type", "volume", "pitch", "weight", "stream", "preload", "attenuation_distance"}:
                self.issue("unknown_sound_field", "Unknown field is outside this checker's schema coverage.",
                           severity="unknown", event_id=event_id, index=index, field=key)
            for key in ("volume", "pitch"):
                value = entry.get(key, 1)
                if (type(value) not in (int, float) or value <= 0
                        or (type(value) is float and not math.isfinite(value))):
                    self.issue("invalid_sound_parameter", key + " must be a finite positive number (no arbitrary upper bound).",
                               event_id=event_id, index=index, field=key)
            weight = entry.get("weight", 1)
            if type(weight) is not int or not 1 <= weight <= 2147483647:
                self.issue("invalid_sound_parameter", "weight must be a positive Java integer.", event_id=event_id, index=index, field="weight")
            distance = entry.get("attenuation_distance", 16)
            if type(distance) is not int or not -2147483648 <= distance <= 2147483647:
                self.issue("invalid_sound_parameter", "attenuation_distance must be a Java integer; no project-wide distance cap is imposed.",
                           event_id=event_id, index=index, field="attenuation_distance")
            for key in ("stream", "preload"):
                if key in entry and type(entry[key]) is not bool:
                    self.issue("invalid_sound_parameter", key + " must be boolean.", event_id=event_id, index=index, field=key)
            try:
                target = _resource_id(entry.get("name"))
            except ValueError as exc:
                self.issue("invalid_sound_reference", str(exc), event_id=event_id, index=index)
                continue
            sound_type = entry.get("type", "file")
            if sound_type == "event":
                references.append(target)
                report["event_reference_count"] += 1
            elif sound_type == "file":
                report["file_reference_count"] += 1
                header = self.sound_file(target, event_id)
                if header.get("identification_header_checked"):
                    report["vorbis_identification_header_count"] += 1
                    if header["channels"] != 1 and not ("music" in event_id or "/music/" in target or ":music/" in target):
                        self.issue("positional_channel_review", "Multiple channels: confirm playback role; mono is recommended for positional SFX, while music/UI may correctly use stereo.",
                                   severity="warning", event_id=event_id, reference=target, channels=header["channels"])
            else:
                self.issue("unsupported_sound_type", "Only file/event types are checked; unknown type was not treated as a file.",
                           severity="unknown", event_id=event_id, index=index)
        return report, references


def _cycles(audit: _Audit, graph: dict[str, list[str]]):
    """Iterative DFS: long event chains must not exhaust the Python call stack."""
    colors, positions, route = {}, {}, []
    for start in graph:
        if colors.get(start):
            continue
        colors[start], positions[start] = 1, 0
        route.append(start)
        stack = [(start, iter(graph[start]))]
        while stack:
            current, children = stack[-1]
            child = next(children, None)
            if child is None:
                stack.pop()
                colors[current] = 2
                positions.pop(current)
                route.pop()
            elif child in graph:
                if colors.get(child) == 1:
                    position = positions[child]
                    audit.issue("event_reference_cycle", "Event reference cycle prevents a finite sound selection.",
                                event_id=current, reference=child, cycle_length=len(route) - position,
                                cycle_sample=route[position:position + 16])
                elif not colors.get(child):
                    colors[child], positions[child] = 1, len(route)
                    route.append(child)
                    stack.append((child, iter(graph[child])))


def audit_sounds(project_root: Path, profile_path: Path, event_ids: list[str] | None = None,
                 offset: int = 0, limit: int = 30) -> dict:
    """Audit local sounds, subtitle keys and Vorbis headers without side effects.

    None selects all local definitions. Explicit IDs (at most 100) also traverse
    local event dependencies. Bad request/path/size bounds raise ValueError;
    resource content failures are diagnostics. Every successful return is at
    least partial because listening, licensing and runtime remain unchecked.
    """
    if type(offset) is not int or offset < 0 or type(limit) is not int or not 1 <= limit <= 100:
        raise ValueError("offset must be >=0 and limit must be 1..100 integers")
    if event_ids is not None:
        if not isinstance(event_ids, list) or not 1 <= len(event_ids) <= 100:
            raise ValueError("event_ids must be None or a list of 1..100 explicit IDs")
        event_ids = list(dict.fromkeys(_resource_id(value, explicit=True) for value in event_ids))
    project = Path(project_root).resolve(strict=True)
    if not project.is_dir():
        raise ValueError("project_root must be a directory")
    profile_candidate = Path(profile_path)
    if not profile_candidate.is_absolute():
        profile_candidate = project / profile_candidate
    raw, profile_hash, _ = _read_file(profile_candidate, project, MAX_PROFILE_BYTES, keep=True)
    try:
        profile = _parse_json(raw)
    except (UnicodeError, ValueError, RecursionError) as exc:
        raise ValueError("Invalid project profile JSON") from exc
    if not isinstance(profile, dict):
        raise ValueError("Project profile must be an object")
    values = profile.get("resource_roots")
    if not isinstance(values, list) or not 1 <= len(values) <= 8:
        raise ValueError("resource_roots must contain 1..8 project-relative paths")
    audit = _Audit(project)
    configured_roots = []
    for value in values:
        if (not isinstance(value, str) or not value or len(value) > 1024
                or Path(value).is_absolute() or PureWindowsPath(value).drive
                or ".." in value.replace("\\", "/").split("/")):
            raise ValueError("Resource roots must be bounded project-relative paths without traversal")
        root = _contained(project / value, project, strict=False)
        if root in audit.roots:
            raise ValueError("Resource roots must resolve to distinct directories")
        configured_roots.append(value)
        if not root.exists():
            audit.issue("resource_root_not_present", "Configured root is absent; its resources were not checked.", severity="unknown", source=value)
        elif not root.is_dir():
            raise ValueError("Resource root must be a directory")
        audit.roots.append(root)
    baseline = profile.get("baseline", {})
    namespace = baseline.get("namespace") if isinstance(baseline, dict) else None
    if namespace is not None:
        if not isinstance(namespace, str) or not _NAMESPACE.fullmatch(namespace):
            raise ValueError("Invalid baseline namespace")
        audit.local_namespaces.add(namespace)
    audit.scan()
    selected = sorted(audit.definitions) if event_ids is None else event_ids
    reports, graph = {}, {}
    pending = list(reversed(selected))
    while pending:
        event_id = pending.pop()
        if event_id in reports:
            continue
        if event_id not in audit.definitions:
            audit.missing(event_id, event_id=event_id, kind="event")
            reports[event_id] = {"event_id": event_id, "source": None, "sound_count": 0}
            continue
        report, references = audit.parse_event(event_id)
        reports[event_id], graph[event_id] = report, references
        for target in references:
            if target not in audit.definitions:
                audit.missing(target, event_id=event_id, kind="event")
            elif target not in reports:
                pending.append(target)
    _cycles(audit, graph)
    errors = sum(issue["severity"] == "error" for issue in audit.issues)
    warnings = sum(issue["severity"] == "warning" for issue in audit.issues)
    unknown = len(audit.issues) - errors - warnings
    not_checked = list(_NOT_CHECKED)
    if audit.external:
        not_checked.append("External resource definitions/files are unavailable; see the paged external_namespaces list.")
    return {
        "status": "fail" if errors else "partial",
        "summary": f"Checked {len(reports)} events, {len(audit.media)} file references and {audit.header_count} Vorbis identification headers; {errors} errors, {warnings} warnings, {unknown} unknowns. Full decode/listening/runtime/rights remain unchecked.",
        "profile_sha256": profile_hash,
        "inputs": _page(audit.inputs, offset, limit),
        "issues": _page(audit.issues, offset, limit),
        "events": _page([reports[key] for key in sorted(reports)], offset, limit),
        "external_namespaces": _page(sorted(audit.external), offset, limit),
        "counts": {"errors": errors, "warnings": warnings, "unknown": unknown,
                   "definitions": len(audit.definitions), "declarations": audit.declarations,
                   "selected_events": len(selected),
                   "checked_events": len(reports), "sound_documents": audit.sound_documents,
                   "referenced_files": len(audit.media), "vorbis_identification_headers": audit.header_count,
                   "events_without_declared_subtitle": audit.subtitle_absent,
                   "input_bytes": audit.bytes_read, "json_bytes": audit.json_bytes},
        "coverage": {
            "resource_roots": configured_roots, "namespaces": sorted(audit.namespaces),
            "scope": "all local event definitions" if event_ids is None else "selected explicit IDs and their local event dependencies",
            "subtitle_lookup": "Project contract: every declared subtitle is required in supplied local en_us/zh_cn resources. Keys are global across namespaces; sources retained and conflicts fail. Base-game/dependency languages are unavailable; missing local keys do not prove runtime absence.",
            "bare_sound_name_namespace": "minecraft (Minecraft 1.20.1 ResourceLocation default)",
            "resource_conflicts": "Same resource path across roots fails; first event definition used only for diagnostics; effective pack ordering not simulated.",
            "checked": ["Bounded strict JSON and input byte hashes", "Local file/event references and iterative event cycle checks",
                        "Basic Minecraft 1.20.1 sound entry fields", "Declared en_us/zh_cn subtitle keys",
                        "First Ogg page Vorbis identification header, channels and sample rate"],
            "header_only": True, "complete_decode_checked": False,
            "unreferenced_ogg_files_checked": False,
            "limits": {"file_bytes": MAX_FILE_BYTES, "total_bytes": MAX_TOTAL_BYTES,
                       "json_bytes": MAX_JSON_BYTES, "files": MAX_FILES, "events": MAX_EVENTS,
                       "sound_entries": MAX_SOUND_ENTRIES, "page_limit": 100},
        },
        "not_checked": not_checked,
    }
