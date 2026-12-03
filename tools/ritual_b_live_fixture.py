"""Drive the sealed release through real Forge client windows on the test-only server."""
import argparse
import json
import math
import time

from ritual_a_acceptance_fixture import (
    AIM_A, CORE, EVIDENCE, MOD, ORIGIN, candidate_consent, capture, exclusive_fixture_session,
    get_pos, grant, position, put, setup_return,
)
from control import click, focus, play, rcon, vk, window


def record(name, **rows):
    (EVIDENCE / f"{name}.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")


def pact_tag():
    value = rcon(["data get entity RitualA Inventory[{Slot:6b}].tag"])[0]
    _, sep, tag = value.partition(" has the following entity data: ")
    if not sep or "LifePact:" not in tag or not tag.strip().startswith("{"):
        raise AssertionError(value)
    return tag.strip()


def setup(center, offering, tag, count=4):
    setup_return(False)
    responses = rcon([
        f'data merge block {CORE} {{Center:{{id:"minecraft:{center}",Count:1b}}}}',
        f'data merge block {position(3, 0)} {{Offering:{{id:"{MOD}life_pact",Count:1b,tag:{tag}}}}}',
        *[put(index, offering) for index in range(1, count + 1)],
        AIM_A,
        "gamemode survival RitualB",
        "time set 6000",
    ])
    if any("is not loaded" in value for value in responses):
        raise AssertionError(responses)
    time.sleep(2)


def snapshot():
    return rcon([
        f"data get block {CORE}",
        f"data get block {ORIGIN} SourceEnergyHalfUnits",
        "data get entity RitualA Pos",
        "data get entity RitualB Pos",
        f"data get block {position(3, 0)} Offering",
    ])


def number(row):
    return int(row.strip().split()[-1].removesuffix("L"))


def nearby(a, b):
    return math.dist(get_pos(a), get_pos(b)) < 0.08


def swap_once(reject, attempt):
    label = f"swap-reject-{attempt}" if reject else f"swap-allow-{attempt}"
    tag = pact_tag()
    setup("ender_eye", "ender_pearl", tag)
    rcon(["tp RitualB 13.5 -60 18.5 0 0"])
    time.sleep(0.5)
    before = snapshot()
    capture("client-a", f"{label}-aim")
    play("client-a", ["key:8", "click:right", f"raw:{label}-preview-en"])
    play("client-a", ["key:9", "click:right"])
    initial = snapshot()
    capture("client-a", f"{label}-start-a")
    capture("client-b", f"{label}-start-b")
    samples = []
    until = time.monotonic() + (4 if reject else 16)
    while time.monotonic() < until:
        sample = snapshot()
        samples.append(sample)
        if not reject and nearby(before[2], sample[3]) and nearby(before[3], sample[2]):
            break
        time.sleep(0.45)
    after = snapshot()
    capture("client-a", f"{label}-settle-a")
    capture("client-b", f"{label}-settle-b")
    record(f"swap-reject-{attempt}" if reject else f"swap-allow-{attempt}", before=before, start=initial,
           samples=samples, after=after)
    if reject:
        assert nearby(before[2], after[2]) and nearby(before[3], after[3]), after
        assert number(before[1]) == number(after[1]) and "Center:" in after[0] and "Run:" not in after[0], after
        assert before[4] == after[4] and all("Run:" not in sample[0] for sample in samples), samples
    else:
        assert "Run:" in initial[0], ("The real click did not start an eligible swap", initial)
        if "Succeeds: 0b" in initial[0]:
            assert nearby(before[2], after[2]) and nearby(before[3], after[3]), after
            assert "Center:" in after[0] and "Run:" not in after[0] and number(before[1]) == number(after[1]), after
            return False
        assert nearby(before[2], after[3]) and nearby(before[3], after[2]), after
        assert "Center:" not in after[0], after
        assert before[4] == after[4], after


    return True


def swap(reject):
    for attempt in range(1, 4):
        if swap_once(reject, attempt):
            return
    raise AssertionError("No successful E1 roll in three recorded attempts")

def swap_quotes():
    tag = pact_tag()
    for distance in (127, 128, 129, 5000):
        setup("ender_eye", "ender_pearl", tag)
        rcon([f"tp RitualB {8.5 + distance} -60 10.0 0 0"])
        time.sleep(1)
        initial = snapshot()
        capture("client-a", f"swap-{distance}-aim")
        play("client-a", ["key:8", "click:right", f"raw:swap-{distance}-preview"])
        record(f"swap-{distance}", positions=initial[2:4], expected_source=30 if distance <= 128 else 60)
        assert abs(get_pos(initial[2])[0] - get_pos(initial[3])[0]) == distance, initial


def feather():
    rcon([
        f"item replace entity RitualA hotbar.6 with {MOD}life_pact",
        "tp RitualA 14.5 -60 12.5 180 -60",
    ])
    capture("client-a", "feather-self-bind-aim")
    play("client-a", ["key:7"])
    handle, _ = window("client-a")
    focus(handle)
    vk("shift", True)
    try:
        time.sleep(0.35)
        click("right")
    finally:
        vk("shift", False)
    capture("client-a", "feather-self-bound")
    tag = pact_tag()
    owner = rcon(["data get entity RitualA UUID"])[0].partition(" has the following entity data: ")[2].strip()
    assert owner and tag.count(owner) == 2, (owner, tag)
    for attempt in range(1, 4):
        setup("phantom_membrane", "feather", tag)
        rcon(["tp RitualB 12.5 -60 15.5 145 5"])
        capture("client-a", f"feather-{attempt}-aim")
        play("client-a", ["key:8", "click:right", f"raw:feather-{attempt}-preview"])
        start = snapshot()
        play("client-a", ["key:9", "click:right", f"raw:feather-{attempt}-start"])
        raw_start = snapshot()
        time.sleep(11)
        settled = snapshot()
        effects = rcon(["data get entity RitualA ActiveEffects"])
        capture("client-a", f"feather-{attempt}-settled-a")
        capture("client-b", f"feather-{attempt}-settled-b")
        record(f"feather-{attempt}", before=start, initial=raw_start, after=settled, effects=effects)
        assert "Run:" in raw_start[0], ("Click did not start a run", raw_start)
        assert "Run:" not in settled[0], ("Still awaiting settlement", settled)
        if "Center:" not in settled[0]:
            assert number(settled[1]) < number(start[1]), (start, settled)
            return
        assert number(settled[1]) >= number(start[1]), ("Failed roll consumed source", start, settled)
    raise AssertionError("No successful E5 roll in three recorded attempts")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("case", choices=("grant", "consent", "swap-reject", "swap-allow", "swap-quotes", "feather"))
    args = parser.parse_args()
    cases = {
        "grant": lambda: (grant("client-a", "RitualA"), grant("client-b", "RitualB")),
        "consent": candidate_consent,
        "swap-reject": lambda: swap(True),
        "swap-allow": lambda: swap(False),
        "swap-quotes": swap_quotes,
        "feather": feather,
    }
    with exclusive_fixture_session():
        cases[args.case]()


if __name__ == "__main__":
    main()
