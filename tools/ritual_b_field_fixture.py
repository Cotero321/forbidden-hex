"""Exercise the assembled Nether sustained-field rite in the sealed release."""

import argparse
import re
import time

from control import play, rcon
from ritual_a_acceptance_fixture import (
    AIM_A, CHALK, CORE, MOD, ORIGIN, STABILIZERS, exclusive_fixture_session,
    position, put, setup_return,
)
from ritual_b_live_fixture import record


def prepare(center, stabilizer, offerings):
    setup_return(False)
    commands = [
        f'setblock {position(x, z)} {MOD}ritual_chalk_line[category=nether]'
        for x, z in CHALK
    ]
    commands.extend(
        f'setblock {position(x, z)} {MOD}ritual_{stabilizer}'
        for x, z in STABILIZERS
    )
    commands.extend([
        f'data merge block {CORE} {{Center:{{id:"minecraft:{center}",Count:1b}}}}',
        f'data remove block {position(3, 0)} Offering',
        *[put(index, item) for index, item in enumerate(offerings)],
        AIM_A,
    ])
    rcon(commands)
    time.sleep(1)
    result = rcon([f'execute if block {CORE} {MOD}ritual_core[formed=true,category=nether]'])[0]
    assert 'Test passed' in result, result


def state():
    return rcon([
        f'data get block {CORE}',
        f'data get block {ORIGIN} SourceEnergyHalfUnits',
        'data get entity RitualA Health',
        'data get entity RitualA ActiveEffects',
        'data get entity RitualB ActiveEffects',
        'data get entity RitualA foodLevel',
        'data get entity RitualB foodLevel',
    ])


def field():
    marker = 'forbidden_hex:ritual_infernal_empower'
    opened = False
    for attempt in range(1, 5):
        label = f'field-{attempt}'
        prepare('blaze_powder', 'slag_crucible', ['blaze_powder'] * 4 + ['magma_cream'] * 2)
        rcon(['tp RitualB 13.5 -60 8.5 90 0'])
        play('client-a', ['key:8', 'click:right', f'raw:{label}-preview', 'key:9', 'click:right'])
        opening = state()
        record(f'{label}-opening', opening=opening)
        assert 'Id: "forbidden_hex:red_infernal_empower"' in opening[0], opening
        if 'Succeeds: 1b' in opening[0]:
            opened = True
            break
        rcon([f'setblock {CORE} air'])
    assert opened, 'No successful field roll in the four recorded opens'
    samples = []
    interruptions = []
    try:
        limit = time.monotonic() + 145
        paid_seconds = 0
        while time.monotonic() < limit:
            sample = state()
            samples.append(sample)
            if 'Sustain:' in sample[0]:
                match = re.search(r'Second: (\d+)', sample[0])
                assert match, sample
                paid_seconds = int(match[1])
                billed = re.search(r'PaidHalfUnits: (\d+)L', sample[0])
                assert billed and int(billed[1]) == 130 + 4 * paid_seconds, sample
                if paid_seconds >= 3:
                    assert marker in sample[3] and marker in sample[4], sample
                    break
            time.sleep(0.52)
        else:
            raise AssertionError('No sustained field reached three paid seconds')
        play('client-b', ['raw:field-paid-near'])
        rcon(['tp RitualB 15.5 -60 8.5 90 0'])
        time.sleep(4)
        outside = state()
        interruptions.append(outside)
        assert marker in outside[3] and marker not in outside[4], outside
        rcon(['tp RitualB 13.5 -60 8.5 90 0'])
        time.sleep(1.4)
        inside = state()
        interruptions.append(inside)
        assert marker in inside[4], inside
        rcon([f'setblock {ORIGIN} air'])
        time.sleep(4)
        no_altar = state()
        interruptions.append(no_altar)
        assert 'Sustain:' in no_altar[0] and 'no_energy' in no_altar[0], no_altar
        assert all(marker not in row for row in no_altar[3:5]), no_altar
        time.sleep(1.3)
        after = state()
        interruptions.append(after)
        for key in ('Second', 'PaidHalfUnits'):
            pattern = key + r': (\d+)'
            assert re.search(pattern, no_altar[0])[1] == re.search(pattern, after[0])[1], after
        play('client-b', ['raw:field-unpaid-near'])
        rcon([f'setblock {ORIGIN} {MOD}source_altar', f'data merge block {ORIGIN} {{SourceEnergyHalfUnits:300L}}'])
        until = time.monotonic() + 105
        paid_after_restore = int(re.search(r'Second: (\d+)', after[0])[1])
        last_paid = paid_after_restore
        while time.monotonic() < until:
            resumed = state()
            interruptions.append(resumed)
            if 'Run:' not in resumed[0]:
                break
            last_paid = int(re.search(r'Second: (\d+)', resumed[0])[1])
            half_source = int(resumed[1].strip().split()[-1].rstrip('L'))
            assert re.search(r'PaidHalfUnits: (\d+)L', resumed[0])[1] == str(130 + 4 * last_paid), resumed
            if half_source < 30:
                refill = rcon([f'data merge block {ORIGIN} {{SourceEnergyHalfUnits:300L}}'])
                interruptions.append(refill)
            time.sleep(0.55)
        assert 'Run:' not in resumed[0] and last_paid == 89 and last_paid > paid_after_restore, resumed
        time.sleep(3.4)
        final = state()
        interruptions.append(final)
        assert all(marker not in row for row in final[3:5]), final
        play('client-b', ['raw:field-expired-near'])
    finally:
        record('infernal-field-pay-and-stop', samples=samples, interruptions=interruptions)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.parse_args()
    with exclusive_fixture_session():
        field()


if __name__ == '__main__':
    main()