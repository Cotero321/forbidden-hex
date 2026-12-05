"""Export the native court performance using GeckoLib 4.4.9's model axes.

Open the production blend in Blender 4.5 and run this script, or pass it with
--background <blend> --python <this file>. The only edited clip is the court intro.
"""

import json
import math
import re
from decimal import Decimal
from pathlib import Path

import bpy
from mathutils import Euler, Matrix, Vector

ROOT = Path(__file__).resolve().parents[4]
ASSETS = ROOT / "src/main/resources/assets/forbidden_hex"
ANIMATION = ASSETS / "animations/entity/agaitolos_stage1.animation.json"
STAGE = ASSETS / "geo/cinematic/agaitolos_stage.geo.json"
CLIP = "animation.agaitolos.cg.intro"
FPS = 20
END = 440
PIXELS_PER_COURT_BLOCK = 4
TO_BLENDER = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))
TO_GAME = TO_BLENDER.transposed()
CUTS = (0, 80, 160, 240, 290, 350)
MARKERS = ("cg_actor_origin", "cg_crown_top", "cg_eye_center", "cg_grip_anchor",
           "cg_blade_envelope", "cg_scythe_contact", "cg_flight_grip")
EVENTS = {
    0: ("respawn_begin", "court_ignite_sfx"),
    118: ("right_step_1",), 150: ("left_step_1",), 160: ("rift_open",),
    182: ("right_step_2",), 188: ("scythe_flight",), 214: ("left_step_2",),
    238: ("right_step_3",), 240: ("scythe_catch",),
    290: ("scythe_contact", "scythe_set_sfx"), 292: ("court_wave",),
    370: ("banner_cue",), 440: ("release",),
}


def timecode(tick):
    return str(Decimal(tick) / FPS)


def position(value):
    x, y, z = value * PIXELS_PER_COURT_BLOCK
    return (-x, y, z)


def rotation(value, previous):
    return (TO_GAME @ value.to_matrix().to_3x3() @ TO_BLENDER).to_euler("XYZ", previous)


def packed_vector(value):
    return [round(float(v), 6) + 0 for v in value]


def channel(samples, tolerance, required=()):
    """Keep contact and cut keys, reducing the remaining linear samples."""
    last = len(samples) - 1
    if not required and all(max(abs(x-y) for x, y in zip(samples[0], v)) <= tolerance for v in samples):
        return packed_vector(samples[0])
    keep = set(required) | {0, last}
    boundaries = sorted(keep)
    spans = list(zip(boundaries, boundaries[1:]))
    while spans:
        a, b = spans.pop()
        if b - a <= 1:
            continue
        start, end = Vector(samples[a]), Vector(samples[b])
        error, worst = max((max(map(abs, Vector(samples[i]) - start.lerp(end, (i-a)/(b-a)))), i)
                           for i in range(a+1, b))
        if error > tolerance:
            keep.add(worst)
            spans.extend(((a, worst), (worst, b)))
    return {timecode(t): packed_vector(samples[t]) for t in sorted(keep)}


def sample(scene):
    capture = {obj["runtime_bone"]: obj for obj in scene.objects if obj.get("export_pose")}
    tracks = {name: {"position": [], "rotation": []} for name in capture}
    tracks.update({name: {"position": []} for name in MARKERS})
    tracks["cg_flight_grip"]["rotation"] = []
    tracks["cg_camera"] = {"position": [], "rotation": []}
    tracks["cg_lens"] = {"position": []}
    earliest = Euler((0, 0, 0), "XYZ")
    previous = dict.fromkeys((*capture, "cg_camera"), earliest)
    # A Blender camera looks down its local -Z with +Y up. StageTrack looks
    # down +Z with the same up axis.
    camera_basis = Euler((0, math.pi, 0), "XYZ").to_matrix()
    for tick in range(END + 1):
        scene.frame_set(tick)
        for name, obj in capture.items():
            offset = TO_GAME @ obj.location - Vector(obj["bind_offset"])
            angles = rotation(obj.rotation_euler, previous[name])
            previous[name] = angles
            rx, ry, rz = obj["bind_euler_geckolib"]
            x, y, z = map(math.degrees, angles)
            tracks[name]["position"].append(position(offset))
            tracks[name]["rotation"].append((-x-rx, -y-ry, z-rz))
        for name in MARKERS:
            if name == "cg_flight_grip" and tick != 240:
                continue
            obj = scene.objects["RoyalGrip" if name == "cg_flight_grip" else name]
            matrix = obj.matrix_world
            tracks[name]["position"].append(position(TO_GAME @ matrix.translation))
            if name == "cg_flight_grip":
                angles = rotation(matrix.to_quaternion(), earliest)
                x, y, z = map(math.degrees, angles)
                tracks[name]["rotation"].append((-x, -y, z))
        camera = scene.camera
        camera_matrix = TO_GAME @ camera.rotation_euler.to_matrix() @ camera_basis
        angles = camera_matrix.to_euler("XYZ", previous["cg_camera"])
        previous["cg_camera"] = angles
        x, y, z = map(math.degrees, angles)
        tracks["cg_camera"]["position"].append(position(TO_GAME @ camera.location))
        tracks["cg_camera"]["rotation"].append((-x, -y, z))
        fov = math.degrees(2 * math.atan(camera.data.sensor_height / (2 * camera.data.lens)))
        # StageTrackEvaluator.lensFov reads the negative X scalar in degrees.
        tracks["cg_lens"]["position"].append((-fov, 0, 0))

    # Flight is sampled by the renderer at its hidden endpoint only. A single
    # socket pose also prevents the preview motion from becoming a second prop.
    for values in tracks["cg_flight_grip"].values():
        values *= END + 1
    contact = tracks["cg_scythe_contact"]["position"]
    if Vector(contact[290]).length > .001:
        raise ValueError("The 290t strike must reach K in the native project")
    contact[290] = (0, 0, 0)
    return tracks


