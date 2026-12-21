"""Shared helpers for the phase-7 model comparison (SPEC.md sections 5 and 14.6).

tools.json mirrors app/.../ai/ToolSchemas.kt (check_tools_sync.py enforces it).
Validation mirrors ToolRouter.kt, so "invalid output" here means what the app would reject.
"""
import json, re, unicodedata, datetime
from pathlib import Path

HERE = Path(__file__).parent
NOW = "2026-12-20T10:00:00+02:00"   # fixed clock given to every model (Sunday)

def calendar_block(now=NOW):
    """Next 7 days with weekday names: small models cannot do date arithmetic, so the app (phase 8) must send this."""
    d0 = datetime.date.fromisoformat(now[:10])
    names = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
    out = []
    for i in range(8):
        d = d0 + datetime.timedelta(days=i)
        tag = " (today)" if i == 0 else " (tomorrow)" if i == 1 else ""
        out.append(f"{names[d.weekday()]} {d.isoformat()}{tag}")
    return "; ".join(out)
TOOLS = json.loads((HERE / "tools.json").read_text(encoding="utf-8"))
BY_NAME = {t["name"]: t for t in TOOLS}

# ---------------------------------------------------------------- prompts
RULES = (
    "You are Anvo, a brief on-device phone assistant. Turn the user's command into exactly one tool call. "
    "If the user asks a question or says something no tool covers, do not call a tool.\n"
    "- Tool and parameter names are English. Text values (names, message, title, destination, app) stay in the "
    "user's language exactly as said, without the command words.\n"
    "- Hours use 24-hour time. days: 1=Sunday ... 7=Saturday; 'every day' means all seven days.\n"
    "- 'in N minutes/hours' means set_timer, not set_alarm. set_timer seconds is the TOTAL in seconds: 1 minute = 60, 1 hour = 3600.\n"
    "- Only set days when the user names days or says every day; a one-off alarm has no days.\n"
    "- Dates are ISO 8601 without offset, e.g. 2026-12-21T15:00:00.\n"
    f"- Current time: {NOW}. Calendar: {calendar_block()}.\n"
    "- Do not invent optional parameters: add location, days, phone_number or is_business only if the user said them.\n"
    "- A question, greeting, chit-chat, a request for facts, a joke or an explanation, or anything no tool can do, is NOT a command: answer with a short reply.\n"
    "- Reply in the language of the user's last message. Use Modern Standard Arabic for Arabic."
)

FEWSHOT = [
    ("اضبط منبه الساعة 9 مساءً", {"tool": "set_alarm", "args": {"hour": 21, "minute": 0, "label": "منبه"}}),
    ("المنبه الساعة السادسة والنصف صباحاً كل جمعة", {"tool": "set_alarm", "args": {"hour": 6, "minute": 30, "label": "منبه", "days": [6]}}),
    ("مؤقت خمس عشرة دقيقة", {"tool": "set_timer", "args": {"seconds": 900, "label": "مؤقت"}}),
    ("نبهني بعد ساعتين", {"tool": "set_timer", "args": {"seconds": 7200, "label": "مؤقت"}}),
    ("أرسل إلى منى: وصلت", {"tool": "send_whatsapp_message", "args": {"recipient_query": "منى", "message_body": "وصلت"}}),
    ("ازاي اروح مول مصر", {"tool": "navigate_to", "args": {"destination": "مول مصر"}}),
    ("أضف موعد طبيب غداً من 5 إلى 6 مساءً", {"tool": "create_calendar_event", "args": {"title": "موعد طبيب", "start_iso": "2026-12-21T17:00:00", "end_iso": "2026-12-21T18:00:00"}}),
    ("timer for 2 hours", {"tool": "set_timer", "args": {"seconds": 7200, "label": "Timer"}}),
    ("set an alarm for 6 am every monday", {"tool": "set_alarm", "args": {"hour": 6, "minute": 0, "label": "Alarm", "days": [2]}}),
    ("schedule dinner on Wednesday from 8 to 9 pm at Zamalek", {"tool": "create_calendar_event", "args": {"title": "dinner", "start_iso": "2026-12-23T20:00:00", "end_iso": "2026-12-23T21:00:00", "location": "Zamalek"}}),
    ("ما عاصمة اليابان؟", {"reply": "طوكيو."}),
    ("احكي لي قصة قصيرة", {"reply": "كان يا ما كان، في قرية صغيرة طفل يحب النجوم."}),
    ("what is a sonnet", {"reply": "A sonnet is a 14-line poem."}),
]

def _sig(t):
    parts = []
    for p in t["params"]:
        ty = {"string": "string", "int": "int", "boolean": "bool", "int_list": "int[]"}[p["type"]]
        if p.get("allowed"): ty = "|".join(p["allowed"])
        elif p.get("min") is not None: ty += f" {p['min']}-{p['max']}"
        parts.append(f"{p['name']}{'' if p['required'] else '?'}: {ty}")
    return f"{t['name']}({', '.join(parts)}) - {t['description']}"

