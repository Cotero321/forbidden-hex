"""Check a stopped Batch A fixture after installing the resume candidate."""
import argparse
import json
import re
import time

from ritual_a_acceptance_fixture import (
    CORE, EVIDENCE, MOD, ORIGIN, capture, exclusive_fixture_session, get_pos, position, put, rcon,
)

COW = "@e[tag=ritual_resume_control,limit=1]"


def read_run():
    result = rcon([f"data get block {CORE} Run"])[0].strip()
    assert "ender_return_to_respawn" in result, result
    return result


def unchanged_offline(phase, seconds):
    first = read_run()
    online = rcon(["list"])[0]
    assert "RitualA" not in online, online
    if seconds >= 60:
        assert "RitualB" in online, online
    start = time.monotonic()
    time.sleep(seconds)
    last = read_run()
    final_online = rcon(["list"])[0]
    assert "RitualA" not in final_online, final_online
    assert first == last, (first, last)
    assert all(x in last for x in ("Stage: 1", "Second: 0", "StageFed: 0b", "Succeeds: 1b", "no_offering: 2")), last
    assert ("BillingVersion" in last) == (phase == "current"), last
    suffix = "observer-online" if seconds >= 60 else "no-initiator"
    (EVIDENCE / f"{phase}-{suffix}.json").write_text(json.dumps({
        "elapsed_s": time.monotonic() - start,
        "first": first,
        "last": last,
        "online": online,
        "final_online": final_online,
    }, indent=2), encoding="utf-8")


def snapshot(include_witnesses):
    return rcon([
        f"data get block {CORE}",
        f"data get block {ORIGIN}",
        "data get entity RitualA Pos",
        "data get entity RitualB Pos",
        f"data get entity {COW} Pos",
        f"data get block {position(-3, 0)} Offering",
        f"data get block {position(0, 3)} Offering",
        f"data get block {position(3, 0)} Offering",
        "time query gametime",
    ]) if include_witnesses else rcon([f"data get block {CORE}", f"data get block {ORIGIN}"])


def resume(phase):
    rcon([
        "gamemode survival RitualA",
        "gamemode survival RitualB",
        "tp RitualB 10.5 -60 10.5 128 28",
        f"kill {COW}",
        'summon minecraft:cow 12.5 -60 10.5 {NoAI:1b,PersistenceRequired:1b,Tags:["ritual_resume_control"]}',
        f"item replace entity RitualA hotbar.7 with {MOD}forbidden_codex",
    ])
    time.sleep(1.5)
    pre = read_run()
    for field in ("Stage: 1", "Second: 0", "StageFed: 0b", "Succeeds: 1b",
                  "Rates: [I; 2, 3]", "Durations: [I; 10, 15]", "PaidHalfUnits: 40L"):
        assert field in pre, (field, pre)
    before = snapshot(True)
    assert all("Found no elements matching Offering" in slot for slot in before[5:8]), before
    capture("client-a", f"{phase}-before-resume")
    rcon([put(1, "chorus_fruit"), put(2, "chorus_fruit")])
    samples = []
    deadline = time.monotonic() + 28
    while time.monotonic() < deadline:
        time.sleep(.62)
        row = snapshot(False)
        samples.append(row)
        if "Run:" not in row[0]:
            break
    after = snapshot(True)
    capture("client-a", f"{phase}-after-resume-a")
    capture("client-b", f"{phase}-after-resume-b")
    (EVIDENCE / f"{phase}-resume-positions.json").write_text(json.dumps({
        "migrated_or_resumed": pre, "before": before, "during": samples, "after": after,
    }, indent=2), encoding="utf-8")
    assert "Run:" not in after[0] and "Center:" not in after[0], after
    assert all("Found no elements matching Offering" in slot for slot in after[5:8]), after
    x, y, z = get_pos(after[2])
    assert (x, z) == (22.5, 8.5) and -60 <= y <= -59.9, after
    assert get_pos(before[3]) == get_pos(after[3]), after
    assert get_pos(before[4]) == get_pos(after[4]), after
    paid = [int(m[1]) for row in samples if (m := re.search(r"PaidHalfUnits: (\d+)L", row[0]))]
    assert paid and max(paid) >= 118 and all(p in range(40, 130, 6) for p in paid), paid


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=("legacy", "current"))
    parser.add_argument("--offline-seconds", type=int)
    args = parser.parse_args()
    with exclusive_fixture_session():
        if args.offline_seconds is None:
            resume(args.phase)
        else:
            unchanged_offline(args.phase, args.offline_seconds)
