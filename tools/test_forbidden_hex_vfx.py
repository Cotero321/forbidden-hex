"""Independent invariants for bounded VFX previews; no game or editor required."""
from __future__ import annotations

import copy
from fractions import Fraction
import json
import math
import unittest
from unittest.mock import patch

import forbidden_hex_vfx as vfx


def ribbon(points=None, **options):
    return vfx.preview_vfx_math({"operation": "ribbon",
                               "points": points or [[0, 0, 0], [1, 0, 0]], **options})


def schedule(**options):
    return vfx.preview_vfx_math({"operation": "emitter_schedule", "rate_per_tick": 0,
                               "lifetime_ticks": 3, "duration_ticks": 10, **options})


def dot(first, second):
    return sum(a * b for a, b in zip(first, second))


class RibbonTests(unittest.TestCase):
    def assert_frames(self, result, half_width=0.05):
        for sample in result["samples"]:
            if sample["tangent"] is None:
                for name in ("side", "binormal", "left", "right"):
                    self.assertIsNone(sample[name])
                continue
            tangent, side, binormal = [sample[name] for name in ("tangent", "side", "binormal")]
            for vector in (tangent, side, binormal, sample["left"], sample["right"]):
                self.assertTrue(all(math.isfinite(value) for value in vector))
            for vector in (tangent, side, binormal):
                self.assertAlmostEqual(math.hypot(*vector), 1, places=12)
            for first, second in ((tangent, side), (side, binormal), (binormal, tangent)):
                self.assertAlmostEqual(dot(first, second), 0, places=12)
            cross = [tangent[1] * side[2] - tangent[2] * side[1],
                     tangent[2] * side[0] - tangent[0] * side[2],
                     tangent[0] * side[1] - tangent[1] * side[0]]
            self.assertGreater(dot(cross, binormal), 1 - 1e-12)
            self.assertAlmostEqual(math.dist(sample["left"], sample["right"]), 2 * half_width, places=11)
            for axis in range(3):
                self.assertAlmostEqual((sample["left"][axis] + sample["right"][axis]) / 2,
                                       sample["position"][axis], places=11)

    def test_corners_spacing_length_and_arc_uv_are_preserved(self):
        points = [[0, 0, 0], [0.7, 0, 0], [0.7, 1.1, 0], [0.7, 1.1, 0.8]]
        result = ribbon(points, spacing=0.3, uv_repeat_blocks=0.4, half_width=0.07)
        samples = result["samples"]
        for input_index, position in enumerate(points):
            matches = [sample for sample in samples if input_index in sample["input_indices"]]
            self.assertEqual(len(matches), 1)
            self.assertEqual(matches[0]["position"], position)
        length = sum(math.dist(a, b) for a, b in zip(points, points[1:]))
        self.assertAlmostEqual(result["segments"][0]["length"], length)
        self.assertAlmostEqual(samples[-1]["arc_length"], length)
        self.assertAlmostEqual(sum(math.dist(a["position"], b["position"])
                                   for a, b in zip(samples, samples[1:])), length)
        for first, second in zip(samples, samples[1:]):
            distance = math.dist(first["position"], second["position"])
            self.assertLessEqual(distance, 0.3 + 1e-12)
            self.assertAlmostEqual(second["arc_length"] - first["arc_length"], distance)
            self.assertAlmostEqual(second["u"] - first["u"], distance / 0.4)
        self.assert_frames(result, 0.07)

    def test_consecutive_duplicates_retain_all_original_indices(self):
        result = ribbon([[0, 0, 0], [0, 0, 0], [1, 0, 0], [1, 0, 0]])
        self.assertEqual(result["samples"][0]["input_indices"], [0, 1])
        self.assertEqual(result["samples"][-1]["input_indices"], [2, 3])
        self.assertEqual(result["diagnostics"]["duplicate_input_indices"], [1, 3])
        self.assert_frames(result)
        singleton = ribbon([[2, 3, 4]] * 4)
        self.assertEqual(singleton["samples"][0]["input_indices"], [0, 1, 2, 3])
        self.assertFalse(singleton["segments"][0]["drawable"])
        self.assert_frames(singleton)

    def test_gap_is_strict_and_never_bridged(self):
        result = ribbon([[0, 0, 0], [2, 0, 0], [4.00001, 0, 0], [5, 0, 0]],
                        max_gap=2, spacing=1)
        self.assertEqual(len(result["segments"]), 2)
        self.assertEqual(result["diagnostics"]["breaks"][0]["before_input_index"], 2)
        for segment in result["segments"]:
            samples = result["samples"][segment["start"]:segment["start"] + segment["count"]]
            self.assertEqual(samples[0]["u"], 0)
            self.assertTrue(all(sample["segment"] == segment["segment"] for sample in samples))
        self.assertEqual(result["samples"][2]["position"], [2, 0, 0])
        self.assertEqual(result["samples"][3]["position"], [4.00001, 0, 0])
        isolated = ribbon([[0, 0, 0], [3, 0, 0], [6, 0, 0]], max_gap=2)
        self.assertTrue(all(not segment["drawable"] for segment in isolated["segments"]))
        self.assert_frames(isolated)

    def test_ordinary_transport_does_not_reselect_axis_near_vertical(self):
        points = [[0.0, 0.0, 0.0]]
        for index in range(17):
            angle = (index - 8) * 0.0025
            last = points[-1]
            points.append([last[0] + math.sin(angle), last[1] + math.cos(angle), 0])
        result = ribbon(points, spacing=2)
        for first, second in zip(result["samples"], result["samples"][1:]):
            self.assertGreater(dot(first["side"], second["side"]), 1 - 1e-12)
        self.assertEqual(result["diagnostics"]["initial_up_fallback_segments"], [])
        self.assert_frames(result)

    def test_smooth_three_dimensional_curve_has_bounded_side_rotation(self):
        points = [[math.cos(index / 9), math.sin(index / 9), index / 30] for index in range(45)]
        result = ribbon(points, spacing=0.08, initial_up=[0.2, 1, 0.3])
        self.assert_frames(result)
        for first, second in zip(result["samples"], result["samples"][1:]):
            tangent_angle = math.acos(max(-1, min(1, dot(first["tangent"], second["tangent"]))))
            side_angle = math.acos(max(-1, min(1, dot(first["side"], second["side"]))))
            self.assertLessEqual(side_angle, tangent_angle + 4e-8)

    def test_initial_parallel_up_has_explicit_deterministic_fallback(self):
        points = [[0, 0, 0], [0, 1, 0]]
        first = ribbon(points)
        self.assertEqual(first, ribbon(points))
        self.assertEqual(first["diagnostics"]["initial_up_fallback_segments"], [0])
        self.assert_frames(first)

    def test_half_turn_is_explicit_and_deterministic(self):
        points = [[0, 0, 0], [1, 0, 0], [0, 0, 0]]
        first = ribbon(points, spacing=2)
        self.assertEqual(first, ribbon(points, spacing=2))
        self.assertEqual(first["diagnostics"]["antiparallel_sample_indices"], [1])
        self.assertEqual(first["samples"][0]["side"], first["samples"][1]["side"])
        self.assert_frames(first)
        self.assertTrue(any("180-degree" in item for item in first["not_checked"]))

    def test_closed_positions_do_not_claim_a_closed_frame_seam(self):
        result = ribbon([[0, 0, 0], [1, 0, 0], [1, 1, 0], [0, 1, 1], [0, 0, 0]], spacing=2)
        self.assertTrue(result["segments"][0]["closed_positions"])
        self.assertEqual(result["samples"][0]["position"], result["samples"][-1]["position"])
        self.assertNotEqual(result["samples"][0]["tangent"], result["samples"][-1]["tangent"])
        self.assertTrue(any("not automatically corrected" in item for item in result["not_checked"]))
        self.assert_frames(result)

    def test_capacity_rejects_connected_and_all_singleton_overflow(self):
        self.assertEqual(len(ribbon(spacing=0.25, max_points=5)["samples"]), 5)
        with self.assertRaisesRegex(ValueError, "max_points"):
            ribbon(spacing=0.25, max_points=4)
        with self.assertRaisesRegex(ValueError, "max_points"):
            ribbon([[0, 0, 0], [10, 0, 0], [20, 0, 0]], max_points=2)
        with self.assertRaisesRegex(ValueError, "max_points"):
            ribbon([[0, 0, 0], [1e6, 0, 0]], spacing=1e-6, max_gap=1e6)

    def test_small_and_large_coordinate_ranges_remain_finite(self):
        for points in ([[0, 0, 0], [5e-324, 0, 0]],
                       [[0, 0, 0], [5e-324, 5e-324, 0]],
                       [[1e9, 1e9, 1e9], [1e9 - 0.001, 1e9 - 0.002, 1e9 - 0.001]]):
            result = ribbon(points, spacing=1e6)
            json.dumps(result, allow_nan=False)
            self.assertEqual(len(result["samples"]), 2)
            self.assertEqual(result["samples"][-1]["input_indices"], [1])
            for sample in result["samples"]:
                self.assertAlmostEqual(math.hypot(*sample["tangent"]), 1, places=12)
                self.assertAlmostEqual(math.hypot(*sample["side"]), 1, places=12)

    def test_maximum_sample_count_is_complete_and_protocol_bounded(self):
        result = ribbon(spacing=1 / 2047, max_points=2048)
        self.assertEqual(len(result["samples"]), 2048)
        self.assertEqual(result["samples"][-1]["input_indices"], [1])
        self.assertLessEqual(len(json.dumps(result, ensure_ascii=False, allow_nan=False).encode("utf-8")),
                             vfx.MAX_OUTPUT_BYTES)


