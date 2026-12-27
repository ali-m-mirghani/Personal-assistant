"""Compare the current single prompt with a two-step one (accuracy and time).
Usage: python eval/two_step.py --gguf model.gguf [--threads 2] [--limit N]"""
import argparse, json, statistics, subprocess, sys, time, urllib.request
from pathlib import Path
import evallib as E, score, run_eval as R

NAMES = [t["name"] for t in E.TOOLS]
STEP1 = ("You are Anvo, a brief phone assistant. If the user gives a phone command, pick one tool. "
         "For greetings, questions and chat, reply briefly in the user's language (Modern Standard Arabic for Arabic).\nTools:\n"
         + "\n".join(f'{t["name"]} - {t["description"]}' for t in E.TOOLS)
         + '\nOutput JSON only: {"tool": <name>} or {"reply": <short text>}.\n'
         'Examples:\nUser: رن على خالي\nOutput: {"tool": "make_call"}\n'
         'User: put a 3 minute countdown\nOutput: {"tool": "set_timer"}\n'
         'User: مساء النور\nOutput: {"reply": "مساء الخير."}\n/no_think')
G1 = ('root ::= "{\\"tool\\": \\"" name "\\"}" | "{\\"reply\\": \\"" [^"\\\\\\n]{1,120} "\\"}"\n'
      "name ::= " + " | ".join(f'"{n}"' for n in NAMES) + "\n")

def step2(name):
    head = E.RULES  # same rules as today, one tool only
    return (head + "\nTool:\n" + E._sig(E.BY_NAME[name])
            + f'\nOutput exactly one JSON object: {{"tool": "{name}", "args": {{...}}}}\n/no_think')

def grammar2(name):
    rule = "c-" + name.replace("_", "-")
    lines = [l for l in E.build_gbnf().splitlines() if not l.startswith(("root ", "call ", "reply ", "c-")) or l.startswith(rule + " ")]
    return f"root ::= {rule}\n" + "\n".join(lines) + "\n"

def ask(base, system, grammar, text, slot):
    body = {"messages": [{"role": "system", "content": system}, {"role": "user", "content": text}], "grammar": grammar,
            "temperature": 0, "max_tokens": 200, "cache_prompt": True, "id_slot": slot,
            "chat_template_kwargs": {"enable_thinking": False}}
    t = time.time()
    msg = R.post(base + "/v1/chat/completions", body, 600)["choices"][0]["message"]
    return msg, time.time() - t

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--gguf", required=True); ap.add_argument("--server"); ap.add_argument("--threads", type=int, default=2)
    ap.add_argument("--limit", type=int, default=0); ap.add_argument("--port", type=int, default=8089)
    a = ap.parse_args()
    if not Path(a.gguf).is_file(): sys.exit(f"model not found: {a.gguf}")
    log = open("two_step_server.log", "w")
    srv = subprocess.Popen(R.find_server(a.server) + ["-m", a.gguf, "--port", str(a.port), "-c", "6144", "-np", "3",
                           "-t", str(a.threads), "--jinja"], stdout=log, stderr=subprocess.STDOUT)
    base = f"http://127.0.0.1:{a.port}"
    try:
        for _ in range(300):
            if srv.poll() is not None: sys.exit("server stopped; see two_step_server.log")
            try: urllib.request.urlopen(base + "/health", timeout=2); break
            except Exception: time.sleep(1)
        else: sys.exit("server not ready")
        full, gfull = E.system_json_gbnf(), E.build_gbnf()
        report = []
        # every answer is saved at once; running the same command again continues from here
        saved = Path(f"two_step_progress_{Path(a.gguf).stem}_t{a.threads}.jsonl")
        done = {}
        if saved.exists():
            for line in saved.read_text(encoding="utf-8").splitlines():
                try: d = json.loads(line); done[(d["set"], d["way"], d["text"])] = d
                except Exception: pass  # a line cut off when the app was killed
            if done: print(f"continuing: {len(done)} answers already saved")
        out = saved.open("a", encoding="utf-8")
        out.write("\n")
        for setname in ("commands.jsonl", "routing.jsonl"):
            rows = [json.loads(l) for l in (E.HERE / setname).read_text(encoding="utf-8").splitlines() if l.strip()]
            if a.limit: rows = rows[:a.limit]
            byid = {r["id"]: r for r in rows}
            for way in ("current", "two_step"):
                recs, chat_t, cmd_t = [], [], []
                for i, r in enumerate(rows, 1):
                    rec = {"id": r["id"], "mode": "json_gbnf"}
                    old = done.get((setname, way, r["text"]))
                    if old:
                        recs.append(old); (chat_t if r["tool"] is None else cmd_t).append(old["secs"]); continue
                    try:
                        if way == "current": msg, secs = ask(base, full, gfull, r["text"], 0)
                        else:
                            msg, secs = ask(base, STEP1, G1, r["text"], 1)
                            tool = json.loads(msg["content"]).get("tool")
                            if tool:
                                msg, more = ask(base, step2(tool), grammar2(tool), r["text"], 2); secs += more
                        rec["message"] = msg; rec["secs"] = secs
                        (chat_t if r["tool"] is None else cmd_t).append(secs)
                    except Exception as e: rec["error"] = f"{type(e).__name__}: {e}"
                    recs.append(rec)
                    if "secs" in rec:  # errors are not saved, so they are tried again next time
                        out.write(json.dumps({"set": setname, "way": way, "text": r["text"], **rec}, ensure_ascii=False) + "\n"); out.flush()
                    print(f"\r{setname} {way} {i}/{len(rows)}   ", end="", flush=True)
                m = score.score_variant(recs, byid)[0]["all"]
                med = lambda x: f"{statistics.median(x):.1f}s" if x else "-"
                pct = lambda x: "-" if x is None else f"{x:.0%}"
                report.append(f"{setname:15} {way:9} tool {pct(m['tool_name'])} args {pct(m['args'])} "
                              f"false {pct(m['false_call'])} invalid {pct(m['invalid'])} | chat {med(chat_t)} cmd {med(cmd_t)}")
        text = "\n".join(report)
        Path("two_step_report.txt").write_text(text + "\n")
        print("\n" + text)
    finally:
        srv.terminate()

if __name__ == "__main__": main()
