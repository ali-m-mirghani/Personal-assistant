package com.personal.assistant.features

import com.personal.assistant.lang.TextNormalizer

/**
 * "What can I say?" (idea 35). Every example here must be understood as written: CommandGuideTest runs each
 * one through the real parsers.
 */
object CommandGuide {
    data class Group(
        val titleAr: String,
        val titleEn: String,
        val ar: List<String>,
        val en: List<String>,
        val online: Boolean = false,
        /** Locked features this group needs; the guide shows their switches beside the examples. */
        val extras: List<Extra> = emptyList()
    ) {
        fun title(arabic: Boolean) = if (arabic) titleAr else titleEn
        fun examples(arabic: Boolean) = if (arabic) ar else en
    }

    /** The guide's headings. A group is filed by its English title; CommandGuideTest checks none is left out. */
    enum class Category(val ar: String, val en: String, val titles: List<String>) {
        TASKS("المهام والمواعيد", "Tasks and time", listOf("Alarms and timers", "Reminders and tasks", "Smarter reminders", "Follow-up and summaries", "Edit calendar", "Place reminders", "Your day", "Routines")),
        PHONE("الهاتف والرسائل", "Phone and messages", listOf("Messages and calls", "Apps and directions", "Phone controls", "Notifications", "Your own commands")),
        FILES("الملفات والمشاريع", "Files and projects", listOf("Projects (side menu, then Projects)", "Attached file (+ then “Read here”)", "Card or receipt (after reading its picture)", "Phone files (Settings, then Files)", "Attached file: lock with a key file")),
        STUDY("المذاكرة والكتابة", "Study and writing", listOf("Attached file: study (cloud model)", "Experts (cloud model)", "Analysis, wording and novels (cloud model)", "Skills (Settings, then Skills)", "Anvo tongue")),
        INTERNET("الإنترنت", "Internet", listOf("Read a link", "Papers and memes", "From the internet")),
        MONEY("المال والتسوق والحساب", "Money, shopping and sums", listOf("Shopping and notes", "Expenses", "Debts", "Sums and units")),
        FAITH("الصلاة والمناسبات", "Prayer and occasions", listOf("Prayer and qibla", "Hijri date and occasions", "Adhan alerts")),
        SELF("الذاكرة والخصوصية", "Memory and privacy", listOf("What Anvo remembers", "General memory", "Learning and crashes", "Privacy and log"));

        fun title(arabic: Boolean) = if (arabic) ar else en
    }