def encode_clip(scene):
    if scene.render.fps != FPS or scene.frame_start != 0 or scene.frame_end != END:
        raise ValueError("Use the production court scene with frames 0–440 at 20 fps")
    data = sample(scene)
    bones = {}
    fixed = (0, 79, 80, 104, 118, 150, 182, 214, 238, 239, 240, 247, 248, 289, 290, 292, 350, 369)
    for name, tracks in data.items():
        for kind, samples in tracks.items():
            static_pose = all(max(abs(x-y) for x, y in zip(samples[0], v)) < .00002 for v in samples)
            is_camera = name in {"cg_camera", "cg_lens"}
            if not name.startswith("cg_") and static_pose and max(map(abs, samples[0])) < .00002:
                continue
            required = (*CUTS, *(t-1 for t in CUTS if t)) if is_camera else (fixed if not static_pose else ())
            bones.setdefault(name, {})[kind] = channel(samples, .003 if kind == "position" else .08, required)
    timeline = {}
    for tick in sorted(set(CUTS) | EVENTS.keys()):
        parts = ["cam_cut"] if tick in CUTS else []
        parts.extend("event:"+name for name in EVENTS.get(tick, ()))
        timeline[timecode(tick)] = "; ".join(parts) + ";"
    return {"animation_length": END / FPS, "timeline": timeline, "bones": bones}


def write_animation(clip):
    """Replace the intro span while keeping the preceding combat bytes intact."""
    source = ANIMATION.read_bytes()
    text = json.dumps(clip, ensure_ascii=False, indent=2)
    numbers = r"(-?[\d.]+(?:e[+-]?\d+)?)"
    vector = r"\[\s+" + r",\s+".join([numbers] * 3) + r"\s+\]"
    text = re.sub(vector, r"[\1, \2, \3]", text)
    entry = text.replace("\n", "\n    ").encode()
    # Confirm the source rather than relying on a format_version or a line offset.
    parsed = json.loads(source)
    if CLIP in parsed["animations"]:
        start = source.index(f'"{CLIP}"'.encode())
        opening = source.index(b"{", start)
        # Every generated field is ASCII, so the JSON decoder length is also a byte count.
        _, length = json.JSONDecoder().raw_decode(source[opening:].decode())
        result = source[:opening] + entry + source[opening+length:]
    else:
        end = source.rfind(b"}", 0, source.rfind(b"}"))
        head = source[:end].rstrip(b" \n\r\t")
        result = head + b',\n    "' + CLIP.encode() + b'": ' + entry + b"\n  " + source[end:]
    clean = json.loads(result)
    clean["animations"].pop(CLIP)
    parsed["animations"].pop(CLIP, None)
    if clean != parsed:
        raise ValueError("Intro export changed an existing combat clip")
    ANIMATION.write_bytes(result)


def write_stage():
    bones = [{"name": "cg_root", "pivot": [0, 0, 0]}]
    bones += [{"name": name, "parent": "cg_root", "pivot": [0, 0, 0]}
              for name in ("cg_camera", "cg_lens", *MARKERS)]
    geo = {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.agaitolos_stage", "texture_width": 1536,
                        "texture_height": 1024, "visible_bounds_width": 1,
                        "visible_bounds_height": 1, "visible_bounds_offset": [0, 0, 0]},
        "bones": bones,
    }]}
    STAGE.parent.mkdir(parents=True, exist_ok=True)
    STAGE.write_text(json.dumps(geo, indent=2) + "\n", encoding="utf-8")


def main():
    scene = bpy.context.scene
    frame = scene.frame_current
    try:
        clip = encode_clip(scene)
        write_animation(clip)
        write_stage()
    finally:
        scene.frame_set(frame)


if __name__ == "__main__":
    main()
