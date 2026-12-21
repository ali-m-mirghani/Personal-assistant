"""Run one GGUF over commands.jsonl through llama-server (temperature 0) and save the raw replies.
Usage: run_eval.py --gguf f.gguf --variant id__mode --mode json_gbnf|native_tools --out results/
Accuracy only; speed and memory are measured on the phone (phase 8), not here."""
import argparse, json, os, shutil, subprocess, sys, time, urllib.request
from pathlib import Path
import evallib as E

def find_server(explicit):
    if explicit: return [explicit]
    for n in ("llama-server", "bin/llama-server"):
        p = shutil.which(n) or (n if os.path.exists(n) else None)
        if p: return [p]
    if shutil.which("llama"): return [shutil.which("llama"), "serve"]  # newer single-binary layout
    sys.exit("llama-server not found")

def post(url, body, timeout=120):
    req = urllib.request.Request(url, json.dumps(body).encode(), {"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r: return json.loads(r.read())

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--gguf", required=True); ap.add_argument("--variant", required=True)
    ap.add_argument("--mode", required=True, choices=["json_gbnf", "native_tools"])
    ap.add_argument("--out", default="results"); ap.add_argument("--server"); ap.add_argument("--port", type=int, default=8089)
    ap.add_argument("--threads", type=int, default=os.cpu_count() or 2); ap.add_argument("--limit", type=int, default=0)
    a = ap.parse_args()
    rows = [json.loads(l) for l in (E.HERE / "commands.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()]
    if a.limit: rows = rows[:a.limit]
    if not Path(a.gguf).is_file(): sys.exit(f"model file not found: {a.gguf}")
    cmd = find_server(a.server) + ["-m", a.gguf, "--port", str(a.port), "-c", "2048", "-t", str(a.threads), "--jinja"]
    Path(a.out).mkdir(parents=True, exist_ok=True)
    log = open(Path(a.out) / f"{a.variant}.server.log", "w")
    srv = subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT)
    base = f"http://127.0.0.1:{a.port}"
    try:
        for _ in range(240):
            if srv.poll() is not None:
                log.flush(); tail = Path(log.name).read_text(errors="replace").splitlines()[-40:]
                sys.exit(f"server exited early (code {srv.returncode}); cmd: {' '.join(cmd)}\n" + "\n".join(tail))
            try:
                urllib.request.urlopen(base + "/health", timeout=2); break
            except Exception: time.sleep(1)
        else: sys.exit("server did not become ready")
        grammar = E.build_gbnf() if a.mode == "json_gbnf" else None
        system = E.system_json_gbnf() if a.mode == "json_gbnf" else E.system_native()
        out = open(Path(a.out) / f"{a.variant}.jsonl", "w", encoding="utf-8")
        for r in rows:
            body = {"messages": [{"role": "system", "content": system}, {"role": "user", "content": r["text"]}],
                    "temperature": 0, "seed": 0, "max_tokens": 200, "cache_prompt": True,
                    "chat_template_kwargs": {"enable_thinking": False}}
            if grammar: body["grammar"] = grammar
            else: body.update(tools=E.openai_tools(), tool_choice="auto", stop=["<end_function_call>"])
            rec = {"id": r["id"], "variant": a.variant, "mode": a.mode}
            t0 = time.time()
            try: rec["message"] = post(base + "/v1/chat/completions", body)["choices"][0]["message"]
            except Exception as e: rec["error"] = f"{type(e).__name__}: {e}"
            rec["seconds"] = round(time.time() - t0, 2)
            out.write(json.dumps(rec, ensure_ascii=False) + "\n"); out.flush()
        out.close()
    finally:
        srv.terminate()
        try: srv.wait(10)
        except Exception: srv.kill()

if __name__ == "__main__": main()
