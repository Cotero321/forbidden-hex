"""Bounded subprocess and strict-schema checks; uses mocked QA processes only."""
from __future__ import annotations

import asyncio
import json
from pathlib import Path
import sys
import time
import unittest
from unittest.mock import AsyncMock, patch

from mcp.types import CallToolRequest, CallToolRequestParams
from pydantic import ValidationError

import forbidden_hex_mcp as bridge


class FakeInput:
    def __init__(self):
        self.request = b""
        self.closed = False

    def write(self, value):
        self.request += value

    async def drain(self):
        pass

    def close(self):
        self.closed = True


class FakeProcess:
    def __init__(self, stdout=b"", stderr=b"", completed=False, exit_code=0):
        self.stdin = FakeInput()
        self.stdout, self.stderr = asyncio.StreamReader(), asyncio.StreamReader()
        self.stdout.feed_data(stdout)
        self.stderr.feed_data(stderr)
        self.returncode = exit_code if completed else None
        self.finished = asyncio.Event()
        self.killed = False
        self.wait_calls = 0
        if completed:
            self.stdout.feed_eof()
            self.stderr.feed_eof()
            self.finished.set()

    def kill(self):
        self.killed = True
        self.returncode = -9
        self.stdout.feed_eof()
        self.stderr.feed_eof()
        self.finished.set()

    async def wait(self):
        self.wait_calls += 1
        await self.finished.wait()
        return self.returncode