    val groups = listOf(
        Group(
            "المشاريع (القائمة الجانبية ← المشاريع)", "Projects (side menu, then Projects)",
            listOf("المشاريع"), listOf("projects")
        ),
        Group(
            "الملف المرفق (+ ثم «اقرأه هنا»)", "Attached file (+ then “Read here”)",
            listOf("ملخص الملف", "لخص الملف", "الملفات", "اعرض الملف", "ابحث في الملف عن الاجتماع", "اسأل الملف: متى الاجتماع", "أعمدة الملف", "مجموع عمود السعر", "رتب الملف حسب السعر تنازليا", "صفوف المدينة = القاهرة", "استبدل «قديم» بـ «جديد» في الملف", "أضف إلى الملف: سطر جديد", "عدّل الملف: صحح الإملاء", "حوّل الملف إلى PDF", "لخص الملف بالسحابة", "أزل الملف"),
            listOf("file overview", "summarize the file", "files", "show file", "search the file for meeting", "ask the file: when is the meeting", "file columns", "sum of column price", "sort file by price descending", "rows where city = Cairo", "replace \"old\" with \"new\" in the file", "add to the file: a new line", "edit the file: fix the spelling", "convert the file to PDF", "summarize the file with the cloud", "remove file")
        ),
        Group(
            "بطاقة أو إيصال (بعد قراءة صورته)", "Card or receipt (after reading its picture)",
            listOf("أضف البطاقة إلى جهات الاتصال", "سجل الإيصال"),
            listOf("add card to contacts", "record receipt")
        ),
        Group(
            "المهارات (الإعدادات ← المهارات)", "Skills (Settings, then Skills)",
            listOf("المهارات", "اصنع مهارة تقرير: عنوان ثم خلاصة", "استعمل مهارة تقرير: مبيعات الأسبوع", "أوقف مهارة تقرير", "احذف مهارة تقرير"),
            listOf("skills", "make a skill report: title then summary", "use skill report: this week's sales", "disable skill report", "delete skill report")
        ),
        Group(
            "ملفات الهاتف (الإعدادات ← الملفات)", "Phone files (Settings, then Files)",
            listOf("ابحث عن ملف التقرير", "أنشئ ملف أفكار: أول فكرة", "أنشئ ملف تقرير.docx: # العنوان", "اكتب ملف خطة.pptx عن القراءة", "افتح النتيجة 1"),
            listOf("find file report", "create file ideas.md: first idea", "create file report.pdf: # Title", "write a file plan.pptx about reading", "open result 1")
        ),
        Group(
            "تعديل التقويم", "Edit calendar",
            listOf("احذف موعد الطبيب", "انقل موعد الطبيب إلى غدا الساعة 5"),
            listOf("delete event dentist", "move event dentist to tomorrow at 5pm")
        ),
        Group(
            "تذكير بالمكان", "Place reminders",
            listOf("احفظ هذا المكان باسم البيت", "ذكرني حين أصل البيت: اسق الزرع"),
            listOf("save this place as home", "remind me when i arrive at home: water the plants")
        ),
        Group(
            "أوامر باسمك", "Your own commands",
            listOf("أنشئ أمر أنا خارج: مؤقت 10 دقائق", "أوامري"),
            listOf("create command leaving: set a timer for 10 minutes", "my commands")
        ),
        Group(
            "الخصوصية والسجل", "Privacy and log",
            listOf("سجل الأفعال", "استهلاك الخدمات", "مستوى التفكير عالٍ", "استخدم النموذج openai/gpt-oss-20b", "النموذج السحابي"),
            listOf("action log", "service usage", "thinking level high", "use model openai/gpt-oss-20b", "cloud model")
        ),
        Group(
            "قراءة رابط", "Read a link",
            listOf("اقرأ الرابط https://example.com"), listOf("read https://example.com"), online = true
        ),
        Group(
            "المنبه والمؤقت", "Alarms and timers",
            listOf("اضبط منبه الساعة 7 صباحاً", "مؤقت 10 دقائق"),
            listOf("set an alarm for 7 am", "set a timer for 10 minutes")
        ),
        Group(
            "التذكيرات والمهام", "Reminders and tasks",
            listOf("ذكرني غداً الساعة 5 مساءً أن أتصل بأمي", "مهامي", "احذف مهمة أتصل بأمي"),
            listOf("remind me tomorrow at 5 pm to call mom", "my tasks", "delete task call mom")
        ),
        Group(
            "تذكيرات أذكى", "Smarter reminders",
            listOf(
                "ذكرني قبل المغرب بعشر دقائق أن أجهز الإفطار", "ذكرني يوم 5 من كل شهر أن أدفع الإيجار",
                "دواء الضغط كل يوم الساعة 8 صباحاً", "ذكرني إن لم أتصل بأحمد اليوم",
                "جدول رسالة إلى أحمد غداً الساعة 9 صباحاً: صباح الخير"
            ),
            listOf(
                "remind me 10 minutes before maghrib to set the table", "remind me every month on day 5 to pay rent",
                "medicine aspirin daily at 8 am", "remind me if i haven't called Ahmed today",
                "schedule a message to Ahmed tomorrow at 9 am: good morning"
            )
        ),
        Group(
            "المتابعة والملخصات", "Follow-up and summaries",
            listOf("ما فاتني", "مراجعة الأسبوع", "ملخص الشهر"),
            listOf("what did i miss", "weekly review", "monthly summary")
        ),
        Group(
            "الرسائل والاتصال", "Messages and calls",
            listOf("أرسل إلى أحمد: سأتأخر قليلاً", "اتصل بأحمد"),
            listOf("send Ahmed: I will be late", "call Ahmed")
        ),
        Group(
            "التطبيقات والطرق", "Apps and directions",
            listOf("افتح واتساب", "كيف أذهب إلى المطار"),
            listOf("open WhatsApp", "navigate to the airport")
        ),
        Group(
            "التحكم بالهاتف", "Phone controls",
            listOf("شغل المصباح", "ارفع الصوت", "شغل الموسيقى", "افتح الكاميرا", "كم البطارية", "كم المساحة"),
            listOf("flashlight on", "volume up", "play music", "open camera", "battery level", "free space")
        ),
        Group(
            "التسوق والملاحظات", "Shopping and notes",
            listOf("أضف حليب إلى قائمة التسوق", "قائمة التسوق", "دون: موعد الطبيب يوم الأحد", "ملاحظاتي"),
            listOf("add milk to the shopping list", "shopping list", "note: doctor on Sunday", "my notes")
        ),
        Group(
            "المصاريف", "Expenses",
            listOf("صرفت 50 على القهوة", "كم صرفت اليوم", "احذف آخر مصروف", "ميزانيتي 3000", "ميزانية الطعام 500", "الميزانية", "صدر المصاريف"),
            listOf("i spent 50 on coffee", "how much did i spend today", "delete last expense", "my budget is 3000", "food budget 500", "budget", "export expenses")
        ),
        Group(
            "الديون", "Debts",
            listOf("سلفت أحمد 500", "استلفت من سارة 200", "أحمد سدد 100", "سددت لسارة 50", "كم لي وكم علي", "ذكرني بدين أحمد بعد أسبوع", "احذف آخر دين"),
            listOf("i lent Ahmed 500", "i borrowed 200 from Sara", "Ahmed paid me back 100", "i paid Sara back 50", "who owes what", "remind me about Ahmed's debt in a week", "delete last debt")
        ),
        Group(
            "ما تتذكره Anvo", "What Anvo remembers",
            listOf("تذكر أن أمي هي فاطمة", "ماذا تتذكر"),
            listOf("remember that mom is Fatima", "what do you remember")
        ),
        Group(
            "الذاكرة العامة", "General memory",
            listOf("تذكر أني أحب المشي", "ماذا تعرف عني", "أوقف الذاكرة", "شغل الذاكرة", "أوقف الذاكرة لهذه المحادثة", "استورد الذاكرة: أعمل مصمماً", "ماذا قلت عن السفر", "امسح الذاكرة"),
            listOf("remember that I like walking", "what do you know about me", "pause memory", "resume memory", "turn off memory for this chat", "import memory: I work as a designer", "what did i say about travel", "clear memory")
        ),
        Group(
            "التعلّم والأعطال", "Learning and crashes",
            listOf("لما أقول نور أقصد شغل المصباح", "ماذا تعلمت", "امسح ما تعلمته", "صدر الأوامر غير المفهومة", "تقرير الأعطال"),
            listOf("when i say lights i mean flashlight on", "what have you learned", "clear what you learned", "export misunderstood commands", "crash report")
        ),
        Group(
            "الإشعارات", "Notifications",
            listOf("اقرأ الإشعارات", "لخص الإشعارات", "رد على أحمد: أنا قادم"),
            listOf("read my notifications", "summarize my notifications", "reply to Ahmed: on my way")
        ),
        Group(
            "يومك", "Your day",
            listOf("صباح الخير", "مواعيدي اليوم"),
            listOf("good morning", "my appointments today")
        ),
        Group(
            "الحساب والتحويل", "Sums and units",
            listOf("احسب 25 * 4", "حول 5 كم إلى ميل"),
            listOf("calculate 25 * 4", "convert 5 km to miles")
        ),
        Group(
            "الصلاة والقبلة", "Prayer and qibla",
            listOf("مدينتي الخرطوم", "مواقيت الصلاة", "متى المغرب", "أين القبلة"),
            listOf("my city is Khartoum", "prayer times", "when is maghrib", "qibla")
        ),
        Group(
            "الهجري والمناسبات", "Hijri date and occasions",
            listOf("التاريخ الهجري", "كم باقي على رمضان", "متى العيد", "المناسبات", "أعياد الميلاد"),
            listOf("hijri date", "how long until ramadan", "when is eid", "occasions", "birthdays")
        ),
        Group(
            "تنبيه الأذان", "Adhan alerts",
            listOf("فعل تنبيه الأذان", "تنبيه الأذان قبل 10 دقائق", "أوقف تنبيه الأذان"),
            listOf("enable adhan alerts", "adhan alert 10 minutes before", "disable adhan alerts")
        ),
        Group(
            "الروتينات", "Routines",
            listOf("أنشئ روتين الخروج: اطفئ المصباح، اكتم الصوت", "شغل روتين الخروج", "وضع النوم", "روتيناتي"),
            listOf("create routine leaving: torch off, mute", "run routine leaving", "sleep mode", "my routines")
        ),
        Group(
            "المذاكرة (أرفق ملفاً، وتحتاج السحابة)", "Attached file: study (cloud model)",
            listOf("ذاكر لي الملف", "اختبرني من الملف", "بطاقات من الملف", "أسئلة المناقشة من الملف"),
            listOf("help me study the file", "quiz me on the file", "flashcards from the file", "defense questions from the file"),
            extras = listOf(Extra.STUDY)
        ),
        Group(
            "خبراء (تحتاج السحابة)", "Experts (cloud model)",
            listOf("خبير بايثون: كيف أقرأ ملف CSV؟", "خبير الإلكترونيات: كيف أختار منظم جهد؟"),
            listOf("ask the java expert: what is an interface?", "reports expert: improve my abstract"),
            extras = listOf(Extra.EXPERTS)
        ),
        Group(
            "لسان أنفو", "Anvo tongue",
            listOf("شفر بلسان أنفو: مرحبا", "فك لسان أنفو: vulo", "دليل لسان أنفو"),
            listOf("write in anvo: hello", "read anvo: bibo", "anvo manual"),
            extras = listOf(Extra.TONGUE)
        ),
        Group(
            "تحليل وصياغة وروايات (تحتاج السحابة)", "Analysis, wording and novels (cloud model)",
            listOf("حلل: تأخر الرد يومين ثم جاء مقتضباً", "حلل صياغة: أرسل الملف الآن", "ناقش رواية: العراب"),
            listOf("analyze: sales fell after the price change", "analyze the wording of: send it now", "discuss the novel: The Godfather"),
            extras = listOf(Extra.ANALYSIS, Extra.NOVELS)
        ),
        Group(
            "تشفير بملف مفتاح (أرفق الملف)", "Attached file: lock with a key file",
            listOf("شفر بهذا الملف: نص سري", "فك بهذا الملف: ANVO1:..."),
            listOf("lock with this file: a secret", "unlock with this file: ANVO1:..."),
            extras = listOf(Extra.KEYLOCK)
        ),
        Group(
            "أوراق علمية وميمز", "Papers and memes",
            listOf("ابحث عن أوراق علمية عن solar inverter", "ميم عن الامتحانات"),
            listOf("find papers about solar inverter", "find a meme about exams"),
            online = true,
            extras = listOf(Extra.PAPERS, Extra.MEMES)
        ),
        Group(
            "من الإنترنت", "From the internet",
            listOf("ابحث في الإنترنت عن أخبار الفضاء", "الطقس في الخرطوم", "ويكيبيديا النيل", "آخر الأخبار"),
            listOf("search the web for space news", "weather in Khartoum", "wikipedia Nile", "latest news"),
            online = true
        )
    )

    /** Groups whose title or examples contain [query]; a matching title keeps the whole group. */
    fun search(query: String, arabic: Boolean): List<Group> {
        val q = TextNormalizer.normalize(query.trim())
        if (q.isEmpty()) return groups
        fun hit(text: String) = TextNormalizer.normalize(text).contains(q)
        return groups.mapNotNull { g ->
            if (hit(g.title(arabic))) return@mapNotNull g
            val found = g.examples(arabic).filter { hit(it) }
            if (found.isEmpty()) null else if (arabic) g.copy(ar = found) else g.copy(en = found)
        }
    }
}
