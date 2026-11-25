"""Original bounded development-time VFX math; standard library, no I/O.

These functions prepare already-sampled paths and inspect an explicit emission
model. They do not implement a Minecraft history cache, renderer or allocator.
"""
from __future__ import annotations

from fractions import Fraction
import json
import math


MAX_INPUT_POINTS = 256
MAX_OUTPUT_POINTS = 2048
MAX_TICKS = 2048
MAX_BURSTS = 256
MAX_RANDOM_DRAWS = 2_000_000
MAX_OUTPUT_BYTES = 1536 * 1024
_TURN_EPSILON = 1.0e-12
_UINT64_MASK = (1 << 64) - 1


def _number(value, name, minimum, maximum):
    if type(value) not in (int, float):
        raise ValueError(f"{name} must be a number, not a boolean or string")
    if (type(value) is float and not math.isfinite(value)) or not minimum <= value <= maximum:
        raise ValueError(f"{name} is outside its finite safety bounds")
    return float(value)


def _integer(value, name, minimum, maximum):
    if type(value) is not int or not minimum <= value <= maximum:
        raise ValueError(f"{name} must be an integer in {minimum}..{maximum}")
    return value


def _vector(value, name):
    if not isinstance(value, list) or len(value) != 3:
        raise ValueError(f"{name} must be a three-number list")
    return [_number(component, name, -1.0e9, 1.0e9) for component in value]


def _dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def _cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0]]


def _subtract(a, b):
    return [x - y for x, y in zip(a, b)]


def _unit(value):
    scale = max(abs(component) for component in value)
    if not scale:
        raise ValueError("Cannot normalize a zero vector")
    # Scale first so subnormal but nonzero vectors do not lose their direction
    # when their unscaled length rounds to the smallest representable float.
    scaled = [component / scale for component in value]
    length = math.hypot(*scaled)
    return [component / length for component in scaled]


def _initial_side(tangent, up):
    up = _unit(up)
    side = _cross(tangent, up)
    fallback = math.hypot(*side) <= _TURN_EPSILON
    if fallback:
        axis = min(range(3), key=lambda index: abs(tangent[index]))
        reference = [float(index == axis) for index in range(3)]
        side = _cross(tangent, reference)
    return _unit(side), fallback


def _transport(previous_tangent, tangent, previous_side):
    """Shortest-arc transport, with a documented nonunique 180-degree fallback."""
    cosine = max(-1.0, min(1.0, _dot(previous_tangent, tangent)))
    rotation_axis = _cross(previous_tangent, tangent)
    sine = math.hypot(*rotation_axis)
    reversed_turn = sine <= _TURN_EPSILON and cosine < 0
    if sine <= _TURN_EPSILON:
        candidate = previous_side[:]
    else:
        axis = [component / sine for component in rotation_axis]
        cross_side = _cross(axis, previous_side)
        along_axis = _dot(axis, previous_side) * (1.0 - cosine)
        candidate = [cosine * previous_side[index] + sine * cross_side[index]
                     + along_axis * axis[index] for index in range(3)]
    projection = _dot(candidate, tangent)
    candidate = [component - projection * tangent[index]
                 for index, component in enumerate(candidate)]
    # Reprojection controls accumulated floating-point drift; no axis is
    # reselected during ordinary nondegenerate turns.
    if math.hypot(*candidate) <= _TURN_EPSILON:
        candidate, _ = _initial_side(tangent, previous_side)
    return _unit(candidate), reversed_turn


def _event_sample(seed, emitter_index, tick, channel):
    """Stable per-event sample; results do not depend on evaluation order."""
    value = (seed ^ ((emitter_index + 1) * 0x9E3779B97F4A7C15)
             ^ ((tick + 1) * 0xBF58476D1CE4E5B9)
             ^ ((channel + 1) * 0x94D049BB133111EB)) & _UINT64_MASK
    value = (value + 0x9E3779B97F4A7C15) & _UINT64_MASK
    value = ((value ^ (value >> 30)) * 0xBF58476D1CE4E5B9) & _UINT64_MASK
    value = ((value ^ (value >> 27)) * 0x94D049BB133111EB) & _UINT64_MASK
    value ^= value >> 31
    return (value >> 11) / (1 << 53)


