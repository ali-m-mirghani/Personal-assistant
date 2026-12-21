"""Fast offline guard for the eval code: the grammar builds, a perfect model scores 100%, a broken one is caught."""
import json, sys, tempfile
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
import evallib as E, score

rows = score.load_rows()
g = E.build_gbnf()
assert g.count("::=") >= 16 and "c-make-call" in g and "c_" not in g, "grammar looks wrong"

def perfect(r):
    if r["tool"] is None: return {"content": json.dumps({"reply": "ok"})}
    a = {k: (v[0] if isinstance(v, list) and v and isinstance(v[0], str) else v) for k, v in r["args"].items()}
    if r["tool"] in ("set_alarm", "set_timer"): a["label"] = "x"
    return {"content": json.dumps({"tool": r["tool"], "args": a}, ensure_ascii=False)}

def recs(fn): return [{"id": i, "mode": "json_gbnf", "message": fn(r)} for i, r in rows.items()]
m, f = score.score_variant(recs(perfect), rows)
assert m["all"]["tool_name"] == 1 and m["all"]["args"] == 1 and m["all"]["false_call"] == 0 and not f, ("perfect model not 100%", m["all"], f[:3])
m, _ = score.score_variant(recs(lambda r: {"content": json.dumps({"tool": "open_app", "args": {"app_name": "x"}})}), rows)
assert m["all"]["false_call"] == 1 and m["all"]["tool_name"] < .3, "always-open_app model should fail"
m, _ = score.score_variant(recs(lambda r: {"content": "nonsense"}), rows)
assert m["all"]["invalid"] == 1, "garbage should be invalid"
seen = {E.norm_text(r["text"]) for r in rows.values()}
for u, o in E.FEWSHOT:
    assert E.norm_text(u) not in seen, f"few-shot example leaks into the eval set: {u}"
    if "tool" in o: assert E.validate(o["tool"], o["args"]) is None, f"invalid few-shot: {u}"
assert "60" in E.system_json_gbnf() and "Examples:" in E.system_json_gbnf()
print("selftest OK")
