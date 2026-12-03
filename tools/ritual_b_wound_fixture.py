"""Verify real-player confirmation and Totem accounting for Bound Wound."""

import time

from control import play, rcon
from ritual_a_acceptance_fixture import CORE, MOD, ORIGIN, exclusive_fixture_session, position
from ritual_b_field_fixture import prepare
from ritual_b_live_fixture import pact_tag, record


def snapshot():
    return rcon([
        f'data get block {CORE}', f'data get block {ORIGIN} SourceEnergyHalfUnits',
        'data get entity RitualA Health', 'data get entity RitualB Health',
        'data get entity RitualA AbsorptionAmount', 'data get entity RitualB AbsorptionAmount',
        'data get entity RitualA Inventory[{Slot:-106b}]',
        'execute as RitualA run akaishi sanity get',
    ])


def numeric(row):
    return float(row.strip().split()[-1].rstrip('fLd'))


def main():
    with exclusive_fixture_session():
        tag = pact_tag()
        for attempt in range(1, 5):
            label = f'bound-wound-{attempt}'
            prepare('wither_rose', 'fang_cage', ['soul_sand'] * 3 + ['quartz'] * 4)
            rcon([
                'gamerule naturalRegeneration false',
                'effect clear RitualA', 'effect clear RitualB',
                'effect give RitualA minecraft:instant_health 1 10 true',
                'effect give RitualB minecraft:instant_health 1 10 true',
                'effect clear RitualA minecraft:absorption',
                'tp RitualB 13.5 -60 18.5',
                'item replace entity RitualA weapon.offhand with minecraft:air',
                f'data merge block {position(3, 0)} {{Offering:{{id:"{MOD}life_pact",Count:1b,tag:{tag}}}}}',
            ])
            time.sleep(0.6)
            rcon(['damage RitualA 14 minecraft:generic', 'item replace entity RitualA weapon.offhand with minecraft:totem_of_undying'])
            before = snapshot()
            assert numeric(before[2]) == 6.0 and numeric(before[4]) == 0, before
            play('client-a', ['key:9', 'click:right', f'raw:{label}-warning'])
            warned = snapshot()
            assert 'Run:' not in warned[0] and before[1:7] == warned[1:7], warned
            play('client-a', ['click:right', f'raw:{label}-confirmed'])
            opened = snapshot()
            record(label, before=before, warned=warned, opened=opened)
            assert 'Id: "forbidden_hex:red_bound_equal_wound"' in opened[0], opened
            if 'Succeeds: 1b' not in opened[0]:
                rcon([f'setblock {CORE} air'])
                continue
            until = time.monotonic() + 28
            samples = []
            while time.monotonic() < until:
                sample = snapshot()
                samples.append(sample)
                if 'Run:' not in sample[0]:
                    break
                time.sleep(0.45)
            final = samples[-1]
            record(label, before=before, warned=warned, opened=opened, samples=samples)
            assert 'Run:' not in final[0] and 'Center:' not in final[0], final
            assert 'totem_of_undying' not in final[6] and numeric(final[2]) >= 1.0, final
            assert numeric(before[3]) - numeric(final[3]) == 8.0, final
            return
        raise AssertionError("No successful Bound Wound roll in four opens")


if __name__ == '__main__':
    main()