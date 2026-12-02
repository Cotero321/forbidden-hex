"""Prepare and exercise the isolated Batch A release world through vanilla client input.

Run alongside the task-local launch.py and control.py. Command-created items, structures
and positions are fixture inputs. Quotes and starts use the survival client's right click.
"""
import argparse
from contextlib import contextmanager
import json
import msvcrt
import re
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path.cwd()))
from control import EVIDENCE, click, focus, play, rcon, vk, window

CORE = "8 -60 8"
ORIGIN = "18 -60 18"
PEDESTALS = [(3, 0), (-3, 0), (0, 3), (0, -3), (2, 2), (-2, 2), (2, -2), (-2, -2)]
CHALK = [(x, z) for x in range(-1, 2) for z in range(-1, 2) if x or z]
CHALK += [(2, 0), (-2, 0), (0, 2), (0, -2)]
STABILIZERS = [
    (4, 4), (-4, 4), (4, -4), (-4, -4),
    (4, 0), (-4, 0), (0, 4), (0, -4),
    (4, 2), (-4, 2), (4, -2), (-4, -2),
    (2, 4), (-2, 4), (2, -4), (-2, -4),
]
MOD = "forbidden_hex:forbidden_hex_"
AIM_A = "tp RitualA 8.5 -60 10.0 180 36"
AIM_B = "tp RitualB 9.5 -60 10.5 148 29"
WITNESS = "@e[tag=batch_a_bystander,limit=1]"


@contextmanager
def exclusive_fixture_session():
    """Keep test drivers from changing the same scene and clients concurrently."""
    with Path(".ritual-fixture.lock").open("a+b") as lock:
        lock.seek(0)
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError as exc:
            raise RuntimeError("A ritual fixture is already using this runtime.") from exc
        try:
            yield
        finally:
            lock.seek(0)
            msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)


def position(dx, dz):
    return f"{8 + dx} -60 {8 + dz}"


def put(index, item):
    return f'data merge block {position(*PEDESTALS[index])} {{Offering:{{id:"minecraft:{item}",Count:1b}}}}'


def setup_return(with_fruit, execute=rcon):
    commands = [
        "gamerule doMobSpawning false",
        "gamerule sendCommandFeedback true",
        "time set 1000",
        "weather clear 3600t",
        f"setblock {CORE} air",
        f"setblock {CORE} {MOD}ritual_core",
    ]
    commands += [f"setblock {position(*offset)} {MOD}ritual_chalk_line[category=end]" for offset in CHALK]
    commands += [f"setblock {position(*offset)} {MOD}ritual_starsand_hourglass" for offset in STABILIZERS]
    commands += [f"setblock {position(*offset)} {MOD}ritual_pedestal" for offset in PEDESTALS]
    commands += [f"data remove block {position(*offset)} Offering" for offset in PEDESTALS]
    commands += [
        f'data merge block {CORE} {{Center:{{id:"minecraft:ender_eye",Count:1b}}}}',
        put(0, "ender_pearl"),
        f"data merge block {ORIGIN} {{SourceEnergyHalfUnits:300L}}",
        "spawnpoint RitualA 22 -60 8 0",
        "gamemode survival RitualA",
        "item replace entity RitualA hotbar.8 with air",
        f"item replace entity RitualA hotbar.7 with {MOD}forbidden_codex",
        AIM_A,
    ]
    if with_fruit:
        commands += [put(1, "chorus_fruit"), put(2, "chorus_fruit")]
    execute(commands)
    time.sleep(2)
    execute([f"execute if block {CORE} {MOD}ritual_core[formed=true,category=end]", f"data get block {ORIGIN}"])


def capture(label, name):
    play(label, [f"raw:{name}"])


