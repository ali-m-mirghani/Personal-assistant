"""Writes the golden files that the Kotlin unit tests compare against.

GrammarBuilder.kt must produce exactly build_gbnf(), and LocalPrompts.kt must produce exactly
system_json_gbnf() for the fixed clock NOW, so the numbers measured in phase 7 still apply in the app.
Run after any change to tools.json or to the prompt in evallib.py:  python3 eval/make_goldens.py
"""
from pathlib import Path
import evallib

OUT = Path(__file__).resolve().parent.parent / "app/src/test/resources/anvo"
OUT.mkdir(parents=True, exist_ok=True)
(OUT / "golden_gbnf.txt").write_text(evallib.build_gbnf(), encoding="utf-8")
(OUT / "golden_system_prompt.txt").write_text(evallib.system_json_gbnf(), encoding="utf-8")
(OUT / "golden_now.txt").write_text(evallib.NOW, encoding="utf-8")
print("wrote", sorted(p.name for p in OUT.iterdir()))
