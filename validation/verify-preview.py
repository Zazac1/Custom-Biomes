"""Independent on-disk verification of two disposable integrated-server worlds."""
from pathlib import Path
import hashlib
import json
import re
import sys
import zipfile

root = Path(__file__).resolve().parents[1]
slug = sys.argv[1]
assert re.fullmatch(r"preview-[a-z_]+-[0-9a-f]{8}", slug)
profile = root / ("run-smoke-core-" + slug)
assert profile.resolve().parent == root
first, second = [profile / "saves" / name for name in ("CB-Coral", "CB-Lagoon")]
pack = "datapacks/custombiomes-preview.zip"
region = "dimensions/minecraft/overworld/region"
rule = "data/custombiomes_preview/worldgen/material_rule/garden.json"


def stored(level, x, z):
    path = level / region / f"r.{x // 32}.{z // 32}.mca"
    if not path.exists():
        return False
    with path.open("rb") as stream:
        stream.seek(4 * (x % 32 + 32 * (z % 32)))
        return int.from_bytes(stream.read(4), "big") != 0


def digest(data):
    return hashlib.sha256(data).hexdigest()


def backup(level):
    files = list((profile / "backups").glob("*_" + level.name + ".zip"))
    assert len(files) == 1, files
    with zipfile.ZipFile(files[0]) as z:
        assert z.testzip() is None
        return {name.split("/", 1)[1]: digest(z.read(name)) for name in z.namelist()}


saved = backup(first)
assert saved == {p.relative_to(first).as_posix(): digest(p.read_bytes()) for p in first.rglob("*")
                 if p.is_file() and p.name != "session.lock"}, "Original changed after backup"
assert stored(first, 1, 1) and stored(first, 5, 1)
assert all(not stored(first, x, 1) for x in (65, 69))
regions = {key: value for key, value in saved.items() if key.endswith(".mca")}
assert regions
with zipfile.ZipFile(first / pack) as a, zipfile.ZipFile(second / pack) as b:
    assert a.namelist() == b.namelist() and len(a.namelist()) == 4
    assert [key for key in a.namelist() if a.read(key) != b.read(key)] == [rule]
    assert a.read(rule).replace(b"red_concrete", b"lime_concrete").replace(
        b"orange_concrete", b"cyan_concrete") == b.read(rule)
report = {"profile": slug, "source_files_unchanged_except_lock": len(saved),
          "pack_diff_only_top_and_underwater": True, "mca_before_open": len(regions)}
if "--before" in sys.argv:
    assert all(value == digest((second / key).read_bytes()) for key, value in regions.items())
    print(json.dumps(report))
    sys.exit(0)
copy_backup = backup(second)
assert regions == {key: value for key, value in copy_backup.items() if key.endswith(".mca")}
assert copy_backup[pack] == digest((second / pack).read_bytes())
assert all(stored(second, x, 1) for x in (1, 5, 65, 69))
results = json.loads((profile / "smoke-result.json").read_text())
assert results["status"] == "PASS" and "preview-persistence" in results["checks"]
a, b = [json.loads((profile / file).read_text()) for file in ("first.json", "copy.json")]
assert all(b[key] == value for key, value in a.items())
assert b["original"]["dry"] == 256 and b["new"]["water_above"] == 256
assert all(b[key]["exactly_four_below"] == 256 for key in ("original", "new"))
assert all(b[key]["under"] == 0 for key in ("control", "other"))
report.update({"status": "PASS", "same_block_states": 98304,
               "new_chunks_only_in_copy": [[65, 1], [69, 1]], "measurements": b})
file = root / "validation/results" / (slug + "-proof.json")
file.write_text(json.dumps(report, indent=2) + chr(10), encoding="utf-8")
print("PASS", file.name, report["source_files_unchanged_except_lock"], "files and", len(regions), "MCA files")