class EmitterScheduleTests(unittest.TestCase):
    def test_decimal_remainder_does_not_lose_boundary_births(self):
        result = schedule(rate_per_tick=0.1)
        self.assertEqual([row["births_per_emitter"] for row in result["ticks"]], [0] * 9 + [1])
        self.assertEqual(result["totals"]["final_remainder"], {"numerator": "0", "denominator": "1"})
        first = schedule(rate_per_tick=0.1, initial_remainder=0.9, duration_ticks=1)
        self.assertEqual(first["ticks"][0]["births_per_emitter"], 1)
        self.assertEqual(first["ticks"][0]["remainder"], 0)

    def test_multiple_entries_and_repeated_bursts_add_and_scale(self):
        result = schedule(emitters=4, bursts=[{"tick": 0, "count": 2}, {"tick": 0, "count": 3},
                                            {"tick": 2, "count": 7}, {"tick": 5, "count": 2}])
        rows = result["ticks"]
        self.assertEqual([row["births_per_emitter"] for row in rows], [5, 0, 7, 0, 0, 2, 0, 0, 0, 0])
        self.assertEqual([row["active_per_emitter"] for row in rows], [5, 5, 12, 7, 7, 2, 2, 2, 0, 0])
        for row in rows:
            self.assertEqual(row["births_all"], 4 * row["births_per_emitter"])
            self.assertEqual(row["active_all"], 4 * row["active_per_emitter"])
        self.assertEqual(result["totals"]["births_all"], 56)
        self.assertEqual(result["totals"]["peak_active_all"], 48)

    def test_interval_bursts_respect_cycles_and_observation_window(self):
        result = schedule(duration_ticks=7, lifetime_ticks=3,
                          bursts=[{"tick": 1, "count": 2, "interval_ticks": 3, "cycles": 2}])
        self.assertEqual([row["births_per_emitter"] for row in result["ticks"]], [0, 2, 0, 0, 2, 0, 0])
        self.assertEqual([row["active_per_emitter"] for row in result["ticks"]], [0, 2, 2, 2, 2, 2, 2])
        infinite = schedule(duration_ticks=8, bursts=[{"tick": 1, "count": 1,
                                                        "interval_ticks": 3, "cycles": 0}])
        self.assertEqual([row["tick"] for row in infinite["ticks"] if row["births_all"]], [1, 4, 7])

    def test_probability_and_stochastic_emission_are_seeded_and_per_emitter(self):
        options = {"rate_per_tick": 0.5, "emission_mode": "stochastic", "seed": 193,
                   "emitters": 128, "duration_ticks": 32, "lifetime_ticks": 4,
                   "bursts": [{"tick": 2, "count": 3, "probability": 0.25}]}
        result = schedule(**options)
        self.assertEqual(result, schedule(**options))
        self.assertIsNone(result["ticks"][0]["births_per_emitter"])
        self.assertGreater(len({row["births_all"] for row in result["ticks"]}), 1)
        self.assertGreater(result["coverage"]["random_draws"], 0)
        self.assertEqual(result["coverage"]["seed"], 193)
        self.assertIsNone(result["totals"]["final_remainder"])
        self.assertGreater(result["totals"]["births_per_emitter_range"]["maximum"],
                           result["totals"]["births_per_emitter_range"]["minimum"])

    def test_probability_endpoints_and_seed_change(self):
        base = {"emission_mode": "stochastic", "rate_per_tick": 0, "emitters": 16,
                "duration_ticks": 4, "lifetime_ticks": 4}
        always = schedule(**base, bursts=[{"tick": 1, "count": 2, "probability": 1}])
        never = schedule(**base, bursts=[{"tick": 1, "count": 2, "probability": 0}])
        self.assertEqual(always["ticks"][1]["births_all"], 32)
        self.assertEqual(never["totals"]["births_all"], 0)
        seeded = schedule(**base, seed=1, bursts=[{"tick": 0, "count": 1, "probability": 0.5}])
        other_seed = schedule(**base, seed=2, bursts=[{"tick": 0, "count": 1, "probability": 0.5}])
        self.assertNotEqual(seeded["ticks"][0]["births_all"], other_seed["ticks"][0]["births_all"])

    def test_stochastic_draw_budget_is_bounded(self):
        with self.assertRaisesRegex(ValueError, "safety limit"):
            schedule(rate_per_tick=0.5, emission_mode="stochastic", emitters=1024,
                     duration_ticks=2048, lifetime_ticks=1)

    def test_lifetime_expiration_happens_on_the_exact_tick(self):
        for lifetime in (1, 2, 10):
            result = schedule(lifetime_ticks=lifetime, duration_ticks=12, bursts=[{"tick": 0, "count": 1}])
            self.assertEqual([row["active_per_emitter"] for row in result["ticks"]],
                             [1] * lifetime + [0] * (12 - lifetime))

    def test_active_counts_match_an_independent_birth_window_convolution(self):
        result = schedule(rate_per_tick=0.37, initial_remainder=0.8, lifetime_ticks=7,
                          duration_ticks=61, emitters=3,
                          bursts=[{"tick": tick, "count": tick % 5} for tick in range(0, 60, 3)])
        rows = result["ticks"]
        for tick, row in enumerate(rows):
            expected = sum(other["births_per_emitter"] for other in rows[max(0, tick - 6):tick + 1])
            self.assertEqual(row["active_per_emitter"], expected)
        phase = Fraction("0.8") + Fraction("0.37") * 61
        continuous = phase.numerator // phase.denominator
        self.assertEqual(sum(row["continuous_per_emitter"] for row in rows), continuous)
        fraction = phase - continuous
        self.assertEqual(result["totals"]["final_remainder"],
                         {"numerator": str(fraction.numerator), "denominator": str(fraction.denominator)})

    def test_quota_observation_never_clips_requested_births_or_active(self):
        options = {"rate_per_tick": 2.5, "emitters": 3, "bursts": [{"tick": 2, "count": 11}]}
        unlimited, constrained = schedule(**options), schedule(**options, quota_per_tick=1)
        for free, limited in zip(unlimited["ticks"], constrained["ticks"]):
            for key in ("births_per_emitter", "births_all", "active_per_emitter", "active_all"):
                self.assertEqual(free[key], limited[key])
            self.assertEqual(limited["quota_excess_all"], max(0, free["births_all"] - 1))
        self.assertEqual(constrained["totals"]["ticks_over_quota"], 10)
        self.assertEqual(constrained["totals"]["maximum_quota_excess"], 38)
        empty = schedule(quota_per_tick=0)
        self.assertEqual(empty["totals"]["ticks_over_quota"], 0)

    def test_mean_and_synchronized_peak_are_distinct(self):
        result = schedule(rate_per_tick=0.25, emitters=4, duration_ticks=8,
                          bursts=[{"tick": 3, "count": 2}, {"tick": 7, "count": 2}])
        self.assertEqual(result["totals"]["births_all"], 24)
        self.assertEqual(result["totals"]["mean_births_all_per_observed_tick"], 3)
        self.assertEqual(result["totals"]["peak_births_all"], 12)
        self.assertEqual(result["totals"]["peak_birth_ticks"], [3, 7])
        self.assertIn("same exact fractional phase", result["coverage"]["emitter_phase"])

    def test_zero_rate_starts_empty_and_long_lifetime_peak_is_not_guessed(self):
        zero = schedule(duration_ticks=1, lifetime_ticks=2048)
        self.assertEqual(zero["ticks"][0]["active_all"], 0)
        result = schedule(rate_per_tick=1, duration_ticks=5, lifetime_ticks=2048)
        self.assertEqual(result["totals"]["peak_active_all"], 5)
        self.assertEqual(result["totals"]["peak_active_ticks"], [4])
        self.assertIn("no living particles", result["coverage"]["window"])
        self.assertIn("no later higher peak", result["coverage"]["tail"])

    def test_maximum_valid_schedule_is_exact_and_protocol_bounded(self):
        result = schedule(rate_per_tick=10000, emitters=1024, lifetime_ticks=2048,
                          duration_ticks=2048, quota_per_tick=1000000000,
                          bursts=[{"tick": 0, "count": 1000000}] * 256)
        self.assertEqual(len(result["ticks"]), 2048)
        self.assertEqual(result["totals"]["births_all"], (2048 * 10000 + 256 * 1000000) * 1024)
        self.assertEqual(result["totals"]["peak_birth_ticks"], [0])
        self.assertLessEqual(len(json.dumps(result, ensure_ascii=False, allow_nan=False).encode("utf-8")),
                             vfx.MAX_OUTPUT_BYTES)


