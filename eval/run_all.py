"""Run every fetched candidate in every mode it supports. One failed variant does not stop the others,
but the script exits 1 if no variant produced results, so a green run always means real numbers.
Usage (from the repo root): run_all.py --models models --out results --server <llama-server>"""
import argparse, json, subprocess, sys
from pathlib import Path
ap = argparse.ArgumentParser(); ap.add_argument("--models", default="models"); ap.add_argument("--out", default="results")
ap.add_argument("--server"); ap.add_argument("--limit", type=int, default=0); a = ap.parse_args()
here = Path(__file__).resolve().parent
models = Path(a.models).resolve(); out = Path(a.out).resolve()   # absolute: run_eval must not depend on the cwd
server = str(Path(a.server).resolve()) if a.server else None
cands = json.loads((here / "candidates.json").read_text())["candidates"]
out.mkdir(parents=True, exist_ok=True)
ok = 0
for c in cands:
    if c["source"]["type"] == "pip": continue
    meta_p = models / f"{c['id']}.json"
    if not meta_p.exists() or "error" in json.loads(meta_p.read_text()):
        print(f"skip {c['id']} (not available)"); continue
    for mode in c["modes"]:
        v = f"{c['id']}__{mode}"
        cmd = [sys.executable, str(here / "run_eval.py"), "--gguf", str(models / f"{c['id']}.gguf"), "--variant", v, "--mode", mode, "--out", str(out)]
        if server: cmd += ["--server", server]
        if a.limit: cmd += ["--limit", str(a.limit)]
        print("run", v, flush=True)
        r = subprocess.run(cmd)
        log = out / f"{v}.server.log"
        if r.returncode:
            print(f"FAILED {v} (exit {r.returncode}); last lines of {log.name}:")
            if log.exists(): print("\n".join(log.read_text(errors="replace").splitlines()[-40:]))
        else: ok += 1
if ok == 0: sys.exit("no variant produced results")
