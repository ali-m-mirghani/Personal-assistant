"""Run every fetched candidate in every mode it supports. Failures are recorded and do not stop the others.
Usage: run_all.py --models models --out results --server <llama-server>"""
import argparse, json, subprocess, sys
from pathlib import Path
ap = argparse.ArgumentParser(); ap.add_argument("--models", default="models"); ap.add_argument("--out", default="results")
ap.add_argument("--server"); ap.add_argument("--limit", type=int, default=0); a = ap.parse_args()
here = Path(__file__).parent
cands = json.loads((here / "candidates.json").read_text())["candidates"]
Path(a.out).mkdir(parents=True, exist_ok=True)
for c in cands:
    if c["source"]["type"] == "pip": continue
    meta_p = Path(a.models) / f"{c['id']}.json"
    if not meta_p.exists() or "error" in json.loads(meta_p.read_text()):
        print(f"skip {c['id']} (not available)"); continue
    for mode in c["modes"]:
        v = f"{c['id']}__{mode}"
        cmd = [sys.executable, str(here / "run_eval.py"), "--gguf", str(Path(a.models) / f"{c['id']}.gguf"), "--variant", v, "--mode", mode, "--out", a.out]
        if a.server: cmd += ["--server", a.server]
        if a.limit: cmd += ["--limit", str(a.limit)]
        print("run", v, flush=True)
        r = subprocess.run(cmd, cwd=here)
        if r.returncode: print(f"FAILED {v} (exit {r.returncode}); see {a.out}/{v}.server.log")
