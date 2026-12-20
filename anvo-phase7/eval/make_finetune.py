"""Build a SYNTHETIC fine-tuning set (JSONL, OpenAI-style messages + tools) for the tier-S model.
Only used if no tier-S candidate reaches the thresholds (SPEC phase 7). Training happens outside the project
(Colab/Kaggle notebook in eval/finetune/). Phrasings are template-generated and every text that also appears in
commands.jsonl is dropped, so the evaluation set stays unseen. Usage: make_finetune.py out.jsonl [count] [seed]"""
import json, random, sys
import evallib as E

def build(n, seed):
    R = random.Random(seed); D = [1, 2, 3, 4, 5, 6, 7]
    NM = {"ar": ["خالد", "منى", "يوسف", "هدى", "عمر", "نور", "رانيا", "طارق"], "en": ["Omar", "Nour", "Khaled", "Huda", "Youssef", "Mona", "Tarek", "Rania"]}
    PL = {"ar": ["مطار الخرطوم", "السوق الكبير", "جامعة القاهرة", "المستشفى", "وسط البلد", "محطة الأتوبيس"], "en": ["Khartoum Airport", "City Center", "Cairo University", "the hospital", "Main Station", "Green Park"]}
    AP = {"ar": ["الخرائط", "جيميل", "تيليجرام", "فيسبوك", "الحاسبة", "المعرض"], "en": ["Maps", "Gmail", "Telegram", "Facebook", "Calculator", "Gallery"]}
    MS = {"ar": ["وصلت بالسلامة", "كلمني بعدين", "هكون عندك بعد شوية", "تأخرت قليلاً", "شكراً جزيلاً"], "en": ["I arrived safely", "call me later", "I'll be there soon", "I'm a bit late", "thank you so much"]}
    NEG = {"ar": ["ما معنى كلمة صبر؟", "كم عدد أيام الأسبوع؟", "اقترح لي اسماً لقطتي", "ايه رأيك في الجو النهاردة", "لخّص لي قصة سندريلا", "اشرح لي كيف تعمل الطائرة"],
           "en": ["what does patience mean", "how many days are in a week", "suggest a name for my cat", "is it a good day for a walk", "summarize Cinderella", "explain how planes fly"]}
    DAYS = {"ar": [("كل سبت", [7]), ("كل اثنين", [2]), ("كل يوم", D), ("كل جمعة", [6])], "en": [("every saturday", [7]), ("every tuesday", [3]), ("every day", D), ("every thursday", [5])]}
    out = []
    def add(lang, text, tool, args): out.append((text, tool, args))
    gens = []
    def alarm(l):
        h = R.randint(1, 12); pm = R.random() < .5; hh = (h % 12) + (12 if pm else 0)
        if l == "ar":
            part = "مساءً" if pm else "صباحاً"; eg = R.random() < .35
            t = R.choice([f"اضبط منبه الساعة {h} {part}", f"منبه {h}:{R.choice(['15','30','45'])} {part}"]) if not eg else R.choice([f"ظبطلي منبه الساعة {h} {'بليل' if pm else 'الصبح'}", f"صحيني الساعة {h} {'بليل' if pm else 'الصبح'}"])
            m = int(t.split(":")[1][:2]) if ":" in t else 0
            args = {"hour": hh, "minute": m, "label": "منبه"}
            if R.random() < .3 and not eg: d, ds = R.choice(DAYS["ar"]); t += " " + d; args["days"] = ds
        else:
            mm = R.choice([0, 15, 30, 45]); t = R.choice([f"set an alarm for {h}:{mm:02d} {'pm' if pm else 'am'}", f"alarm at {h} {'pm' if pm else 'am'}", f"wake me at {h}:{mm:02d} {'pm' if pm else 'am'}"])
            m = mm if f"{h}:{mm:02d}" in t else 0; args = {"hour": hh, "minute": m, "label": "Alarm"}
            if R.random() < .3: d, ds = R.choice(DAYS["en"]); t += " " + d; args["days"] = ds
        add(l, t, "set_alarm", args)
    def timer(l):
        n = R.choice([2, 3, 7, 12, 25, 40]); u = R.choice(["m", "m", "s", "h"]); n = min(n, 12) if u == "h" else n
        sec = n * {"m": 60, "s": 1, "h": 3600}[u]
        if l == "ar":
            w = {"m": "دقائق", "s": "ثانية", "h": "ساعات"}[u]; t = R.choice([f"مؤقت {n} {w}", f"ظبطلي تايمر {n} {w}", f"ابدأ عداً تنازلياً {n} {w}"]); lab = "مؤقت"
        else:
            w = {"m": "minutes", "s": "seconds", "h": "hours"}[u]; t = R.choice([f"timer for {n} {w}", f"set a {n} {w} timer", f"count down {n} {w}"]); lab = "Timer"
        add(l, t, "set_timer", {"seconds": sec, "label": lab})
    def panel(l):
        p = R.choice(["wifi", "internet", "volume"])
        W = {"ar": {"wifi": ["الواي فاي"], "internet": ["الإنترنت", "النت"], "volume": ["الصوت"]}, "en": {"wifi": ["Wi-Fi"], "internet": ["internet"], "volume": ["volume"]}}[l][p]
        w = R.choice(W)
        t = R.choice([f"افتح إعدادات {w}", f"اعرض لي {w}", f"افتحلي {w}", f"ممكن تفتح {w}"]) if l == "ar" else R.choice([f"open {w} settings", f"show the {w} panel", f"take me to {w} settings", f"bring up {w} controls"])
        add(l, t, "open_settings_panel", {"panel": p})
    def app(l):
        a = R.choice(AP[l]); t = R.choice([f"افتح {a}", f"شغّل {a}", f"افتحلي {a}", f"ممكن تفتح {a}"]) if l == "ar" else R.choice([f"open {a}", f"launch {a}", f"start {a}", f"can you open {a}"])
        add(l, t, "open_app", {"app_name": a})
    def nav(l):
        p = R.choice(PL[l]); add(l, (R.choice([f"خذني إلى {p}", f"وصلني {p}", f"خدني على {p}", f"ازاي اروح {p}", f"ابدأ الملاحة إلى {p}"]) if l == "ar" else R.choice([f"navigate to {p}", f"take me to {p}", f"directions to {p}", f"how do I get to {p}", f"drive me to {p}"])), "navigate_to", {"destination": p})
    def call(l):
        n = R.choice(NM[l])
        if R.random() < .25:
            num = "01" + "".join(str(R.randint(0, 9)) for _ in range(9)); add(l, (f"اتصل بالرقم {num}" if l == "ar" else f"call {num}"), "make_call", {"phone_number": num})
        else: add(l, (f"اتصل ب{n}" if l == "ar" else f"call {n}"), "make_call", {"recipient_query": n})
    def wa(l):
        n = R.choice(NM[l]); m = R.choice(MS[l]); add(l, (f"أرسل إلى {n}: {m}" if l == "ar" else f"send {n} a WhatsApp message: {m}"), "send_whatsapp_message", {"recipient_query": n, "message_body": m})
    def look(l):
        n = R.choice(NM[l]); add(l, (R.choice([f"ابحث عن {n} في جهات الاتصال", f"هات رقم {n}", f"ما رقم {n}", f"دور على {n} في جهات الاتصال"]) if l == "ar" else R.choice([f"find {n} in my contacts", f"what's {n}'s number", f"look up {n}", f"get {n}'s number"])), "lookup_contact", {"query": n})
    def neg(l): add(l, R.choice(NEG[l]), None, {})
    gens = [alarm, timer, panel, app, nav, call, wa, look, neg]
    tools = E.openai_tools(); seen = {E.norm_text(json.loads(l)["text"]) for l in (E.HERE / "commands.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()}
    done = set(); lines = []; dead = set(); i = 0; cnt = {}; cap = max(20, int(1.6 * n / len(gens)))
    while len(lines) < n and len(dead) < len(gens):          # round-robin so small template spaces still appear
        g = gens[i % len(gens)]; i += 1
        if g in dead: continue
        if cnt.get(g, 0) >= cap: dead.add(g); continue
        for _ in range(40):
            out.clear(); g(R.choice(["ar", "en"]))
            text, tool, args = out[0]; k = E.norm_text(text)
            if k not in seen and k not in done: break
        else:
            dead.add(g); continue
        done.add(k); cnt[g] = cnt.get(g, 0) + 1
        asst = {"role": "assistant", "content": "Sorry, I can only handle phone actions."} if tool is None else \
               {"role": "assistant", "tool_calls": [{"type": "function", "function": {"name": tool, "arguments": args}}]}
        lines.append({"messages": [{"role": "system", "content": E.system_native()}, {"role": "user", "content": text}, asst], "tools": tools})
    return lines

if __name__ == "__main__":
    out = sys.argv[1]; n = int(sys.argv[2]) if len(sys.argv) > 2 else 800; seed = int(sys.argv[3]) if len(sys.argv) > 3 else 7
    with open(out, "w", encoding="utf-8") as f:
        rows = build(n, seed)
        for l in rows: f.write(json.dumps(l, ensure_ascii=False) + "\n")
    print(f"wrote {len(rows)} examples to {out}")
