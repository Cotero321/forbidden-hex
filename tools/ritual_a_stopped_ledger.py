"""Extract the stopped world's ritual ledger directly from the anvil region."""
import argparse
import io
import json
from pathlib import Path
import struct
import sys
import zlib
import gzip


def read_chunk(world, x, z):
    cx, cz = x // 16, z // 16
    region = world / "region" / f"r.{cx // 32}.{cz // 32}.mca"
    index = (cx % 32) + (cz % 32) * 32
    with region.open("rb") as stream:
        stream.seek(index * 4)
        location = stream.read(4)
        sector = int.from_bytes(location[:3], "big")
        if not sector or not location[3]:
            raise ValueError(f"Chunk {cx}, {cz} missing from {region}")
        stream.seek(sector * 4096)
        length, compression = struct.unpack(">IB", stream.read(5))
        payload = stream.read(length - 1)
    decompression = {1: gzip.decompress, 2: zlib.decompress, 3: bytes}
    return decompression[compression](payload)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("world", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--pydeps", required=True, type=Path)
    parser.add_argument("--expect", required=True, choices=("legacy", "current", "cleared"))
    args = parser.parse_args()
    sys.path.insert(0, str(args.pydeps))
    import nbtlib

    def block_at(x, y, z):
        chunk = nbtlib.File.parse(io.BytesIO(read_chunk(args.world, x, z)))
        return next(b for b in chunk["block_entities"] if (b["x"], b["y"], b["z"]) == (x, y, z))

    core = block_at(8, -60, 8)
    altar = block_at(18, -60, 18)
    fruit_slots = [block_at(5, -60, 8), block_at(8, -60, 11)]
    run = core.get("Run")
    if args.expect == "cleared":
        assert run is None and "Center" in core, core
    else:
        assert run is not None and int(run["Stage"]) == 1 and int(run["Second"]) == 0, core
        assert int(run["Succeeds"]) == 1 and "no_offering" in run["Holds"], run
        assert ("BillingVersion" in run) == (args.expect == "current"), run
        if args.expect == "current":
            assert int(run["PaidHalfUnits"]) == 40, run
    args.output.write_text(json.dumps({
        "core_snbt": core.snbt(),
        "altar_snbt": altar.snbt(),
        "fruit_slots_snbt": [slot.snbt() for slot in fruit_slots],
    }, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
