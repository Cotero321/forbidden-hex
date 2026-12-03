"""Verify an integration seal and optionally compare the three actual mods directories."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def unique(keys):
    obj = {}
    for key, value in keys:
        if key in obj:
            raise ValueError(f"Duplicate JSON key: {key}")
        obj[key] = value
    return obj


def verify(directory, expected):
    actual = {p.name: sha256(p) for p in sorted(directory.glob("*.jar"))}
    if any(actual.get(name) != digest for name, digest in expected.items()):
        raise ValueError(f"Hash mismatch in {directory}: {actual}")
    return actual


def scan(candidate, second_wave):
    standard = ("ender_follow_bond", "ender_swap", "ender_mutation_feather")
    infernal = ("red_drain_life", "red_infernal_empower", "red_bound_equal_wound",
                "red_withering_curse", "red_life_to_source")
    with ZipFile(candidate) as archive:
        names = archive.namelist()
        if archive.testzip() is not None or len(names) != len(set(names)):
            raise ValueError("Invalid CRC or duplicate ZIP member in release candidate")
        lang = {
            tag: json.loads(archive.read(f"assets/forbidden_hex/lang/{tag}.json"), object_pairs_hook=unique)
            for tag in ("en_us", "zh_cn")
        }
        import re
        format_param = re.compile(r"%(?:([1-9]\d*)\$)?([sd])")
        checks = {}
        for key in lang["en_us"]:
            if not (key.startswith("ritual.forbidden_hex.") or key.startswith("codex.forbidden_hex.")):
                continue
            if key not in lang["zh_cn"]:
                # The full localization inventory is tracked separately from this diff.
                continue
            def parameters(value):
                matches = format_param.findall(value.replace("%%", ""))
                return sorted((int(index) if index else pos, kind)
                              for pos, (index, kind) in enumerate(matches, start=1))
            left = parameters(lang["en_us"][key])
            right = parameters(lang["zh_cn"][key])
            if left != right:
                raise ValueError(f"Parameter mismatch for {key}: {left} / {right}")
            checks[key] = left
        definitions = {}
        for rite in standard + (infernal if second_wave else ()):
            definition = json.loads(archive.read(f"data/forbidden_hex/rituals/{rite}.json"), object_pairs_hook=unique)
            definitions[rite] = {"unlock": definition["unlock_key"], "stages": definition["stages"],
                                 "outcomes": definition["outcomes"]}
        if second_wave and definitions["red_life_to_source"]["unlock"] != "forbidden_hex:codex/red_life_to_source":
            raise ValueError("Conversion does not use the independent knowledge lock")
        return {"zip_members": len(names), "matched_language_keys": len(checks), "rituals": definitions}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("seal", type=Path)
    parser.add_argument("--wave-two", action="store_true")
    parser.add_argument("--installation", type=Path, action="append", default=[])
    args = parser.parse_args()
    expected = {entry["name"]: entry["sha256"].lower()
                for entry in json.loads((args.seal / "sha256.json").read_text(encoding="utf-8-sig"))}
    if len(expected) != 4:
        raise ValueError("Expected the product JAR and three required mod dependencies")
    sealed = verify(args.seal / "mods", expected)
    assert sealed == expected
    product = args.seal / "mods" / "forbidden-hex-1.0.0.jar"
    result = {"sealed": sealed, "checks": scan(product, args.wave_two),
              "installed": {str(folder): verify(folder, expected) for folder in args.installation}}
    print(json.dumps(result, indent=2, ensure_ascii=True))


if __name__ == "__main__":
    main()