class BoundaryTests(unittest.IsolatedAsyncioTestCase):
    async def test_completed_parallel_streams_and_exact_request(self):
        process = FakeProcess(b"result", b"warning", completed=True)
        result = await bridge.exchange_limited(process, b"request")
        self.assertEqual((b"result", b"warning"), result)
        self.assertEqual(b"request", process.stdin.request)
        self.assertTrue(process.stdin.closed)
        self.assertFalse(process.killed)

    async def test_stdout_limit_kills_and_reaps(self):
        process = FakeProcess(stdout=b"x" * (2 * 1024 * 1024 + 1))
        with self.assertRaises(bridge.OutputLimitError):
            await bridge.exchange_limited(process, b"{}")
        self.assertTrue(process.killed)
        self.assertTrue(process.finished.is_set())
        self.assertGreaterEqual(process.wait_calls, 1)

    async def test_stderr_limit_kills_without_waiting_for_stdout(self):
        process = FakeProcess(stderr=b"x" * (64 * 1024 + 1))
        with self.assertRaises(bridge.OutputLimitError):
            await bridge.exchange_limited(process, b"{}")
        self.assertTrue(process.killed)
        self.assertTrue(process.finished.is_set())

    async def test_timeout_kills_and_reaps(self):
        process = FakeProcess()
        with self.assertRaises(TimeoutError):
            await bridge.exchange_limited(process, b"{}", timeout=0.01)
        self.assertTrue(process.killed)
        self.assertTrue(process.finished.is_set())

    async def test_cancellation_propagates_after_cleanup(self):
        process = FakeProcess()
        task = asyncio.create_task(bridge.exchange_limited(process, b"{}"))
        await asyncio.sleep(0)
        task.cancel()
        with self.assertRaises(asyncio.CancelledError):
            await task
        self.assertTrue(process.killed)
        self.assertTrue(process.finished.is_set())

    async def test_exit_race_is_reaped(self):
        process = FakeProcess()
        def gone():
            process.returncode = 0
            process.finished.set()
            process.stdout.feed_eof()
            process.stderr.feed_eof()
            raise ProcessLookupError("already exited")
        process.kill = gone
        await bridge.stop_process(process)
        self.assertEqual(1, process.wait_calls)

    async def test_cleanup_timeout_closes_owned_transport(self):
        process = FakeProcess()
        closed = []
        class OwnedTransport:
            def close(self):
                closed.append(True)
        process._transport = OwnedTransport()
        # Simulate a stuck pipe/OS wait after kill, independently of normal mocks.
        process.kill = lambda: None
        with self.assertRaises(bridge.CleanupError):
            await asyncio.wait_for(bridge.stop_process(process, timeout=0.01), 1)
        self.assertEqual([True], closed)

    async def test_real_dual_pipe_flood_has_bounded_cleanup(self):
        code = "import os\nchunk=b'x'*65536\nwhile True:\n os.write(1,chunk)\n os.write(2,chunk)\n"
        process = await asyncio.create_subprocess_exec(sys.executable, "-B", "-u", "-c", code,
                                                       stdin=asyncio.subprocess.PIPE,
                                                       stdout=asyncio.subprocess.PIPE,
                                                       stderr=asyncio.subprocess.PIPE)
        started = time.monotonic()
        try:
            with self.assertRaises(bridge.OutputLimitError):
                await asyncio.wait_for(bridge.exchange_limited(process, b"{}"), 8)
            self.assertIsNotNone(process.returncode)
            self.assertLess(time.monotonic() - started, 5)
        finally:
            if process.returncode is None:
                await bridge.stop_process(process)

    def test_unknown_fields_and_boolean_integers_are_rejected(self):
        for payload in ({"limit": 1, "unknown": True}, {"offset": True}, {"limit": 101}):
            with self.assertRaises(ValidationError):
                bridge.PageInput.model_validate(payload)
        with self.assertRaises(ValidationError):
            bridge.GuiInput.model_validate({"before": "a.png", "after": "b.png", "rectangles": [[0, 0, True, 1]]})
        for model in (bridge.ProfileInput, bridge.PageInput, bridge.GuiInput, bridge.GeckoInput, bridge.SoundInput,
                      bridge.LibraryInput, bridge.RequirementInput, bridge.VfxMathInput,
                      bridge.RibbonRequest, bridge.EmitterRequest, bridge.BurstRequest):
            self.assertFalse(model.model_json_schema()["additionalProperties"])

    def test_asset_contract_schema_bounds(self):
        bridge.GeckoInput.model_validate({"geometry": "model.geo.json", "required_animations": ["attack"]})
        bridge.SoundInput.model_validate({"event_ids": ["forbidden_hex:attack"]})
        invalid = [
            (bridge.GeckoInput, {"geometry": ""}),
            (bridge.GeckoInput, {"geometry": "a.json", "animation_files": ["a.json"] * 9}),
            (bridge.GeckoInput, {"geometry": "a.json", "required_animations": ["x"] * 129}),
            (bridge.GeckoInput, {"geometry": "a.json", "execute": True}),
            (bridge.SoundInput, {"event_ids": []}),
            (bridge.SoundInput, {"event_ids": ["x"] * 101}),
            (bridge.SoundInput, {"limit": True}),
        ]
        for model, payload in invalid:
            with self.subTest(model=model.__name__, payload_keys=list(payload)):
                with self.assertRaises(ValidationError):
                    model.model_validate(payload)

    def test_development_schema_nested_bounds(self):
        ribbon=bridge.VfxMathInput.model_validate({'request':{'operation':'ribbon','points':[[0,0,0],[1,0,0]]}})
        self.assertEqual(1024,ribbon.request.max_points)
        emitter=bridge.VfxMathInput.model_validate({'request':{'operation':'emitter_schedule',
            'rate_per_tick':0.25,'lifetime_ticks':20,'duration_ticks':40}})
        self.assertEqual([],emitter.request.bursts)
        modeled=bridge.VfxMathInput.model_validate({'request':{'operation':'emitter_schedule',
            'rate_per_tick':0.25,'lifetime_ticks':20,'duration_ticks':40,
            'emission_mode':'stochastic','seed':7,
            'bursts':[{'tick':2,'count':3,'interval_ticks':4,'cycles':2,'probability':0.5}]}})
        self.assertEqual(0.5,modeled.request.bursts[0].probability)
        self.assertEqual(2,modeled.request.bursts[0].cycles)
        invalid=[
            (bridge.LibraryInput,{'tags':['a']*9}),
            (bridge.RequirementInput,{'spec':[]}),
            (bridge.VfxMathInput,{'request':{'operation':'execute'}}),
            (bridge.VfxMathInput,{'request':{'operation':'ribbon','points':[[0,0,0],[True,0,0]]}}),
            (bridge.VfxMathInput,{'request':{'operation':'ribbon','points':[[0,0,0],[1,0,0]],'spacing':float('nan')}}),
            (bridge.VfxMathInput,{'request':{'operation':'ribbon','points':[[0,0,0],[1,0,0]],'shell':'ignored'}}),
            (bridge.VfxMathInput,{'request':{'operation':'emitter_schedule','rate_per_tick':1,
                'lifetime_ticks':20,'duration_ticks':40,'bursts':[{'tick':0,'count':1,'world':'x'}]}}),
            (bridge.VfxMathInput,{'request':{'operation':'emitter_schedule','rate_per_tick':1,
                'lifetime_ticks':20,'duration_ticks':40,'emission_mode':'random'}}),
            (bridge.VfxMathInput,{'request':{'operation':'emitter_schedule','rate_per_tick':1,
                'lifetime_ticks':20,'duration_ticks':40,'seed':-1}}),
            (bridge.VfxMathInput,{'request':{'operation':'emitter_schedule','rate_per_tick':1,
                'lifetime_ticks':20,'duration_ticks':40,'bursts':[{'tick':0,'count':1,'probability':1.5}]}}),
        ]
        for model,payload in invalid:
            with self.subTest(model=model.__name__,payload=payload),self.assertRaises(ValidationError):
                model.model_validate(payload)

    async def invoke(self, args=None):
        root = Path(__file__).resolve().parents[1]
        server = bridge.create_server(root, root / ".codex/forbidden-hex-profile.json", Path(sys.executable))
        request = CallToolRequest(method="tools/call", params=CallToolRequestParams(name="fh_get_project_profile", arguments=args or {}))
        response = await server.request_handlers[CallToolRequest](request)
        return response.root

    async def test_start_failure_is_tool_error(self):
        with patch.object(bridge.asyncio, "create_subprocess_exec", new=AsyncMock(side_effect=OSError("bad runtime"))):
            result = await self.invoke()
        self.assertTrue(result.isError)
        self.assertIn("--qa-python", result.structuredContent["summary"])

    async def test_runtime_timeout_and_output_bound_are_tool_errors(self):
        for failure in (TimeoutError(), bridge.OutputLimitError(), bridge.CleanupError("bounded cleanup failed")):
            with self.subTest(failure=type(failure).__name__):
                with patch.object(bridge.asyncio, "create_subprocess_exec", new=AsyncMock(return_value=FakeProcess())), \
                     patch.object(bridge, "exchange_limited", new=AsyncMock(side_effect=failure)):
                    result = await self.invoke()
                self.assertTrue(result.isError)
                self.assertEqual("error", result.structuredContent["status"])

    async def test_invalid_payload_and_exit_disagreement_cannot_pass(self):
        for output, exit_code in ((b"not json", 0), (b"{}", 0), (json.dumps({"status": "partial", "summary": "done"}).encode(), 1)):
            with self.subTest(output=output):
                with patch.object(bridge.asyncio, "create_subprocess_exec", new=AsyncMock(return_value=FakeProcess(output, completed=True, exit_code=exit_code))):
                    result = await self.invoke()
                self.assertTrue(result.isError)
                self.assertEqual("error", result.structuredContent["status"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