def arm(phase):
    rcon(["forceload add 8 8", "setworldspawn 8 -60 8", "spawnpoint RitualA 22 -60 8 0"])
    setup_return(False)
    start = time.monotonic()
    capture("client-a", f"{phase}-before-click")
    play("client-a", ["key:9", "click:right"])
    run = None
    while time.monotonic() - start < 20:
        run = rcon([f"data get block {CORE} Run"])[0]
        if "Stage: 1" in run and "no_offering" in run:
            break
        time.sleep(1)
    is_old = phase == "legacy"
    if not run or "Stage: 1" not in run or "no_offering" not in run:
        raise AssertionError(run)
    if ("BillingVersion" in run) == is_old:
        raise AssertionError(f"Incorrect ledger version: {run}")
    if "Succeeds: 1b" not in run:
        raise AssertionError(f"Fixture requires a genuine successful roll: {run}")
    capture("client-a", f"{phase}-held")
    rcon([f"data get block {CORE}", f"data get block {ORIGIN}", "save-all flush", "stop"])


def snapshots():
    return rcon([
        f"data get block {CORE}",
        f"data get block {ORIGIN} SourceEnergyHalfUnits",
        "data get entity RitualA Pos",
        "data get entity RitualB Pos",
        f"data get entity {WITNESS} Pos",
    ])


def get_pos(response):
    return tuple(float(x) for x in re.search(r"\[([\d., d-]+)\]", response).group(1).replace("d", "").split(","))


def observe_restart(phase):
    before = rcon([f"data get block {CORE}", f"data get block {ORIGIN}", "list"])
    time.sleep(3)
    after = rcon([f"data get block {CORE}", f"data get block {ORIGIN}", "list"])
    (EVIDENCE / f"{phase}-after-reopen.json").write_text(json.dumps({"initial": before, "after_3s": after}, indent=2))
    print(f"{phase} ledger survived offline restart: {'Run:' in after[0]}", flush=True)


def candidate_return(distance):
    run_name = "return" if distance == 129 else f"return-{distance}"
    x = 8 + distance
    setup_return(True)
    rcon([
        "gamemode survival RitualB",
        AIM_B,
        f"item replace entity RitualB hotbar.7 with {MOD}forbidden_codex",
        f"kill {WITNESS}",
        'summon minecraft:cow 12.5 -60 10.5 {NoAI:1b,PersistenceRequired:1b,Tags:["batch_a_bystander"]}',
        "forceload add 135 8 137 8",
    ])
    if distance == 129:
        for preview_distance in (127, 128, 129):
            rcon([f"spawnpoint RitualA {8 + preview_distance} -60 8 0", AIM_A])
            capture("client-a", f"return-{preview_distance}-aim")
            play("client-a", ["key:8", "click:right", f"raw:return-{preview_distance}-en"])
    rcon([f"spawnpoint RitualA {x} -60 8 0", f"spawnpoint RitualB {x} -60 8 0",
          "tp RitualA 18 -60 13", AIM_A.replace("RitualA", "RitualB")])
    capture("client-b", f"{run_name}-zh-aim")
    play("client-b", ["key:8", "click:right", f"raw:{run_name}-preview-zh"])
    rcon([AIM_B, AIM_A])
    before = snapshots()
    capture("client-a", f"{run_name}-survival-aim")
    play("client-a", ["key:9", "click:right", f"raw:{run_name}-start-en"])
    start = rcon([f"data get block {CORE} Run"])[0]
    multiplier = 2 if distance == 129 else 1
    assert all(fragment in start for fragment in (
        "ender_return_to_respawn", f"Multiplier: {multiplier}",
        f"Rates: [I; {2 * multiplier}, {3 * multiplier}]",
    )), start
    deadline = time.monotonic() + 38
    while time.monotonic() < deadline:
        time.sleep(1)
        current = rcon([f"data get block {CORE}", "data get entity RitualA Pos"])
        if "Run:" not in current[0]:
            break
    after = snapshots()
    capture("client-a", f"{run_name}-initiator-landed")
    capture("client-b", f"{run_name}-bystander-original")
    (EVIDENCE / f"release-{run_name}-positions.json").write_text(json.dumps({
        "before": before, "start": start, "after": after,
    }, indent=2))
    landed = get_pos(after[2])
    assert (landed[0], landed[2]) == (x + .5, 8.5) and -60.0 <= landed[1] <= -59.9, after
    assert get_pos(before[3]) == get_pos(after[3]), after
    assert get_pos(before[4]) == get_pos(after[4]), after
    assert "Center:" not in after[0] and "Run:" not in after[0], after


