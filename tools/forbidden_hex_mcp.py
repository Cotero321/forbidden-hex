"""Project-specific read-only MCP using the installed official Python SDK 1.x."""
from __future__ import annotations

import argparse
import asyncio
import json
from pathlib import Path
from typing import Annotated, Literal

from mcp.server.lowlevel import Server
from mcp.server.stdio import stdio_server
from mcp.types import CallToolResult, TextContent, Tool, ToolAnnotations
from pydantic import BaseModel, ConfigDict, Field, ValidationError


class StrictInput(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class ProfileInput(StrictInput):
    category: str | None = Field(default=None, max_length=64, description="Optional category from project profile; omit to list all")


class PageInput(StrictInput):
    offset: int = Field(default=0, ge=0, le=1_000_000, description="Zero-based offset for each returned issue/record page")
    limit: int = Field(default=30, ge=1, le=100, description="Maximum issue/record entries per page")


Rectangle = Annotated[list[int], Field(min_length=4, max_length=4)]


class GuiInput(StrictInput):
    before: str = Field(min_length=1, max_length=2048, description="Baseline PNG in configured GUI roots; absolute or project-relative path")
    after: str = Field(min_length=1, max_length=2048, description="Candidate PNG in configured GUI roots, with identical dimensions")
    rectangles: list[Rectangle] = Field(min_length=1, max_length=32, description="Protected [x,y,width,height] regions in source PNG pixels; right/bottom exclusive")


AssetPath = Annotated[str, Field(min_length=1, max_length=2048)]
AnimationName = Annotated[str, Field(min_length=1, max_length=256)]


class GeckoInput(PageInput):
    geometry: AssetPath = Field(description="Explicit geometry JSON file within allowed_asset_roots; absolute or project-relative")
    animation_files: list[AssetPath] | None = Field(default=None, max_length=8, description="Explicit animation JSON files paired with this model, not inferred by filename")
    texture: AssetPath | None = Field(default=None, description="Optional PNG texture paired with this model")
    required_animations: list[AnimationName] | None = Field(default=None, max_length=128, description="Animation names actually required by the chosen controller; omitted means not checked")


class SoundInput(PageInput):
    event_ids: list[AnimationName] | None = Field(default=None, min_length=1, max_length=100,
                                                description="Optional explicit namespace:event IDs; omit to scan local sounds.json resources")


class LibraryInput(PageInput):
    recipe_id: str | None = Field(default=None, min_length=1, max_length=96)
    category: str | None = Field(default=None, min_length=1, max_length=64)
    tags: list[Annotated[str, Field(min_length=1, max_length=64)]] | None = Field(default=None, max_length=8)


class RequirementInput(PageInput):
    spec: dict = Field(description="Requirement schema v1: id/category/goal/recipe_ids/inputs/acceptance/additional_mod_dependencies; validates the contract, not caller-declared evidence", max_length=64)


Coordinate = Annotated[float, Field(ge=-1e9, le=1e9, allow_inf_nan=False)]
Point = Annotated[list[Coordinate], Field(min_length=3, max_length=3)]
PositiveLength = Annotated[float, Field(ge=1e-6, le=1e6, allow_inf_nan=False)]


class RibbonRequest(StrictInput):
    operation: Literal['ribbon']
    points: list[Point] = Field(min_length=2, max_length=256, description="Existing sampled history, world/local blocks according to caller contract; no implicit timestamps")
    spacing: PositiveLength = 0.25
    max_gap: PositiveLength = 8.0
    uv_repeat_blocks: PositiveLength = 1.0
    half_width: PositiveLength = 0.05
    max_points: int = Field(default=1024, ge=2, le=2048)
    initial_up: Point = Field(default_factory=lambda: [0.0, 1.0, 0.0])


class BurstRequest(StrictInput):
    tick: int = Field(ge=0, le=2047)
    count: int = Field(ge=0, le=1_000_000, description="Additional particles per emitter at this tick; repeated ticks add")
    interval_ticks: int = Field(default=1, ge=1, le=2048, description="Ticks between occurrences")
    cycles: int = Field(default=1, ge=0, le=2048, description="Number of occurrences; 0 repeats through the observed window")
    probability: float = Field(default=1.0, ge=0, le=1, allow_inf_nan=False,
                               description="Independent probability per emitter and occurrence")


class EmitterRequest(StrictInput):
    operation: Literal['emitter_schedule']
    rate_per_tick: float = Field(ge=0, le=10000, allow_inf_nan=False)
    lifetime_ticks: int = Field(ge=1, le=2048)
    duration_ticks: int = Field(ge=1, le=2048)
    emitters: int = Field(default=1, ge=1, le=1024)
    initial_remainder: float = Field(default=0.0, ge=0, lt=1, allow_inf_nan=False)
    emission_mode: Literal['exact', 'stochastic'] = 'exact'
    seed: int = Field(default=0, ge=0, le=2147483647)
    bursts: list[BurstRequest] = Field(default_factory=list, max_length=256)
    quota_per_tick: int | None = Field(default=None, ge=0, le=1_000_000_000,
                                       description="Observed shared per-tick capacity only; no competition, clipping or reserveSpell simulation")


class VfxMathInput(StrictInput):
    request: Annotated[RibbonRequest | EmitterRequest, Field(discriminator='operation')]


SPECS = {
    "fh_get_project_profile": ("profile", ProfileInput, "Read Forbidden Hex Forge 1.20.1 baseline and category-specific production/export specifications. Does not contact editors or verify connectivity."),
    "fh_check_localization": ("localization", PageInput, "Compare en_us/zh_cn keys and format arguments separately for every discovered project namespace across main/generated resources. Reports duplicate language resources/source keys and static/runtime coverage separately."),
    "fh_audit_visual_resources": ("visual", PageInput, "Run existing project visual-resource checks in memory, including PNG decode, JSON model/texture references and item frame dimensions. Entity/altar semantics, Java registrations, sounds and game runtime remain unverified."),
    "fh_compare_gui_regions": ("gui", GuiInput, "Read-only exact pixel comparison within explicit protected GUI regions. Ignores hidden RGB at alpha zero. Reports actual text/font/scale fitting as not checked; does not edit images."),
    "fh_audit_geckolib_assets": ("gecko", GeckoInput, "Check an explicitly paired geometry/animation/PNG contract for bone hierarchy, clip inventory and basic supported numeric data. Expressions, unsupported formats, UV appearance and Forge runtime remain partial; no automatic asset pairing or editing."),
    "fh_audit_sound_resources": ("sounds", SoundInput, "Check project sounds.json file/event references, local subtitle keys and bounded Ogg Vorbis identification headers across source resource roots. Does not fully decode audio, listen, verify Java registration or grant usage rights."),
    "fh_get_development_library": ("library", LibraryInput, "Query original Forge development recipes using existing project APIs without additional mod dependencies. Compare source byte snapshots for the returned page; recipes are integration references, not installed or runtime-verified game features."),
    "fh_check_feature_requirements": ("requirements", RequirementInput, "Validate a feature requirement contract against known recipes, explicit input units and trigger/expected/verification criteria. Reject additional dependency mods. Caller-declared pass evidence is not verified; no feature is implemented."),
    "fh_preview_vfx_math": ("vfx_math", VfxMathInput, "Compute bounded offline ribbon subdivision/arc-length UV/transport frames, or exact/seeded-stochastic tick emission and interval/cycle/probability burst demand. No game files, rendering, real quota reservation or GPU performance verification."),
}


class OutputLimitError(ValueError):
    pass


class CleanupError(RuntimeError):
    pass


async def read_limited(stream, limit: int) -> bytes:
    chunks, size = [], 0
    while True:
        chunk = await stream.read(min(65536, limit - size + 1))
        if not chunk:
            return b"".join(chunks)
        size += len(chunk)
        if size > limit:
            raise OutputLimitError("QA output exceeded the configured bound")
        chunks.append(chunk)


async def discard_stream(stream) -> None:
    if stream is not None:
        while await stream.read(65536):
            pass


def close_process_transport(process) -> None:
    # asyncio.Process exposes no public pipe-close operation. Only close transports
    # owned by this child after its bounded cleanup failed; never touch other tasks.
    transport = getattr(process, "_transport", None)
    if transport is not None:
        transport.close()
    for stream in (process.stdout, process.stderr):
        pipe_transport = getattr(stream, "_transport", None)
        if pipe_transport is not None:
            pipe_transport.close()


async def stop_process(process, timeout=3) -> None:
    if process.returncode is None:
        try:
            process.kill()
        except ProcessLookupError:
            pass
    pending = [asyncio.create_task(discard_stream(process.stdout)),
               asyncio.create_task(discard_stream(process.stderr)),
               asyncio.create_task(process.wait())]
    try:
        # A killed process may still have paused PIPE transports. Drain their
        # buffered bytes while waiting, rather than awaiting process.wait alone.
        await asyncio.wait_for(asyncio.gather(*pending), timeout)
    except TimeoutError as error:
        close_process_transport(process)
        raise CleanupError("QA child cleanup exceeded 3 seconds; its owned pipes were closed. Inspect the configured QA runtime before retrying.") from error
    finally:
        for task in pending:
            if not task.done():
                task.cancel()
        await asyncio.gather(*pending, return_exceptions=True)


async def exchange_limited(process, request: bytes, timeout=60) -> tuple[bytes, bytes]:
    async def exchange():
        process.stdin.write(request)
        await process.stdin.drain()
        process.stdin.close()
        pending = [asyncio.create_task(read_limited(process.stdout, 2 * 1024 * 1024)),
                   asyncio.create_task(read_limited(process.stderr, 64 * 1024)),
                   asyncio.create_task(process.wait())]
        try:
            stdout, stderr, _ = await asyncio.gather(*pending)
            return stdout, stderr
        finally:
            for task in pending:
                if not task.done():
                    task.cancel()
            await asyncio.gather(*pending, return_exceptions=True)

    try:
        return await asyncio.wait_for(exchange(), timeout)
    except (TimeoutError, OutputLimitError, asyncio.CancelledError):
        await stop_process(process)
        raise


def tool_result(payload: dict, error=False) -> CallToolResult:
    return CallToolResult(content=[TextContent(type="text", text=json.dumps(payload, ensure_ascii=False))],
                          structuredContent=payload, isError=error)


def create_server(project_root: Path, profile: Path, qa_python: Path) -> Server:
    """Bind paths once at launch; tool arguments cannot choose programs or profiles."""
    server = Server("forbidden_hex_mcp")
    qa_script = Path(__file__).with_name("forbidden_hex_qa.py").resolve(strict=True)
    project_root = project_root.resolve(strict=True)
    profile = profile.resolve(strict=True)
    qa_python = qa_python.resolve(strict=True)
    if not profile.is_relative_to(project_root):
        raise ValueError("Project profile must resolve within project root")

    @server.list_tools()
    async def list_tools() -> list[Tool]:
        return [Tool(name=name, description=description, inputSchema=model.model_json_schema(),
                     outputSchema={"type": "object", "required": ["status", "summary"],
                                   "properties": {"status": {"type": "string"}, "summary": {"type": "string"}}},
                     annotations=ToolAnnotations(readOnlyHint=True, destructiveHint=False, idempotentHint=True, openWorldHint=False))
                for name, (_, model, description) in SPECS.items()]

    @server.call_tool(validate_input=False)
    async def call_tool(name: str, arguments: dict) -> CallToolResult:
        if name not in SPECS:
            return tool_result({"status": "error", "summary": "Unknown project tool"}, True)
        action, model, _ = SPECS[name]
        try:
            validated = model.model_validate(arguments)
        except ValidationError as error:
            return tool_result({"status": "error", "summary": "Invalid tool arguments; follow inputSchema and remove unknown fields.",
                                "errors": [{"location": list(item["loc"]), "type": item["type"], "message": item["msg"]} for item in error.errors()[:12]]}, True)
        try:
            process = await asyncio.create_subprocess_exec(
                str(qa_python), "-B", "-X", "utf8", str(qa_script), "--project-root", str(project_root),
                "--profile", str(profile), action, cwd=str(project_root),
                stdin=asyncio.subprocess.PIPE, stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.PIPE)
        except OSError:
            return tool_result({"status": "error", "summary": "Cannot start the configured QA Python; verify --qa-python and its isolated runtime."}, True)
        try:
            stdout, stderr = await exchange_limited(process, json.dumps(validated.model_dump()).encode("utf-8"))
        except CleanupError as error:
            return tool_result({"status": "error", "summary": str(error)}, True)
        except TimeoutError:
            return tool_result({"status": "error", "summary": "QA exceeded 60 seconds; inspect input size or isolate the failing resource before retrying."}, True)
        except OutputLimitError:
            return tool_result({"status": "error", "summary": "QA output exceeded 2 MiB stdout or 64 KiB stderr; reduce page limit or inspect an unusually large resource."}, True)
        except (OSError, BrokenPipeError):
            try:
                await stop_process(process)
            except CleanupError as error:
                return tool_result({"status": "error", "summary": str(error)}, True)
            return tool_result({"status": "error", "summary": "QA helper terminated before completing the request; verify the configured isolated QA runtime."}, True)
        try:
            payload = json.loads(stdout.decode("utf-8"))
        except (UnicodeError, ValueError):
            return tool_result({"status": "error", "summary": "QA helper did not produce valid JSON; verify the configured isolated QA runtime."}, True)
        if not isinstance(payload, dict) or payload.get("status") not in ("pass", "partial", "fail", "error") or "summary" not in payload:
            return tool_result({"status": "error", "summary": "QA helper returned an incomplete response; no validation claim can be made."}, True)
        expected_exit = 2 if payload["status"] == "error" else 1 if payload["status"] == "fail" else 0
        if process.returncode != expected_exit:
            return tool_result({"status": "error", "summary": "QA payload and exit status disagree; audit remains unverified.",
                                "exit_code": process.returncode}, True)
        if stderr:
            payload["execution_diagnostics"] = stderr.decode("utf-8", errors="replace")[:2000]
        return tool_result(payload, payload["status"] == "error")

    return server


async def run(args) -> None:
    server = create_server(args.project_root, args.profile, args.qa_python)
    async with stdio_server() as (read_stream, write_stream):
        await server.run(read_stream, write_stream, server.create_initialization_options())


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project-root", type=Path, required=True)
    parser.add_argument("--profile", type=Path, required=True)
    parser.add_argument("--qa-python", type=Path, required=True)
    asyncio.run(run(parser.parse_args()))


if __name__ == "__main__":
    main()
