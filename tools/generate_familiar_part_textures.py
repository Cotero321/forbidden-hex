"""Generate the six familiar parts/shading atlases from the runtime geo + base PNG.

Run with Python 3.10+ and Pillow. --check verifies saved pixels without writing.
Only *_parts.png and *_shading.png in the familiar texture directory are outputs.
"""
import argparse
import hashlib
import json
from collections import Counter
from io import BytesIO
from pathlib import Path

from PIL import Image


ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/forbidden_hex"
TEXTURES = ASSETS / "textures/entity/familiar"
EYES, HEAD, BODY, LIMBS, TRIM = range(1, 6)

# Authored against individual cuboids in the runtime geo. Several static limbs
# travel on the torso bone. The wolf's second body cube is the shoulder ruff.
BODY_CUBES = {
    "wolf": (BODY, BODY),
    "cat": (BODY,),
    "bat": (BODY,),
    "frog": (BODY,) + (LIMBS,) * 8,
    "parrot": (BODY, LIMBS, LIMBS),
    "dragon": (BODY,) + (LIMBS,) * 4,
}
LIMB_BONES = {"front_l", "front_r", "hind_l", "hind_r", "wing_l", "wing_r",
              "wingtip_l", "wingtip_r", "tail", "tail_tip"}

# Only these faces of these head cubes carry the eyes. In particular, parrot
# beak tips have the same RGB as the pupils and the cheeks are plumage.
EYE_FACES = {
    "wolf": {(0, "north")}, "cat": {(0, "north")}, "bat": {(0, "north")},
    "frog": {(1, "north"), (2, "north")},
    "parrot": {(0, "east"), (0, "west")}, "dragon": {(0, "east"), (0, "west")},
}
# RGB from base -> material multiplier. Bat and parrot have just one dark
# texel per eye, so a single subdued material tone carries the entire eye.
EYE_INKS = {
    "wolf": {"d8ad65": 245, "272822": 47},
    "cat": {"a2c781": 240, "283228": 52},
    "bat": {"221c19": 122},
    "frog": {"795936": 214, "30252a": 62},
    "parrot": {"23292d": 109},
    "dragon": {"d9ae5a": 248, "282c27": 49},
}

# Luma of light coat and palest anatomical markings. Keep pale fur, muzzle,
# throat and horns above the coat, and leave room below it for dark linework.
LIGHT_STOPS = {
    "wolf": (202, 213), "cat": (178, 221), "bat": (142, 165),
    "frog": (123, 172), "parrot": (178, 218), "dragon": (119, 191),
}


def surface_part(bone, cube_index, species):
    if bone == "body":
        return BODY_CUBES[species][cube_index]
    if bone in LIMB_BONES:
        return LIMBS
    return {"head": HEAD, "neck": BODY, "material_inlay": TRIM}[bone]


def surface_shade(rgb, species, part):
    r, g, b = rgb
    luma = (299*r + 587*g + 114*b + 500) // 1000
    if part == TRIM:
        return luma
    coat, pale = LIGHT_STOPS[species]
    if luma <= coat:
        return (luma * 216 + coat // 2) // coat
    return min(255, 216 + ((luma - coat) * 35 + (pale - coat) // 2) // (pale - coat))


def make_atlases(species, geometry, base):
    size = base.size
    desc = geometry["description"]
    if size != (desc["texture_width"], desc["texture_height"]):
        raise ValueError(f"{species}: UV units must be base texels")
    mask = Image.new("RGBA", size)
    shading = Image.new("RGBA", size)
    owners = set()
    for bone in geometry["bones"]:
        name = bone["name"]
        cubes = bone.get("cubes", [])
        if name == "body" and len(cubes) != len(BODY_CUBES[species]):
            raise ValueError(f"{species}: inspect changed body cube layout")
        for index, cube in enumerate(cubes):
            part = surface_part(name, index, species)
            for side, face in cube["uv"].items():
                u, v = face["uv"]
                w, h = face["uv_size"]
                left, right = sorted((u, u + w))
                top, bottom = sorted((v, v + h))
                if not (0 < left < right < size[0] and 0 < top < bottom < size[1]):
                    raise ValueError(f"{species}/{name}/{index}/{side}: UV or gutter outside atlas")
                eye_inks = {}
                if name == "head" and (index, side) in EYE_FACES[species]:
                    eye_inks = EYE_INKS[species]
                # Original atlas has one extruded texel on every side and corner.
                # Assign the gutter to its own clamped face sample, including cutouts.
                for y in range(top - 1, bottom + 1):
                    for x in range(left - 1, right + 1):
                        pos = (x, y)
                        if pos in owners:
                            raise ValueError(f"{species}: overlapping UV/gutter at {pos}")
                        owners.add(pos)
                        nearest = (min(max(x, left), right - 1), min(max(y, top), bottom - 1))
                        pixel = base.getpixel(pos)
                        if pixel != base.getpixel(nearest):
                            raise ValueError(f"{species}: gutter differs from face at {pos}")
                        r, g, b, alpha = pixel
                        if alpha == 0:
                            continue
                        eye_shade = eye_inks.get(bytes((r, g, b)).hex())
                        if eye_shade is None:
                            region, gray = part, surface_shade((r, g, b), species, part)
                        else:
                            region, gray = EYES, eye_shade
                        mask.putpixel(pos, (region, 0, 0, alpha))
                        shading.putpixel(pos, (gray, gray, gray, alpha))

    counts = Counter()
    for y in range(size[1]):
        for x in range(size[0]):
            part, g, b, alpha = mask.getpixel((x, y))
            sr, sg, sb, sa = shading.getpixel((x, y))
            if not (alpha == sa == base.getpixel((x, y))[3] and sr == sg == sb and g == b == 0):
                raise ValueError(f"{species}: alpha or channels differ at {(x, y)}")
            if (alpha == 0 and part != 0) or (alpha and not EYES <= part <= TRIM):
                raise ValueError(f"{species}: invalid region {part} at {(x, y)}")
            if alpha:
                counts[part] += 1
    if set(counts) != set(range(EYES, TRIM + 1)):
        raise ValueError(f"{species}: missing region in {counts}")
    return mask, shading, counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="check the saved PNGs without writing")
    args = parser.parse_args()
    candidates = {}
    inputs = {}
    for species in BODY_CUBES:
        geo_path = ASSETS / f"geo/entity/familiar_{species}.geo.json"
        base_path = TEXTURES / f"{species}_base.png"
        for path in (geo_path, base_path):
            inputs[path] = path.read_bytes()
        geometry, = json.loads(inputs[geo_path])["minecraft:geometry"]
        with Image.open(BytesIO(inputs[base_path])) as image:
            base = image.convert("RGBA")
        mask, shading, counts = make_atlases(species, geometry, base)
        for kind, image in (("parts", mask), ("shading", shading)):
            candidates[TEXTURES / f"{species}_{kind}.png"] = image
        print(species, "eyes/head/body/limbs/trim", *(counts[n] for n in range(1, 6)),
              "geo/base SHA256", *(hashlib.sha256(inputs[p]).hexdigest() for p in (geo_path, base_path)))

    if any(path.read_bytes() != data for path, data in inputs.items()):
        raise RuntimeError("Geo or base changed during generation")
    for path, image in candidates.items():
        if not args.check:
            image.save(path, format="PNG")
        with Image.open(path) as saved:
            if saved.mode != "RGBA" or saved.size != image.size or saved.tobytes() != image.tobytes():
                raise ValueError(f"{path}: saved RGBA differs from generated pixels")
        print(path.name, hashlib.sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
