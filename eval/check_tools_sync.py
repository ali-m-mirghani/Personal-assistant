"""Fail if eval/tools.json drifts from ToolSchemas.kt (names, parameters, required flags) or commands.jsonl is malformed."""
import json, re, sys
from pathlib import Path
root = Path(__file__).resolve().parents[1]
kt = next(root.rglob("ToolSchemas.kt")).read_text(encoding="utf-8")
tools = json.loads((root / "eval/tools.json").read_text(encoding="utf-8"))
blocks = re.split(r"\n\s*ToolSchema\(", kt)[1:]
kt_tools = {}
for b in blocks:
    name = re.match(r'\s*"(\w+)"', b).group(1)
    params = {}
    for m in re.finditer(r'(?:str|int)\("(\w+)"([^)]*)\)|ParamSpec\("(\w+)"[^)]*?(required\s*=\s*(?:true|false))?[^)]*\)', b):
        n = m.group(1) or m.group(3)
        rest = m.group(0)
        params[n] = "required = false" not in rest
    kt_tools[name] = params
errs = []
if set(kt_tools) != {t["name"] for t in tools}: errs.append(f"tool names differ: {sorted(kt_tools)} vs {sorted(t['name'] for t in tools)}")
for t in tools:
    k = kt_tools.get(t["name"])
    if k is None: continue
    j = {p["name"]: p["required"] for p in t["params"]}
    if k != j: errs.append(f"{t['name']}: kotlin {k} vs json {j}")
rows = [json.loads(l) for l in (root / "eval/commands.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()]
names = {t["name"] for t in tools}
pos = [r for r in rows if r["tool"]]; neg = [r for r in rows if not r["tool"]]
ar = [r for r in rows if r["lang"] == "ar"]; en = [r for r in rows if r["lang"] == "en"]
eg = [r for r in rows if r["dialect"] == "eg"]
if len(rows) < 100: errs.append(f"only {len(rows)} commands (need >= 100)")
if len(neg) < 20: errs.append(f"only {len(neg)} negatives (need >= 20)")
if len(eg) < 20: errs.append(f"only {len(eg)} Egyptian commands (need >= 20)")
if not (40 <= len(ar) <= 60 and 40 <= len(en) <= 60): errs.append(f"language split ar={len(ar)} en={len(en)}")
if len({r["id"] for r in rows}) != len(rows): errs.append("duplicate ids")
for r in pos:
    if r["tool"] not in names: errs.append(f"#{r['id']} unknown tool {r['tool']}")
print(f"commands={len(rows)} ar={len(ar)} en={len(en)} egyptian={len(eg)} negatives={len(neg)} tools={len(tools)}")
if errs: print("\n".join(errs)); sys.exit(1)
print("tools.json and commands.jsonl OK")
