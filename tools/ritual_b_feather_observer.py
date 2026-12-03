"""Collect observer frames during real movement in the isolated E5 release."""

import argparse
import time

from control import U, bounds, focus, rcon, shot, vk, window
from ritual_a_acceptance_fixture import exclusive_fixture_session
from ritual_b_live_fixture import record


def make_room():
    actor, _ = window("client-a")
    observer, _ = window("client-b")
    screen_width = U.GetSystemMetrics(0)
    screen_height = U.GetSystemMetrics(1)
    actor_width = min(780, screen_width // 2)
    observer_width = min(1100, screen_width - actor_width)
    height = min(680, screen_height - 85)
    for handle, left, width in (
        (actor, 0, actor_width),
        (observer, actor_width, observer_width),
    ):
        if not U.SetWindowPos(handle, 0, left, 20, width, height, 0x0014):
            raise RuntimeError("Could not arrange the two fixture windows")
    time.sleep(0.4)
    a = bounds(actor)
    b = bounds(observer)
    if a[2] > b[0] or b[2] > screen_width or b[3] > screen_height:
        raise RuntimeError(f"Fixture windows overlap or leave the display: {a}, {b}")
    return actor, observer


def effects():
    return rcon(["data get entity RitualA Pos", "data get entity RitualA ActiveEffects"])


def record_walk(label, expect_marker):
    rcon(["tp RitualA 5.5 -60 14.5 -90 0", "tp RitualB 8.5 -59 19.5 180 10"])
    time.sleep(0.6)
    before = effects()
    assert ("forbidden_hex:ritual_feather" in before[1]) == expect_marker, before
    actor, observer = make_room()
    for client in ("client-a", "client-b"):
        _, title = window(client)
        if "World" not in title and "Multiplayer" not in title and "多人游戏" not in title:
            raise RuntimeError(f"Client needs to be in the fixture world: {client} {title}")
    focus(actor)
    shot(observer, f"{label}-00-still")
    elapsed = []
    start = time.monotonic()
    vk("w", True)
    try:
        for frame in range(1, 15):
            if U.GetForegroundWindow() != actor:
                raise RuntimeError("Actor lost foreground during movement")
            remaining = start + frame * 0.085 - time.monotonic()
            if remaining > 0:
                time.sleep(remaining)
            shot(observer, f"{label}-{frame:02d}-walk")
            elapsed.append(round(time.monotonic() - start, 3))
    finally:
        vk("w", False)
    shot(observer, f"{label}-15-release")
    time.sleep(0.7)
    shot(observer, f"{label}-16-still")
    after = effects()
    record(label, before=before, frame_seconds=elapsed, after=after)
    assert before[0] != after[0], after


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("label")
    parser.add_argument("--without-marker", action="store_true")
    args = parser.parse_args()
    with exclusive_fixture_session():
        record_walk(args.label, not args.without_marker)


if __name__ == "__main__":
    main()