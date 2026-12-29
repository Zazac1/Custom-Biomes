"""Confirm climate samples, positive generated chunks and the unchanged source of a copy."""
import hashlib
import json
from pathlib import Path
import re
import sys
import zipfile

slug = sys.argv[1]
assert re.fullmatch(r"climate-[a-z_]+-[0-9a-f]{8}", slug)
root = Path(__file__).resolve().parents[1]
profile = root / ("run-smoke-core-" + slug)
assert profile.resolve().parent == root
data = json.loads((profile / "climate.json").read_text())
assert len(data) == 3 and data[1] == data[2]
assert data[0]["samples"] != data[1]["samples"]
assert data[0]["source"] == data[1]["source"]
assert [item["seed"] for item in data] == [58321, -90731, -90731]
for item, world in zip(data, ("Alpine", "Frost", "Echo")):
    folder = profile / "saves" / ("CB-" + world)
    assert (folder / "level.dat").is_file()
    assert item["source"]["type"] == "minecraft:multi_noise"
    assert len(item["chunks"]) == 4
    for chunk in item["chunks"]:
        x, z = chunk["x"], chunk["z"]
        path = folder / "dimensions/minecraft/overworld/region" / f"r.{x // 32}.{z // 32}.mca"
        with path.open("rb") as stream:
            stream.seek(4 * (x % 32 + 32 * (z % 32)))
            assert int.from_bytes(stream.read(4), "big") != 0
        assert chunk["cells"] == 1536
        bits = int.from_bytes(bytes.fromhex(chunk["mask"]), "little")
        assert chunk["project"] == bits.bit_count()
    assert all(0 < c["project"] < c["cells"] for c in item["chunks"][2:])
    print(world, item["seed"], item["samples"], [c["project"] for c in item["chunks"]])

def sha(data):
    return hashlib.sha256(data).hexdigest()

original = profile / "saves/CB-Frost"
with zipfile.ZipFile(next((profile / "backups").glob("*_CB-Frost.zip"))) as z:
    backup = {n.split("/", 1)[1]: sha(z.read(n)) for n in z.namelist()}
    assert backup == {p.relative_to(original).as_posix(): sha(p.read_bytes())
                      for p in original.rglob("*") if p.is_file() and p.name != "session.lock"}
with zipfile.ZipFile(next((profile / "backups").glob("*_CB-Echo.zip"))) as z:
    copied = {n.split("/", 1)[1]: sha(z.read(n)) for n in z.namelist() if n.endswith(".mca")}
    assert copied and copied == {n: v for n, v in backup.items() if n.endswith(".mca")}
print("PASS", len(backup), "original files unchanged,", len(copied), "region files identical before reopen")