class ContractTests(unittest.TestCase):
    def test_bad_operation_object_and_unknown_fields_are_rejected(self):
        for request in (None, [], "ribbon", {}, {"operation": "other"},
                        {"operation": "ribbon", "points": [[0, 0, 0], [1, 0, 0]], "extra": 1},
                        {"operation": "emitter_schedule", "rate_per_tick": 1,
                         "lifetime_ticks": 1, "duration_ticks": 1, "extra": 1}):
            with self.subTest(request=request), self.assertRaises(ValueError):
                vfx.preview_vfx_math(request)

    def test_ribbon_numeric_shapes_bounds_and_boolean_rejections(self):
        invalid = [(name, value) for name in ("spacing", "max_gap", "uv_repeat_blocks", "half_width")
                   for value in (True, "1", None, float("nan"), float("inf"), -1, 0, 1e-7, 1e6 + 1)]
        invalid += [("max_points", value) for value in (True, 2.0, 1, 2049)]
        invalid += [("initial_up", value) for value in ([0, 0, 0], [0, 1], (0, 1, 0),
                                                       [True, 1, 0], [0, float("nan"), 0], [0, 1e9 + 1, 0])]
        invalid += [("points", value) for value in ([], [[0, 0, 0]], [[0, 0, 0]] * 257,
                                                   [[0, 0], [1, 0, 0]], [[0, 0, 0], [True, 0, 0]],
                                                   [[0, 0, 0], [1e9 + 1, 0, 0]],
                                                   [[0, 0, 0], [float("inf"), 0, 0]])]
        base = {"operation": "ribbon", "points": [[0, 0, 0], [1, 0, 0]]}
        for name, value in invalid:
            with self.subTest(name=name, value=value), self.assertRaises(ValueError):
                vfx.preview_vfx_math({**base, name: value})

    def test_schedule_bounds_boolean_missing_and_burst_contracts(self):
        invalid = [("rate_per_tick", value) for value in (None, True, "1", -1, 10001, float("nan"), float("inf"))]
        invalid += [(name, value) for name in ("lifetime_ticks", "duration_ticks")
                    for value in (True, 1.0, 0, 2049)]
        invalid += [("emitters", value) for value in (True, 1.0, 0, 1025)]
        invalid += [("initial_remainder", value) for value in (True, "0", -0.1, 1, float("nan"))]
        invalid += [("quota_per_tick", value) for value in (True, 1.0, -1, 1000000001)]
        invalid += [("emission_mode", value) for value in ("random", "Exacting", None)]
        invalid += [("seed", value) for value in (True, -1, 2147483648, 1.0)]
        invalid += [("bursts", value) for value in ({}, [None], [{"tick": 0}],
                                                    [{"tick": 0, "count": 1, "extra": 0}],
                                                    [{"tick": 0, "count": 0}] * 257)]
        invalid += [("bursts", [{"tick": tick, "count": count}])
                    for tick, count in ((True, 1), (0.0, 1), (-1, 1), (10, 1),
                                        (0, True), (0, 1.0), (0, -1), (0, 1000001))]
        invalid += [("bursts", [{"tick": 0, "count": 1, key: value}])
                    for key, value in (("interval_ticks", True), ("interval_ticks", 0),
                                       ("interval_ticks", 2049), ("cycles", True), ("cycles", -1),
                                       ("cycles", 2049), ("probability", True), ("probability", -0.1),
                                       ("probability", 1.1), ("probability", float("nan")))]
        for name, value in invalid:
            with self.subTest(name=name, value=value), self.assertRaises(ValueError):
                schedule(**{name: value})
        for missing in ("rate_per_tick", "lifetime_ticks", "duration_ticks"):
            request = {"operation": "emitter_schedule", "rate_per_tick": 1,
                       "lifetime_ticks": 1, "duration_ticks": 1}
            del request[missing]
            with self.subTest(missing=missing), self.assertRaises(ValueError):
                vfx.preview_vfx_math(request)
        with self.assertRaisesRegex(ValueError, "only supported by exact"):
            schedule(emission_mode="stochastic", initial_remainder=0.5)

    def test_preview_is_repeatable_no_io_and_does_not_mutate_requests(self):
        requests = [{"operation": "ribbon", "points": [[0, 0, 0], [0, 0, 0], [1, 0, 0]]},
                    {"operation": "emitter_schedule", "rate_per_tick": 0.1, "lifetime_ticks": 2,
                     "duration_ticks": 10, "bursts": [{"tick": 2, "count": 1}]}]
        originals = copy.deepcopy(requests)
        with patch("builtins.open", side_effect=AssertionError("Unexpected file I/O")), \
                patch("subprocess.Popen", side_effect=AssertionError("Unexpected process")), \
                patch("socket.socket", side_effect=AssertionError("Unexpected network")):
            for request in requests:
                result = vfx.preview_vfx_math(request)
                self.assertEqual(result, vfx.preview_vfx_math(request))
                self.assertEqual(result["status"], "partial")
                self.assertTrue(result["not_checked"])
                json.dumps(result, allow_nan=False)
        self.assertEqual(requests, originals)

    def test_byte_guard_rejects_whole_result_instead_of_truncating(self):
        with patch.object(vfx, "MAX_OUTPUT_BYTES", 1):
            with self.assertRaisesRegex(ValueError, "1.5 MiB"):
                ribbon()
            with self.assertRaisesRegex(ValueError, "1.5 MiB"):
                schedule()


if __name__ == "__main__":
    unittest.main()