def system_json_gbnf() -> str:
    tools = "\n".join(_sig(t) for t in TOOLS)
    ex = "\n".join(f"User: {u}\nOutput: {json.dumps(o, ensure_ascii=False)}" for u, o in FEWSHOT)
    return (RULES + "\nTools:\n" + tools +
            '\nOutput exactly one JSON object: {"tool": <name>, "args": {...}} or {"reply": <short text>} when no tool fits.\n'
            "Examples:\n" + ex + "\n/no_think")

def system_native() -> str:
    return RULES

def openai_tools():
    out = []
    for t in TOOLS:
        props, req = {}, []
        for p in t["params"]:
            js = {"string": {"type": "string"}, "int": {"type": "integer"}, "boolean": {"type": "boolean"},
                  "int_list": {"type": "array", "items": {"type": "integer"}}}[p["type"]]
            js = dict(js)
            if p.get("allowed"): js["enum"] = p["allowed"]
            props[p["name"]] = js
            if p["required"]: req.append(p["name"])
        out.append({"type": "function", "function": {"name": t["name"], "description": t["description"],
                    "parameters": {"type": "object", "properties": props, "required": req}}})
    return out

# ---------------------------------------------------------------- GBNF (same idea as GrammarBuilder.kt in phase 8)
def build_gbnf() -> str:
    L = [
        'root ::= call | reply',
        'ws ::= [ \\t\\n]{0,8}',
        'string ::= "\\"" ([^"\\\\\\x7F\\x00-\\x1F] | "\\\\" (["\\\\/bfnrt] | "u" [0-9a-fA-F]{4}))* "\\"" ',
        'int ::= "-"? [0-9]{1,6}',
        'bool ::= "true" | "false"',
        'intlist ::= "[" ws int (ws "," ws int){0,6} ws "]"',
        'reply ::= "{" ws "\\"reply\\"" ws ":" ws string ws "}"',
    ]
    names = []
    for t in TOOLS:
        n = "c-" + t["name"].replace("_", "-")
        names.append(n)
        items = []
        for p in t["params"]:
            ty = {"string": "string", "int": "int", "boolean": "bool", "int_list": "intlist"}[p["type"]]
            if p.get("allowed"):
                ty = "(" + " | ".join('"\\"%s\\""' % v for v in p["allowed"]) + ")"
            items.append((p["required"], f'"\\"{p["name"]}\\"" ws ":" ws {ty}'))
        req = [i for r, i in items if r]
        if req:
            args = " ws \",\" ws ".join(req) + "".join(f' (ws "," ws {i})?' for r, i in items if not r)
        else:  # only optional params (make_call): the first one present carries no leading comma
            alts = []
            for k in range(len(items)):
                alts.append(items[k][1] + "".join(f' (ws "," ws {i})?' for _, i in items[k + 1:]))
            args = "(" + " | ".join(alts) + ")"
        L.append(f'{n} ::= "{{" ws "\\"tool\\"" ws ":" ws "\\"{t["name"]}\\"" ws "," ws "\\"args\\"" ws ":" ws "{{" ws {args} ws "}}" ws "}}"')
    L.append("call ::= " + " | ".join(names))
    return "\n".join(L) + "\n"

# ---------------------------------------------------------------- parsing model output
FG_CALL = re.compile(r"call:(\w+)\{(.*?)\}\s*(?:<end_function_call>|$)", re.S)
FG_ARG = re.compile(r"(\w+):(?:<escape>(.*?)<escape>|(\[[^\]]*\])|([^,}]*))", re.S)

def _coerce_native(name, k, v):
    t = BY_NAME.get(name)
    spec = next((p for p in t["params"] if p["name"] == k), None) if t else None
    if spec is None or not isinstance(v, str): return v
    try:
        if spec["type"] == "int": return int(v.strip())
        if spec["type"] == "boolean": return v.strip().lower() == "true"
        if spec["type"] == "int_list": return [int(x) for x in re.findall(r"-?\d+", v)]
    except ValueError:
        return v
    return v

def parse_record(rec: dict):
    """-> ("call", name, args) | ("none",) | ("invalid", reason)"""
    if rec.get("error"): return ("invalid", "request failed: " + str(rec["error"])[:80])
    msg = rec.get("message") or {}
    if rec["mode"] == "json_gbnf":
        txt = (msg.get("content") or "").strip()
        txt = re.sub(r"^<think>.*?</think>", "", txt, flags=re.S).strip()
        try: obj = json.loads(txt)
        except Exception: return ("invalid", "not json")
        if not isinstance(obj, dict): return ("invalid", "not an object")
        if "tool" in obj:
            return ("call", obj["tool"], obj.get("args") if isinstance(obj.get("args"), dict) else {})
        if "reply" in obj: return ("none",)
        return ("invalid", "no tool or reply key")
    # native_tools
    calls = msg.get("tool_calls") or []
    if calls:
        fn = calls[0].get("function", {})
        a = fn.get("arguments", {})
        if isinstance(a, str):
            try: a = json.loads(a)
            except Exception: return ("invalid", "arguments not json")
        return ("call", fn.get("name"), a if isinstance(a, dict) else {})
    txt = msg.get("content") or ""
    m = FG_CALL.search(txt)
    if m:  # server did not parse FunctionGemma's own format; do it here
        name, body = m.group(1), m.group(2)
        args = {}
        for k, v1, vl, v2 in FG_ARG.findall(body):
            v = v1 if v1 else (vl if vl else v2.strip())
            args[k] = _coerce_native(name, k, v)
        return ("call", name, args)
    if "<start_function_call>" in txt or "call:" in txt: return ("invalid", "unparsed call")
    return ("none",)