def _common_value(values):
    return values[0] if all(value == values[0] for value in values) else None


def _ribbon(request):
    allowed = {"operation", "points", "spacing", "max_gap", "max_points",
               "uv_repeat_blocks", "half_width", "initial_up"}
    if request.keys() - allowed:
        raise ValueError("Unknown ribbon request field")
    points = request.get("points")
    if not isinstance(points, list) or not 2 <= len(points) <= MAX_INPUT_POINTS:
        raise ValueError("points must contain 2..256 vectors")
    points = [_vector(point, "points") for point in points]
    spacing = _number(request.get("spacing", 0.25), "spacing", 1.0e-6, 1.0e6)
    max_gap = _number(request.get("max_gap", 8), "max_gap", 1.0e-6, 1.0e6)
    repeat = _number(request.get("uv_repeat_blocks", 1), "uv_repeat_blocks", 1.0e-6, 1.0e6)
    width = _number(request.get("half_width", 0.05), "half_width", 1.0e-6, 1.0e6)
    cap = _integer(request.get("max_points", 1024), "max_points", 2, MAX_OUTPUT_POINTS)
    up = _vector(request.get("initial_up", [0, 1, 0]), "initial_up")
    _unit(up)

    # Exact repeated positions share one corner. Gaps produce independent
    # segments; their singleton endpoints stay explicit and nondrawable.
    paths = [[{"position": points[0], "input_indices": [0]}]]
    duplicate_indices, breaks = [], []
    for index, point in enumerate(points[1:], 1):
        last = paths[-1][-1]
        length = math.dist(last["position"], point)
        if length == 0:
            last["input_indices"].append(index)
            duplicate_indices.append(index)
        elif length > max_gap:
            breaks.append({"before_input_index": index, "gap_length": length})
            paths.append([{"position": point, "input_indices": [index]}])
        else:
            paths[-1].append({"position": point, "input_indices": [index]})
    output_count = len(paths)
    if output_count > cap:
        raise ValueError("Independent segments exceed max_points; increase the explicit capacity")
    for path in paths:
        for first, second in zip(path, path[1:]):
            output_count += max(1, math.ceil(math.dist(first["position"], second["position"]) / spacing))
            if output_count > cap:
                raise ValueError("Subdivision exceeds max_points; increase spacing or the explicit capacity")

    samples, segments, reversal_samples, initial_fallbacks = [], [], [], []
    for segment_index, path in enumerate(paths):
        prepared = [{"position": path[0]["position"], "input_indices": path[0]["input_indices"], "arc_length": 0.0}]
        arc = 0.0
        for first, second in zip(path, path[1:]):
            length = math.dist(first["position"], second["position"])
            steps = max(1, math.ceil(length / spacing))
            for step in range(1, steps + 1):
                position = (second["position"][:] if step == steps else
                            [a + (b - a) * (step / steps)
                             for a, b in zip(first["position"], second["position"])])
                prepared.append({"position": position,
                                 "input_indices": second["input_indices"] if step == steps else [],
                                 "arc_length": arc + length * step / steps})
            arc += length
        start = len(samples)
        previous_tangent = previous_side = None
        for index, sample in enumerate(prepared):
            if len(prepared) == 1:
                tangent = side = binormal = left = right = None
            else:
                delta = (_subtract(prepared[index + 1]["position"], sample["position"])
                         if index + 1 < len(prepared) else
                         _subtract(sample["position"], prepared[index - 1]["position"]))
                tangent = _unit(delta)
                if previous_tangent is None:
                    side, fallback = _initial_side(tangent, up)
                    if fallback:
                        initial_fallbacks.append(segment_index)
                else:
                    side, reversed_turn = _transport(previous_tangent, tangent, previous_side)
                    if reversed_turn:
                        reversal_samples.append(len(samples))
                binormal = _unit(_cross(tangent, side))
                left = [coordinate - width * side[axis] for axis, coordinate in enumerate(sample["position"])]
                right = [coordinate + width * side[axis] for axis, coordinate in enumerate(sample["position"])]
                previous_tangent, previous_side = tangent, side
            samples.append({**sample, "segment": segment_index, "u": sample["arc_length"] / repeat,
                            "tangent": tangent, "side": side, "binormal": binormal,
                            "left": left, "right": right})
        segments.append({"segment": segment_index, "start": start, "count": len(prepared),
                         "length": arc, "drawable": len(prepared) > 1,
                         "closed_positions": len(prepared) > 1 and prepared[0]["position"] == prepared[-1]["position"]})
    return {"status": "partial", "operation": "ribbon",
            "summary": f"Prepared {len(samples)} bounded draw samples in {len(segments)} independent segments.",
            "samples": samples, "segments": segments,
            "diagnostics": {"duplicate_input_indices": duplicate_indices, "breaks": breaks,
                            "antiparallel_sample_indices": reversal_samples,
                            "initial_up_fallback_segments": initial_fallbacks},
            "coverage": {"input_points": len(points), "output_points": len(samples), "max_points": cap,
                         "spacing": spacing, "max_gap": max_gap, "half_width": width,
                         "uv_repeat_blocks": repeat, "uv_origin": "Arc length resets only at a gap segment boundary",
                         "tangent_rule": "Outgoing edge at corners; incoming edge at the final endpoint",
                         "transport": "Shortest-arc rotation then orthogonal reprojection; 180-degree turns preserve previous side",
                         "scope": "Draw preparation over caller-supplied samples; no runtime history mutation"},
            "not_checked": ["World/local/camera transforms and actual renderer integration",
                            "Sample ages, alpha, history pruning and VisualTrail same-tick append behavior",
                            "180-degree turn intent, cusp self-intersection, miter/cap triangulation and winding",
                            "Closed-loop frame/twist seam matching (not automatically corrected)",
                            "Texture appearance, transparency, shader fallback, GPU cost and game visuals"]}


