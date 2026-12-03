"""Verify both distance-price schedules through real right-clicks."""

import argparse
import math
import re
import time

from control import play, rcon
from ritual_a_acceptance_fixture import CORE, MOD, exclusive_fixture_session, get_pos
from ritual_b_live_fixture import pact_tag, record, setup, snapshot


def wait_for_position(entity, x, z):
    for _ in range(30):
        row = rcon([f"data get entity {entity} Pos"])[0]
        if "following entity data" in row:
            actual = get_pos(row)
            if actual[0] == x and actual[2] == z:
                return row
        time.sleep(0.25)
    raise AssertionError(f"Anchor did not reach {(x, z)}: {row}")


def bind_cow_anchor():
    rcon(['kill @e[tag=b_test_travel]', 'tp RitualB 22 -60 18'])
    time.sleep(1.5)
    rcon([
        'execute positioned 8.5 -60 8.5 run tp @e[type=minecraft:cow,distance=..7] 22 -60 24',
        'summon cow 15.5 -60 13.5 {NoAI:1b,PersistenceRequired:1b,Tags:["b_test_travel","b_test_anchor"]}',
        f'item replace entity RitualA hotbar.6 with {MOD}life_pact',
        'tp RitualA 15.5 -60 16.0 180 18',
    ])
    time.sleep(0.5)
    play("client-a", ["key:7", "click:right", "raw:follow-anchor-bound"])
    tag = pact_tag()
    anchor = rcon(["data get entity @e[tag=b_test_anchor,limit=1] UUID"])[0].partition(": [I;")[2].rstrip()
    assert anchor and '[I;' + anchor in tag and 'minecraft:cow' in tag, (tag, anchor)
    rcon(['summon cow 10.5 -60 9.5 {NoAI:1b,PersistenceRequired:1b,Tags:["b_test_travel","b_test_subject"]}'])
    return tag


def read_quote(core, kind, multiplier):
    rate_row = re.search(r"Rates: \[I; ([0-9, ]+)\]", core)
    duration_row = re.search(r"Durations: \[I; ([0-9, ]+)\]", core)
    assert rate_row and duration_row, core
    rates = [int(part) for part in rate_row[1].split(",")]
    durations = [int(part) for part in duration_row[1].split(",")]
    assert f'Id: "forbidden_hex:{kind}"' in core and f'Multiplier: {multiplier}' in core, core
    return sum(rate * duration for rate, duration in zip(rates, durations, strict=True))

def test_prices(kind):
    follow = kind == "ender_follow_bond"
    base_quote = 65 if follow else 30
    tag = bind_cow_anchor() if follow else pact_tag()
    target = "@e[tag=b_test_anchor,limit=1]" if follow else "RitualB"
    x, z = 8.5, 8.5 if follow else 10.0
    if follow:
        rcon(["tp RitualB 22 -60 18"])
    try:
        for distance in (127, 128, 129, 5000):
            label = f"{kind}-price-{distance}"
            anchor_x = x + distance
            rcon([f"forceload add {int(anchor_x)} {int(z)}"])
            try:
                setup("chorus_flower" if follow else "ender_eye", "ender_pearl", tag, 2 if follow else 4)
                rcon([f"tp {target} {anchor_x} -60 {z}"])
                anchor = wait_for_position(target, anchor_x, z)
                before = snapshot()
                origin_xz = (x, z) if follow else (get_pos(before[2])[0], get_pos(before[2])[2])
                assert math.dist(origin_xz, (get_pos(anchor)[0], get_pos(anchor)[2])) == distance, before
                play("client-a", ["key:8", "click:right", f"raw:{label}-preview"])
                play("client-a", ["key:9", "click:right"])
                opened = snapshot()
                record(label, before=before, anchor=anchor, opened=opened)
                multiplier = 1 if distance <= 128 else 2
                actual = read_quote(opened[0], kind, multiplier)
                assert actual == multiplier * base_quote, (label, actual)
            finally:
                rcon([f"setblock {CORE} air", f"tp {target} 15.5 -60 13.5",
                      f"forceload remove {int(anchor_x)} {int(z)}"])
    finally:
        if follow:
            rcon(["kill @e[tag=b_test_travel]"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("case", choices=("ender_swap", "ender_follow_bond"))
    with exclusive_fixture_session():
        test_prices(parser.parse_args().case)


if __name__ == "__main__":
    main()