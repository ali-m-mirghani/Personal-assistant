"""Writes the size and SHA-256 of your command model into models.json. Run from the project folder."""
import hashlib, json, pathlib, re, sys
f = pathlib.Path("/sdcard/Download/anvo-fg-en-q8.gguf")
if not f.is_file() or f.stat().st_size < 200_000_000: sys.exit("STOP: model file is missing or incomplete")
h = hashlib.sha256()
with f.open("rb") as src:
    for block in iter(lambda: src.read(1 << 20), b""): h.update(block)
p = pathlib.Path("app/src/main/assets/models.json")
s = p.read_text(encoding="utf-8")
a, b = s.index('"S": {'), s.index('"M": {')
row = re.sub(r'"size_bytes": \d+', f'"size_bytes": {f.stat().st_size}', s[a:b])
row = re.sub(r'"sha256": "[0-9a-f]*"', f'"sha256": "{h.hexdigest()}"', row)
p.write_text(s[:a] + row + s[b:], encoding="utf-8")
json.loads(p.read_text(encoding="utf-8"))
print("OK", f.stat().st_size, h.hexdigest())
