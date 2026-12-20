"""Optional: run Needle 3 (pip package cactus-needle) on commands.jsonl and write results in the same shape as run_eval.py.
Needle is a second engine, so adopting it needs the user's explicit approval (SPEC section 2 and phase 7).
The tools below only RECORD the call; nothing is executed. API as described on the model card
(needle.tool, needle.Needle(tools=[...]), agent.run(text)); not exercised in the authoring environment."""
import json, sys, argparse
from pathlib import Path
import evallib as E

def build_tools(needle, sink):
    pytype = {"string": "str", "int": "int", "boolean": "bool", "int_list": "list[int]"}
    fns = []
    for t in E.TOOLS:
        params = []
        for p in t["params"]:
            if p["name"] == "label": continue   # the app fills the label; Needle should not have to invent it
            ann = pytype[p["type"]]
            params.append(f"{p['name']}: {ann}" if p["required"] else f"{p['name']}: {ann} = None")
        params.sort(key=lambda s: "= None" in s)
        src = f"def {t['name']}({', '.join(params)}):\n    {t['description']!r}\n    _rec({t['name']!r}, locals())\n    return {{}}\n"
        ns = {"_rec": lambda n, kw: sink.append((n, {k: v for k, v in kw.items() if v is not None}))}
        exec(src, ns)
        fns.append(needle.tool(ns[t["name"]]))
    return fns

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default="results"); a = ap.parse_args()
    import needle
    sink = []
    agent = needle.Needle(tools=build_tools(needle, sink))
    Path(a.out).mkdir(exist_ok=True)
    rows = [json.loads(l) for l in (E.HERE / "commands.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()]
    with open(Path(a.out) / "needle3__needle.jsonl", "w", encoding="utf-8") as f:
        for r in rows:
            sink.clear(); rec = {"id": r["id"], "variant": "needle3__needle", "mode": "needle"}
            try:
                out = agent.run(r["text"])
                calls = list(sink)
                if not calls and isinstance(out, dict):  # fall back to the reported calls if the tools were not invoked
                    calls = [(c.get("name"), c.get("arguments", {})) for c in out.get("function_calls", [])]
                rec["message"] = {"tool_calls": [{"function": {"name": n, "arguments": a_}} for n, a_ in calls[:1]]}
            except Exception as e:
                rec["error"] = f"{type(e).__name__}: {e}"
            f.write(json.dumps(rec, ensure_ascii=False, default=str) + "\n")

if __name__ == "__main__": main()
