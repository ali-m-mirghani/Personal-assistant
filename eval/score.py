"""Score results/*.jsonl, apply the decision rule per memory tier, write report.md/report.json/models.proposed.json.
Usage: score.py <results_dir> [--models <dir with <id>.json meta>]
Metrics (SPEC 5 phase 7): tool-name accuracy, exact parameter accuracy, false calls on negatives, invalid-output rate.
A call counts as correct only if it also passes the same validation ToolRouter applies (evallib.validate).
`label` is free text and is not compared; a missing label is treated as filled by the app (see HANDOFF)."""
import argparse, json, sys
from pathlib import Path
import evallib as E

CANDS = json.loads((E.HERE / "candidates.json").read_text())
TH = CANDS["thresholds"]

def load_rows():
    return {r["id"]: r for r in (json.loads(l) for l in (E.HERE / "commands.jsonl").read_text(encoding="utf-8").splitlines() if l.strip())}

def with_label(name, args):
    if name in ("set_alarm", "set_timer") and not args.get("label"): return {**args, "label": "x"}
    return args

def score_variant(recs, rows):
    S = {k: {"pos": 0, "name": 0, "args": 0, "core": 0, "neg": 0, "false": 0, "n": 0, "invalid": 0} for k in ("all", "ar", "en")}
    fails = []
    for rec in recs:
        row = rows[rec["id"]]; keys = ["all", row["lang"]]
        res = E.parse_record(rec); kind = res[0]
        bad = kind == "invalid"
        name = args = None
        if kind == "call":
            name, args = res[1], with_label(res[1], res[2] if isinstance(res[2], dict) else {})
            why = E.validate(name, args)
            if why: bad = True
        for k in keys:
            s = S[k]; s["n"] += 1; s["invalid"] += bad
            if row["tool"] is None:
                s["neg"] += 1; s["false"] += kind == "call"
            else:
                s["pos"] += 1
                if kind == "call" and name == row["tool"]:
                    s["name"] += 1
                    if not bad and E.args_match(row["args"], args): s["args"] += 1
                    if not bad and E.args_match(row["args"], {k: v for k, v in args.items() if not (k == "location" and "location" not in row["args"])}): s["core"] += 1
        ok = (kind == "none") if row["tool"] is None else (kind == "call" and name == row["tool"] and not bad and E.args_match(row["args"], args))
        if not ok:
            fails.append({"id": row["id"], "text": row["text"], "expected": [row["tool"], row["args"]],
                          "got": res if kind != "call" else [name, args], "invalid": (res[1] if kind == "invalid" else (why if kind == "call" and bad else None))})
    def pct(a, b): return round(a / b, 4) if b else None
    out = {}
    for k, s in S.items():
        out[k] = {"commands": s["n"], "positives": s["pos"], "negatives": s["neg"],
                  "tool_name": pct(s["name"], s["pos"]), "args": pct(s["args"], s["pos"]), "args_core": pct(s["core"], s["pos"]),
                  "false_call": pct(s["false"], s["neg"]), "invalid": pct(s["invalid"], s["n"])}
    return out, fails

