"""Download (or convert) the GGUF files of the candidates and record repo, file, size and SHA-256.
Usage: fetch_models.py <out_dir> [--only id,id] [--llama-cpp <dir>]
Writes <out_dir>/<id>.gguf and <out_dir>/<id>.json (meta, or {"error": ...} when unavailable).
Nothing is invented: a repo or file that does not exist is reported, and the candidate is skipped."""
import argparse, hashlib, json, subprocess, sys, shutil
from pathlib import Path
from huggingface_hub import HfApi, hf_hub_download, snapshot_download

def sha256(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""): h.update(chunk)
    return h.hexdigest()

def license_of(api, repo):
    try:
        info = api.model_info(repo)
        return (info.card_data.get("license") if info.card_data else None) or "unknown"
    except Exception as e:
        return f"unknown ({type(e).__name__})"

def fetch_hf(api, c, out):
    tried = []
    for repo in c["source"]["repos"]:
        try: files = [f for f in api.list_repo_files(repo) if f.lower().endswith(".gguf") and "mmproj" not in f.lower()]
        except Exception as e:
            tried.append(f"{repo}: {type(e).__name__}"); continue
        for pat in c["source"]["patterns"]:
            hit = sorted(f for f in files if pat.lower() in f.lower() and "-of-" not in f)
            if hit:
                path = hf_hub_download(repo, hit[0], local_dir=out / "_dl")
                dst = out / f"{c['id']}.gguf"; shutil.copyfile(path, dst)
                return {"repo": repo, "file": hit[0], "url": f"https://huggingface.co/{repo}/resolve/main/{hit[0]}",
                        "license": license_of(api, repo)}, dst
        tried.append(f"{repo}: no file matching {c['source']['patterns']}")
    raise RuntimeError("; ".join(tried) or "no repo")

def fetch_convert(api, c, out, llama):
    repo = c["source"]["repo"]
    d = snapshot_download(repo, local_dir=out / "_src" / c["id"])
    dst = out / f"{c['id']}.gguf"
    subprocess.run([sys.executable, str(Path(llama) / "convert_hf_to_gguf.py"), d, "--outfile", str(dst),
                    "--outtype", c["source"]["outtype"]], check=True)
    return {"repo": repo, "file": dst.name, "url": "", "converted_in_ci": True, "license": license_of(api, repo)}, dst

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("out"); ap.add_argument("--only", default="")
    ap.add_argument("--llama-cpp", default="llama.cpp"); a = ap.parse_args()
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    cands = json.loads((Path(__file__).parent / "candidates.json").read_text())["candidates"]
    only = set(filter(None, a.only.split(",")))
    api = HfApi()
    for c in cands:
        if only and c["id"] not in only: continue
        if c.get("skip") and c["id"] not in only: continue
        try:
            meta, dst = fetch_hf(api, c, out) if c["source"]["type"] == "hf" else fetch_convert(api, c, out, a.llama_cpp)
            meta.update(size=dst.stat().st_size, sha256=sha256(dst), id=c["id"])
            print(f"OK   {c['id']}: {meta['repo']}/{meta['file']} {meta['size']/1e6:.0f} MB {meta['license']}")
        except Exception as e:
            meta = {"id": c["id"], "error": f"{type(e).__name__}: {e}"[:400]}
            print(f"FAIL {c['id']}: {meta['error']}")
        (out / f"{c['id']}.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1))
    shutil.rmtree(out / "_dl", ignore_errors=True); shutil.rmtree(out / "_src", ignore_errors=True)

if __name__ == "__main__": main()