def candidate_recall():
    setup_return(True)
    target = "@e[tag=batch_a_recall_target,limit=1]"
    rcon(["kill @e[tag=batch_a_recall_target]", "forceload add -5001 8", "tp RitualB 17.5 -60 13.5"])
    time.sleep(1.4)
    rcon([
        'summon minecraft:cow 8.5 -60 12.5 {NoAI:1b,PersistenceRequired:1b,Tags:["batch_a_recall_target"]}',
        f"item replace entity RitualA hotbar.6 with {MOD}life_pact",
        "tp RitualA 8.5 -60 14.4 180 22",
    ])
    capture("client-a", "recall-bind-aim")
    play("client-a", ["key:7", "click:right", "raw:recall-bound-cow"])
    bound = rcon(["data get entity RitualA Inventory[{Slot:6b}].tag.LifePact", f"data get entity {target} UUID"])
    if "Target:" not in bound[0]:
        raise AssertionError(bound)
    target_id = bound[1].split("data: ")[-1].strip()
    if target_id not in bound[0]:
        raise AssertionError(bound)
    pact_pos = position(*PEDESTALS[0])
    rcon([
        f"data modify block {pact_pos} Offering set from entity RitualA Inventory[{{Slot:6b}}]",
        "item replace entity RitualA hotbar.6 with air",
        put(4, "ender_pearl"),
        put(5, "ender_pearl"),
        f"tp {target} -5000.5 -60 8.5",
        AIM_A,
    ])
    before = rcon([
        f"data get entity {target} Pos",
        f"data get entity {WITNESS} Pos",
        f"data get block {pact_pos} Offering",
        f"data get block {ORIGIN} SourceEnergyHalfUnits",
    ])
    capture("client-a", "recall-far-aim")
    play("client-a", ["key:8", "click:right", "raw:recall-far-preview-en", "key:9", "click:right"])
    start = rcon([f"data get block {CORE} Run"])[0]
    if not all(fragment in start for fragment in ("ender_recall_bound", "Multiplier: 2", "Rates: [I; 4, 6]")):
        raise AssertionError(start)
    deadline = time.monotonic() + 32
    while time.monotonic() < deadline:
        time.sleep(1)
        current = rcon([f"data get block {CORE}"])[0]
        if "Run:" not in current:
            break
    after = rcon([
        f"data get entity {target} Pos",
        f"data get entity {WITNESS} Pos",
        f"data get block {pact_pos} Offering",
        f"data get block {ORIGIN} SourceEnergyHalfUnits",
        f"data get block {CORE}",
    ])
    capture("client-a", "recall-far-settled-en")
    (EVIDENCE / "release-recall-positions.json").write_text(json.dumps({
        "bound": bound, "before": before, "start": start, "after": after,
    }, indent=2))
    x, y, z = get_pos(after[0])
    assert y == -60.0 and (x - 8.5) ** 2 + (z - 8.5) ** 2 <= 18, after
    assert get_pos(before[1]) == get_pos(after[1]), after
    assert before[2] == after[2], after
    assert "Center:" not in after[4] and "Run:" not in after[4], after


def dead_target():
    target = "@e[tag=batch_a_recall_target,limit=1]"
    rcon([
        "kill @e[tag=batch_a_recall_target]",
        f'data merge block {CORE} {{Center:{{id:"minecraft:ender_eye",Count:1b}}}}',
        put(4, "ender_pearl"),
        put(5, "ender_pearl"),
        AIM_A,
    ])
    deadline = time.monotonic() + 6
    while True:
        gone = rcon([f"data get entity {target} UUID"])[0]
        if "No entity was found" in gone or time.monotonic() >= deadline:
            break
        time.sleep(.3)
    assert "No entity was found" in gone, gone
    capture("client-a", "pact-death-aim")
    play("client-a", ["key:8", "click:right", "raw:pact-death-en"])
    state = rcon([f"data get block {CORE}", f"data get block {position(*PEDESTALS[0])} Offering"])
    assert "Run:" not in state[0] and "Center:" in state[0] and "LifePact" in state[1], state