# ---------------------------------------------------------------- validation (mirror of ToolRouter.kt)
def _phone_ok(s):
    d = re.sub(r"[\s\-().+]", "", s).translate(str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789"))
    return d.isdigit() and 8 <= len(d) <= 15

def _iso_ok(s):
    s = s.strip()
    try: datetime.datetime.fromisoformat(s.replace("Z", "+00:00")); return True
    except ValueError: return False

def validate(name, args):
    """-> None if valid, else a reason string."""
    t = BY_NAME.get(name)
    if t is None: return f"unknown tool {name!r}"
    known = {p["name"] for p in t["params"]}
    for k in args:
        if k not in known: return f"unknown parameter {k!r}"
    clean = {}
    for p in t["params"]:
        v = args.get(p["name"])
        if v is None:
            if p["required"]: return f"missing {p['name']}"
            continue
        ty = p["type"]
        if ty == "string":
            if not isinstance(v, str) or not v.strip(): return f"bad {p['name']}"
            if p.get("allowed") and v.strip() not in p["allowed"]: return f"bad {p['name']}"
            if p["name"] == "phone_number" and not _phone_ok(v): return "bad phone"
            if p["name"] in ("start_iso", "end_iso") and not _iso_ok(v): return f"bad {p['name']}"
        elif ty == "int":
            if isinstance(v, bool) or not isinstance(v, (int, float)) or v != int(v): return f"bad {p['name']}"
            if p.get("min") is not None and v < p["min"]: return f"bad {p['name']}"
            if p.get("max") is not None and v > p["max"]: return f"bad {p['name']}"
        elif ty == "boolean":
            if not isinstance(v, bool): return f"bad {p['name']}"
        elif ty == "int_list":
            if not isinstance(v, list) or not v: return f"bad {p['name']}"
            for i in v:
                if isinstance(i, bool) or not isinstance(i, (int, float)) or i != int(i): return f"bad {p['name']}"
                if p.get("min") is not None and i < p["min"]: return f"bad {p['name']}"
                if p.get("max") is not None and i > p["max"]: return f"bad {p['name']}"
        clean[p["name"]] = v
    if t["one_of_required"] and not any(clean.get(k) is not None for k in t["one_of_required"]):
        return "one_of_required"
    if name == "create_calendar_event":
        a = datetime.datetime.fromisoformat(clean["start_iso"].strip().replace("Z", "+00:00"))
        b = datetime.datetime.fromisoformat(clean["end_iso"].strip().replace("Z", "+00:00"))
        if (a.tzinfo is None) != (b.tzinfo is None): a, b = a.replace(tzinfo=None), b.replace(tzinfo=None)
        if b <= a: return "end before start"
    return None

# ---------------------------------------------------------------- matching expected vs actual
_TASHKEEL = re.compile("[\u064B-\u0652\u0640]")
def norm_text(s: str) -> str:
    s = unicodedata.normalize("NFKC", str(s)).lower()
    s = _TASHKEEL.sub("", s)
    s = s.translate(str.maketrans({"أ": "ا", "إ": "ا", "آ": "ا", "ى": "ي", "ة": "ه"}))
    s = s.translate(str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789"))
    s = re.sub(r"[\"'`.,;:!?؟،؛()\-]", "", s)  # punctuation never decides a match
    return re.sub(r"\s+", " ", s).strip()

def _time_key(s):
    try:
        d = datetime.datetime.fromisoformat(str(s).strip().replace("Z", "+00:00"))
        return d.replace(tzinfo=None) if d.tzinfo is None else d.astimezone(datetime.timezone(datetime.timedelta(hours=2))).replace(tzinfo=None)
    except ValueError:
        return None

def args_match(expected: dict, actual: dict) -> bool:
    """Exact match after light normalisation. label is free text and is ignored;
    is_business=false equals absent. A list in `expected` is a set of accepted spellings."""
    act = {k: v for k, v in actual.items() if k != "label" and not (k == "is_business" and v is False)}
    if set(act) != set(expected): return False
    for k, exp in expected.items():
        v = act[k]
        if k in ("start_iso", "end_iso"):
            a, b = _time_key(v), _time_key(exp)
            if a is None or a != b: return False
        elif isinstance(exp, list) and exp and all(isinstance(x, str) for x in exp):
            if norm_text(v) not in {norm_text(x) for x in exp}: return False
        elif isinstance(exp, str):
            if not isinstance(v, str) or norm_text(v) != norm_text(exp): return False
        elif isinstance(exp, list):
            if v != exp: return False
        elif v != exp:
            return False
    return True