def _emitter_schedule(request):
    allowed = {"operation", "rate_per_tick", "lifetime_ticks", "duration_ticks", "emitters",
               "initial_remainder", "emission_mode", "seed", "bursts", "quota_per_tick"}
    if request.keys() - allowed:
        raise ValueError("Unknown emitter_schedule request field")
    rate = _number(request.get("rate_per_tick"), "rate_per_tick", 0, 10000)
    lifetime = _integer(request.get("lifetime_ticks"), "lifetime_ticks", 1, MAX_TICKS)
    duration = _integer(request.get("duration_ticks"), "duration_ticks", 1, MAX_TICKS)
    emitters = _integer(request.get("emitters", 1), "emitters", 1, 1024)
    initial = _number(request.get("initial_remainder", 0), "initial_remainder", 0, 1)
    if initial >= 1:
        raise ValueError("initial_remainder must be strictly less than one")
    emission_mode = request.get("emission_mode", "exact")
    if emission_mode not in ("exact", "stochastic"):
        raise ValueError("emission_mode must be exact or stochastic")
    seed = _integer(request.get("seed", 0), "seed", 0, 2147483647)
    if emission_mode == "stochastic" and initial != 0:
        raise ValueError("initial_remainder is only supported by exact emission_mode")
    quota = request.get("quota_per_tick")
    if quota is not None:
        quota = _integer(quota, "quota_per_tick", 0, 1000000000)
    bursts = request.get("bursts", [])
    if not isinstance(bursts, list) or len(bursts) > MAX_BURSTS:
        raise ValueError("bursts must be a list with at most 256 explicit entries")
    burst_schedule = [[] for _ in range(duration)]
    random_burst_events = 0
    for burst_index, burst in enumerate(bursts):
        burst_fields = {"tick", "count", "interval_ticks", "cycles", "probability"}
        if not isinstance(burst, dict) or burst.keys() - burst_fields:
            raise ValueError("Each burst has unsupported fields")
        if not {"tick", "count"}.issubset(burst):
            raise ValueError("Each burst requires tick and count")
        tick = _integer(burst["tick"], "burst.tick", 0, duration - 1)
        count = _integer(burst["count"], "burst.count", 0, 1000000)
        interval = _integer(burst.get("interval_ticks", 1), "burst.interval_ticks", 1, MAX_TICKS)
        cycles = _integer(burst.get("cycles", 1), "burst.cycles", 0, MAX_TICKS)
        probability = _number(burst.get("probability", 1), "burst.probability", 0, 1)
        cycle_limit = cycles if cycles else (duration - 1 - tick) // interval + 1
        for cycle in range(cycle_limit):
            event_tick = tick + cycle * interval
            if event_tick >= duration:
                break
            burst_schedule[event_tick].append((burst_index, count, probability))
            if 0 < probability < 1:
                random_burst_events += 1

    fraction_rate = Fraction(str(rate))
    whole_rate = fraction_rate.numerator // fraction_rate.denominator
    fractional_rate = fraction_rate - whole_rate
    random_draws = random_burst_events * emitters
    if emission_mode == "stochastic" and fractional_rate:
        random_draws += duration * emitters
    if random_draws > MAX_RANDOM_DRAWS:
        raise ValueError(f"Random sampling exceeds the {MAX_RANDOM_DRAWS} draw safety limit")

    remainder = Fraction(str(initial))
    active = [0] * emitters
    birth_history = [[] for _ in range(emitters)]
    emitter_birth_totals = [0] * emitters
    peak_births_by_emitter = [0] * emitters
    peak_active_by_emitter = [0] * emitters
    ticks = []
    for tick in range(duration):
        if emission_mode == "exact":
            remainder += fraction_rate
            continuous_exact = remainder.numerator // remainder.denominator
            remainder -= continuous_exact
        continuous_by_emitter, burst_by_emitter = [], []
        births_by_emitter, active_this_tick = [], []
        for emitter_index in range(emitters):
            if emission_mode == "exact":
                continuous = continuous_exact
            else:
                continuous = whole_rate + int(
                    bool(fractional_rate)
                    and _event_sample(seed, emitter_index, tick, 0) < float(fractional_rate))
            burst_count = 0
            for burst_index, count, probability in burst_schedule[tick]:
                if probability == 1 or (probability > 0 and
                                        _event_sample(seed, emitter_index, tick, burst_index + 1) < probability):
                    burst_count += count
            born = continuous + burst_count
            expired = birth_history[emitter_index][tick - lifetime] if tick >= lifetime else 0
            active[emitter_index] += born - expired
            birth_history[emitter_index].append(born)
            emitter_birth_totals[emitter_index] += born
            peak_births_by_emitter[emitter_index] = max(peak_births_by_emitter[emitter_index], born)
            peak_active_by_emitter[emitter_index] = max(peak_active_by_emitter[emitter_index], active[emitter_index])
            continuous_by_emitter.append(continuous)
            burst_by_emitter.append(burst_count)
            births_by_emitter.append(born)
            active_this_tick.append(active[emitter_index])
        all_births = sum(births_by_emitter)
        all_active = sum(active_this_tick)
        ticks.append({"tick": tick,
                      "continuous_per_emitter": _common_value(continuous_by_emitter),
                      "burst_per_emitter": _common_value(burst_by_emitter),
                      "births_per_emitter": _common_value(births_by_emitter),
                      "births_all": all_births,
                      "active_per_emitter": _common_value(active_this_tick),
                      "active_all": all_active,
                      "remainder": float(remainder) if emission_mode == "exact" else None,
                      "quota_excess_all": None if quota is None else max(0, all_births - quota)})

    peak_births = max(row["births_all"] for row in ticks)
    peak_active = max(row["active_all"] for row in ticks)
    peak_birth_range = {"minimum": min(peak_births_by_emitter), "maximum": max(peak_births_by_emitter)}
    peak_active_range = {"minimum": min(peak_active_by_emitter), "maximum": max(peak_active_by_emitter)}
    equal_birth_totals = _common_value(emitter_birth_totals)
    return {"status": "partial", "operation": "emitter_schedule",
            "summary": f"Observed {duration} ticks for {emitters} {emission_mode} emitters; peak demand {peak_births}, unconstrained active peak {peak_active}.",
            "ticks": ticks,
            "totals": {"births_per_emitter": equal_birth_totals,
                       "births_per_emitter_range": {"minimum": min(emitter_birth_totals),
                                                     "maximum": max(emitter_birth_totals)},
                       "births_all": sum(emitter_birth_totals),
                       "peak_births_per_emitter": peak_birth_range["maximum"],
                       "peak_births_per_emitter_range": peak_birth_range,
                       "peak_births_all": peak_births,
                       "peak_active_per_emitter": peak_active_range["maximum"],
                       "peak_active_per_emitter_range": peak_active_range,
                       "peak_active_all": peak_active,
                       "mean_births_all_per_observed_tick": sum(emitter_birth_totals) / duration,
                       "peak_birth_ticks": [row["tick"] for row in ticks if row["births_all"] == peak_births],
                       "peak_active_ticks": [row["tick"] for row in ticks if row["active_all"] == peak_active],
                       "quota_per_tick": quota,
                       "ticks_over_quota": None if quota is None else sum(row["births_all"] > quota for row in ticks),
                       "maximum_quota_excess": None if quota is None else max(0, peak_births - quota),
                       "final_remainder": ({"numerator": str(remainder.numerator),
                                            "denominator": str(remainder.denominator)}
                                           if emission_mode == "exact" else None)},
            "coverage": {"duration_ticks": duration, "lifetime_ticks": lifetime, "emitters": emitters,
                         "rate_per_tick": rate, "initial_remainder": initial,
                         "emission_mode": emission_mode, "seed": seed,
                         "accumulator": "Exact rational of supplied numeric decimal text; displayed remainder is approximate",
                         "emitter_phase": ("All emitters share the same exact fractional phase" if emission_mode == "exact"
                                           else "Fractional emissions are sampled independently per emitter and tick"),
                         "burst_rule": "Each entry starts at tick and repeats by interval_ticks for cycles; cycles=0 repeats through the observed window; probability is sampled per emitter and occurrence",
                         "random_rule": "Seeded SplitMix64-derived event samples are stable across runs and independent of evaluation order",
                         "random_draws": random_draws,
                         "lifetime_rule": "Birth at b is active for b <= t < b+lifetime; expire before measuring tick t",
                         "window": "Starts at tick 0 with no living particles; no births or history before this window",
                         "tail": "After duration there are no modeled births; active count can only decrease, so no later higher peak is omitted",
                         "quota_model": "Observation only: no clipping, successful reservation, competition or runtime budget allocation is simulated",
                         "active_model": "Unconstrained requested births; not an observation of actual accepted runtime particles"},
            "not_checked": ["Actual ClientVisualBudget calls, other effects, world/tick state and runtime batch success/failure",
                            "Variable emission curves, variable lifetimes/count distributions and pre-window history",
                            "Client FPS, transparent coverage, geometry/vertices, GPU time and game appearance"]}


def preview_vfx_math(request: dict) -> dict:
    """Pure bounded preview, no files/process/network/state; bad contracts raise ValueError.

    Operations are ribbon and emitter_schedule. Unknown fields are rejected.
    Numeric caps bound work/output, not gameplay ranges or artistic budgets.
    """
    if not isinstance(request, dict):
        raise ValueError("request must be an object")
    operation = request.get("operation")
    if operation == "ribbon":
        result = _ribbon(request)
    elif operation == "emitter_schedule":
        result = _emitter_schedule(request)
    else:
        raise ValueError("operation must be ribbon or emitter_schedule")
    # Small explicit sample/tick caps bound construction; this additional guard
    # protects the MCP envelope without silently truncating scientific output.
    if len(json.dumps(result, ensure_ascii=False, allow_nan=False).encode("utf-8")) > MAX_OUTPUT_BYTES:
        raise ValueError("Preview output exceeds 1.5 MiB; use fewer samples/ticks")
    return result