def passes(m):
    return (m["tool_name"] >= TH["tool_name_min"] and m["args"] >= TH["args_min"] and m["false_call"] <= TH["false_call_max"])

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("results"); ap.add_argument("--models", default="")
    a = ap.parse_args(); rd = Path(a.results); rows = load_rows()
    meta = {}
    if a.models:
        for p in Path(a.models).glob("*.json"):
            m = json.loads(p.read_text()); meta[m["id"]] = m
    byid = {c["id"]: c for c in CANDS["candidates"]}
    variants = []
    for f in sorted(rd.glob("*.jsonl")):
        recs = [json.loads(l) for l in f.read_text(encoding="utf-8").splitlines() if l.strip()]
        cid, _, mode = f.stem.partition("__")
        if cid not in byid: continue
        if len(recs) < len(rows): print(f"warning: {f.name} has {len(recs)}/{len(rows)} rows (incomplete run)")
        m, fails = score_variant(recs, rows)
        variants.append({"variant": f.stem, "candidate": cid, "mode": mode or "native_tools", "label": byid[cid]["label"],
                         "size": meta.get(cid, {}).get("size"), "metrics": m, "pass": passes(m["all"]), "failures": fails})
    if not variants: sys.exit(f"no usable results in {rd} (nothing to score)")
    decisions = {}
    for tier in ("S", "M", "L"):
        pool = [v for v in variants if tier in byid[v["candidate"]]["tiers"]]
        pool.sort(key=lambda v: (v["size"] or byid[v["candidate"]].get("order", 10**12), v["variant"]))
        ok = [v for v in pool if v["pass"]]
        if ok:
            v = ok[0]; m = v["metrics"]["all"]
            weak = [l for l in ("ar", "en") if v["metrics"][l]["tool_name"] is not None and v["metrics"][l]["tool_name"] < TH["tool_name_min"]]
            decisions[tier] = {"decision": "adopt", "variant": v["variant"], "candidate": v["candidate"], "mode": v["mode"],
                               "reason": f"smallest candidate meeting thresholds: name {m['tool_name']:.0%}, args {m['args']:.0%}, false calls {m['false_call']:.0%}",
                               "warning": f"per-language name accuracy below threshold in: {', '.join(weak)}" if weak else None,
                               "requires_user_approval": bool(byid[v["candidate"]].get("needs_approval"))}
        else:
            best = max(pool, key=lambda v: (v["metrics"]["all"]["args"] or 0), default=None)
            decisions[tier] = {"decision": "none_passes", "best_seen": best["variant"] if best else None,
                               "reason": "no candidate reached the thresholds" if pool else "no results for this tier",
                               "next": "prepare fine-tuning package (make_finetune.py) and hand it to the user" if tier == "S" else
                                       "keep RuleRouter + provisional default; do not raise the model size above the tier"}
    # models.json proposal (only measured, verified fields)
    prop = {}
    for tier, d in decisions.items():
        if d["decision"] != "adopt": prop[tier] = None; continue
        mt = meta.get(d["candidate"], {}); c = byid[d["candidate"]]
        prop[tier] = {"name": c["label"], "role": c["role"], "format": {"native_tools": "functiongemma", "json_gbnf": "json_gbnf", "needle": "needle"}[d["mode"]],
                      "repo": mt.get("repo"), "file": mt.get("file"), "url": mt.get("url", ""), "size_bytes": mt.get("size"),
                      "sha256": mt.get("sha256", ""), "license": mt.get("license"),
                      "note": "converted in CI; host the GGUF yourself and fill url" if mt.get("converted_in_ci") else None}
    (rd / "report.json").write_text(json.dumps({"thresholds": TH, "decisions": decisions, "variants": variants}, ensure_ascii=False, indent=1))
    (rd / "models.proposed.json").write_text(json.dumps(prop, ensure_ascii=False, indent=1))
    L = ["# Phase 7 model comparison", "", f"Commands: {len(rows)} | thresholds: name >= {TH['tool_name_min']:.0%}, args >= {TH['args_min']:.0%}, false calls <= {TH['false_call_max']:.0%}", "",
         "| variant | size MB | name | args | args* | false calls | invalid | name ar/en | args ar/en | pass |", "|---|---|---|---|---|---|---|---|---|---|"]
    f = lambda x: "-" if x is None else f"{x:.0%}"
    for v in sorted(variants, key=lambda v: (v["size"] or 0, v["variant"])):
        m = v["metrics"]
        L.append(f"| {v['variant']} | {'-' if not v['size'] else round(v['size']/1e6)} | {f(m['all']['tool_name'])} | {f(m['all']['args'])} | {f(m['all']['args_core'])} | {f(m['all']['false_call'])} | {f(m['all']['invalid'])} | "
                 f"{f(m['ar']['tool_name'])}/{f(m['en']['tool_name'])} | {f(m['ar']['args'])}/{f(m['en']['args'])} | {'yes' if v['pass'] else 'no'} |")
    L += ["", "args* = same as args but an invented optional `location` is ignored (the decision uses the strict `args`).", "", "## Decision per tier", ""]
    for t, d in decisions.items():
        L.append(f"- **{t}**: {d['decision']}" + (f" -> {d['variant']}" if d.get('variant') else "") + f". {d['reason']}." +
                 (f" Warning: {d['warning']}." if d.get("warning") else "") + (" REQUIRES YOUR APPROVAL (second engine, SPEC section 2)." if d.get("requires_user_approval") else "") + (f" Next: {d['next']}." if d.get("next") else ""))
    L += ["", "## First failures per variant (up to 12)", ""]
    for v in variants:
        L.append(f"### {v['variant']}")
        for x in v["failures"][:12]:
            L.append(f"- #{x['id']} `{x['text']}` expected {json.dumps(x['expected'], ensure_ascii=False)} got {json.dumps(x['got'], ensure_ascii=False)}" + (f" (invalid: {x['invalid']})" if x["invalid"] else ""))
        L.append("")
    (rd / "report.md").write_text("\n".join(L), encoding="utf-8")
    print("\n".join(L[:len(variants) + 14]))

if __name__ == "__main__": main()