def grant(label, player):
    rcon([
        f"op {player}",
        f"item replace entity {player} hotbar.5 with {MOD}knowledge_test",
        f"tp {player} 16.5 -60 13.5 180 -25",
    ])
    capture(label, f"fixture-knowledge-aim-{player}")
    play(label, ["key:6", "click:right", f"raw:fixture-knowledge-granted-{player}"])
    rcon([f"item replace entity {player} hotbar.5 with air", f"deop {player}", f"gamemode survival {player}"])


def chinese_quote():
    setup_return(True)
    rcon([
        "spawnpoint RitualB 137 -60 8 0",
        "tp RitualA 18 -60 13",
        "tp RitualB 8.5 -60 10.0 180 36",
        f"item replace entity RitualB hotbar.7 with {MOD}forbidden_codex",
    ])
    capture("client-b", "return-zh-quoted-aim")
    play("client-b", ["key:8", "click:right", "raw:return-zh-quoted"])


def candidate_consent():
    rcon([
        "tp RitualA 16.5 -60 10.5 180 0",
        "tp RitualB 16.5 -60 8.5 0 0",
        "time set 6000",
        "execute as RitualA run akaishi sanity set san 100",
        "execute as RitualB run akaishi sanity set san 100",
        "kill @e[type=forbidden_hex:shadow]",
    ])
    time.sleep(1)
    rcon([
        f"item replace entity RitualA hotbar.6 with {MOD}life_pact",
        "item replace entity RitualB hotbar.8 with air",
    ])
    capture("client-b", "consent-no-request-aim")
    play("client-b", ["key:9", "click:right"])
    pending = rcon(["data get entity RitualA Inventory[{Slot:6b}]"])[0]
    assert "LifePact" not in pending, pending
    capture("client-a", "consent-request-aim")
    play("client-a", ["key:7", "click:right", "raw:consent-requested-en"])
    capture("client-b", "consent-offer-zh")
    hwnd, _ = window("client-b")
    focus(hwnd)
    vk("shift", True)
    try:
        time.sleep(.35)
        click("right")
    finally:
        vk("shift", False)
    capture("client-b", "consent-rejected-zh")
    refused = rcon(["data get entity RitualA Inventory[{Slot:6b}]"])[0]
    assert "LifePact" not in refused, refused
    capture("client-a", "consent-retry-aim")
    play("client-a", ["key:7", "click:right", "raw:consent-requested-again-en"])
    capture("client-b", "consent-accept-aim")
    play("client-b", ["key:9", "click:right", "raw:consent-accepted-zh"])
    bound = rcon(["data get entity RitualA Inventory[{Slot:6b}].tag.LifePact", "data get entity RitualB UUID"])
    assert "Type: \"minecraft:player\"" in bound[0] and bound[1].split("data: ")[-1].strip() in bound[0], bound


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=("arm-legacy", "reopen-legacy", "return", "recall", "consent", "death", "grant", "grant-b", "quote-zh", "arm-current", "reopen-current"))
    parser.add_argument("--distance", type=int, choices=(127, 128, 129), default=129)
    args = parser.parse_args()
    phase = args.phase
    with exclusive_fixture_session():
        if phase.startswith("arm-"):
            arm(phase.removeprefix("arm-"))
        elif phase.startswith("reopen-"):
            observe_restart(phase.removeprefix("reopen-"))
        elif phase == "return":
            candidate_return(args.distance)
        elif phase == "recall":
            candidate_recall()
        elif phase == "consent":
            candidate_consent()
        elif phase == "grant":
            grant("client-a", "RitualA")
        elif phase == "grant-b":
            grant("client-b", "RitualB")
        elif phase == "quote-zh":
            chinese_quote()
        elif phase == "death":
            dead_target()
