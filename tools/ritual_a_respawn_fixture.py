"""Exercise real bed and charged anchor destinations in an isolated survival session."""
import argparse
import json
import re
import time

from ritual_a_acceptance_fixture import (
    AIM_A, CORE, EVIDENCE, MOD, ORIGIN, capture, exclusive_fixture_session, get_pos, play, rcon, setup_return,
)

NETHER = "minecraft:the_nether"


def nether_fixture(commands):
    return rcon([
        f"execute in {NETHER} run {command.replace(' -60 ', ' 132 ')}"
        if command.startswith(("setblock ", "data ", "tp ", "execute if block "))
        else command
        for command in commands
        if not command.startswith(("weather ", "time ", "spawnpoint "))
    ])


def respawn_record(expected_x, expected_dimension):
    state = rcon([f"data get entity RitualA {key}" for key in ("SpawnX", "SpawnDimension", "SpawnForced")])
    assert state[0].strip().endswith(f": {expected_x}"), state
    assert expected_dimension in state[1], state
    assert state[2].strip().endswith(": 0b") or "no elements" in state[2].lower(), state
    return state


def wait_for_return(phase, execute, aim, source_x, source_z, expected_y, checks=()):
    rcon([aim])
    capture("client-a", f"{phase}-core-aim")
    before = execute([f"data get block {ORIGIN}", *checks])
    before_observer = rcon(["data get entity RitualB Pos"])[0]
    play("client-a", ["key:8", "click:right", f"raw:{phase}-preview", "key:9", "click:right"])
    run = execute([f"data get block {CORE} Run"])[0]
    assert "ender_return_to_respawn" in run and "Multiplier: 1" in run, run
    quoted = tuple(float(re.search(rf"\bPrice{axis}: ([\d.-]+)d", run)[1]) for axis in "XYZ")
    assert abs(quoted[0] - source_x) <= 2.5 and abs(quoted[2] - source_z) <= 2.5, quoted
    deadline = time.monotonic() + 36
    while time.monotonic() < deadline:
        time.sleep(.8)
        core = execute([f"data get block {CORE}"])[0]
        if "Run:" not in core:
            break
    after = execute([f"data get block {ORIGIN}", *checks])
    positions = rcon(["data get entity RitualA Pos", "data get entity RitualB Pos", "data get entity RitualA Dimension"])
    capture("client-a", f"{phase}-landed")
    (EVIDENCE / f"{phase}-result.json").write_text(json.dumps({
        "before": before, "run": run, "end_core": core, "after": after,
        "observer_before": before_observer, "positions_after": positions,
    }, indent=2), encoding="utf-8")
    landed = get_pos(positions[0])
    assert abs(landed[0] - quoted[0]) <= .01 and abs(landed[2] - quoted[2]) <= .01, (landed, quoted)
    assert expected_y <= landed[1] <= expected_y + .1, landed
    assert "Run:" not in core and "Center:" not in core, core
    assert get_pos(before_observer) == get_pos(positions[1]), positions
    assert all("Test passed" in result or "Test succeeded" in result for result in before[1:] + after[1:]), (before, after)


def bed():
    setup_return(True)
    rcon([
        "forceload add 21 7 23 9",
        "setblock 22 -60 7 minecraft:red_bed[facing=north,part=head]",
        "setblock 22 -60 8 minecraft:red_bed[facing=north,part=foot]",
        "tp RitualA 22.5 -60 10.5 180 29",
    ])
    capture("client-a", "bed-aim")
    play("client-a", ["key:9", "click:right", "raw:bed-respawn-set"])
    respawn_record(22, "minecraft:overworld")
    wait_for_return("bed", rcon, AIM_A, 22.5, 7.5, -60)


def anchor():
    setup_return(True)
    rcon([f"execute in {NETHER} run forceload add 0 0 34 32"])
    time.sleep(2)
    rcon([
        f"execute in {NETHER} run fill 0 131 0 34 131 32 minecraft:stone",
        f"execute in {NETHER} run fill 18 132 18 20 132 19 {MOD}source_altar",
    ])
    setup_return(True, nether_fixture)
    spawn_before = rcon(["data get entity RitualA SpawnDimension"])[0]
    assert "minecraft:overworld" in spawn_before, spawn_before
    rcon([
        f"execute in {NETHER} run setblock 22 132 8 minecraft:respawn_anchor[charges=2]",
        f"execute in {NETHER} run tp RitualA 22.5 132 10.5 180 27",
    ])
    capture("client-a", "anchor-aim")
    play("client-a", ["key:9", "click:right", "raw:anchor-respawn-set"])
    respawn_record(22, NETHER)
    rcon([AIM_A])
    capture("client-a", "anchor-cross-dimension-aim")
    play("client-a", ["key:8", "click:right", "raw:anchor-cross-dimension-preview", "key:9", "click:right"])
    refusal = rcon([f"data get block {CORE}", f"data get block {ORIGIN} SourceEnergyHalfUnits", "data get entity RitualA Dimension"])
    (EVIDENCE / "anchor-cross-dimension-state.json").write_text(json.dumps(refusal, indent=2), encoding="utf-8")
    assert "Center:" in refusal[0] and "Run:" not in refusal[0] and "300L" in refusal[1] and "minecraft:overworld" in refusal[2], refusal
    wait_for_return(
        "anchor", nether_fixture, f"execute in {NETHER} run tp RitualA 8.5 132 10.0 180 36",
        22.5, 8.5, 132,
        ("execute if block 22 -60 8 minecraft:respawn_anchor[charges=2]",),
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=("bed", "anchor"))
    phase = parser.parse_args().phase
    with exclusive_fixture_session():
        {"bed": bed, "anchor": anchor}[phase]()
