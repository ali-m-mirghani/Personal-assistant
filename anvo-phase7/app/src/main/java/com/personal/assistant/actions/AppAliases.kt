package com.personal.assistant.actions

import com.personal.assistant.lang.TextNormalizer

data class InstalledApp(val label: String, val packageName: String)

/** The installed apps that have a launcher icon. The Android implementation is InstalledApps. */
interface InstalledAppsSource {
    fun launchableApps(): List<InstalledApp>
}

/**
 * One app the user may name in Arabic or English. [names] are the words people say; [packages] are the
 * known package names (several, because phone makers ship their own camera, clock and so on);
 * [labelWords] are words that appear in the app's visible label on phones whose package differs.
 */
class AppAlias(val names: List<String>, val packages: List<String>, val labelWords: List<String> = emptyList())

/** Bilingual alias table (section 14.5 of SPEC.md). Names are compared after [AppMatcher.key]. */
object AppAliases {
    val table: List<AppAlias> = listOf(
        AppAlias(
            listOf("camera", "الكاميرا", "كاميرا", "التصوير"),
            listOf(
                "com.android.camera", "com.android.camera2", "com.google.android.GoogleCamera",
                "com.sec.android.app.camera", "com.huawei.camera", "com.oppo.camera",
                "com.miui.camera", "com.motorola.camera3"
            ),
            listOf("camera", "كاميرا")
        ),
        AppAlias(
            listOf("settings", "setting", "الاعدادات", "اعدادات", "الإعدادات", "إعدادات", "الضبط"),
            listOf("com.android.settings"),
            listOf("settings", "اعدادات")
        ),
        AppAlias(
            listOf("whatsapp", "whats app", "واتساب", "واتس اب", "واتس", "وتساب"),
            listOf("com.whatsapp"),
            listOf("whatsapp", "واتساب")
        ),
        AppAlias(
            listOf("whatsapp business", "whatsapp for business", "واتساب بزنس", "واتساب للاعمال", "واتساب الاعمال"),
            listOf("com.whatsapp.w4b"),
            listOf("business", "بزنس")
        ),
        AppAlias(
            listOf("chrome", "google chrome", "كروم", "جوجل كروم", "المتصفح", "browser"),
            listOf("com.android.chrome"),
            listOf("chrome", "كروم")
        ),
        AppAlias(
            listOf("maps", "google maps", "map", "الخرائط", "خرائط", "خرائط جوجل", "جوجل ماب", "ماب"),
            listOf("com.google.android.apps.maps"),
            listOf("maps", "خرائط")
        ),
        AppAlias(
            listOf("youtube", "you tube", "يوتيوب", "اليوتيوب"),
            listOf("com.google.android.youtube"),
            listOf("youtube", "يوتيوب")
        ),
        AppAlias(
            listOf("gmail", "mail", "email", "جيميل", "الجيميل", "البريد", "ايميل"),
            listOf("com.google.android.gm"),
            listOf("gmail", "جيميل")
        ),
        AppAlias(
            listOf("phone", "dialer", "الهاتف", "هاتف", "الاتصال", "الاتصالات", "الفون"),
            listOf(
                "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
                "com.huawei.contacts", "com.miui.dialer", "com.oppo.dialer"
            ),
            listOf("phone", "dialer", "هاتف")
        ),
        AppAlias(
            listOf("contacts", "contact", "جهات الاتصال", "جهات", "الاسماء", "دفتر الهاتف"),
            listOf("com.google.android.contacts", "com.android.contacts", "com.samsung.android.app.contacts"),
            listOf("contacts", "جهات")
        ),
        AppAlias(
            listOf("messages", "messaging", "sms", "الرسائل", "رسائل"),
            listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"),
            listOf("messages", "messaging", "رسائل")
        ),
        AppAlias(
            listOf("clock", "الساعة", "ساعة", "المنبه"),
            listOf(
                "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage",
                "com.huawei.deskclock"
            ),
            listOf("clock", "ساعة")
        ),
        AppAlias(
            listOf("calculator", "الالة الحاسبة", "آلة حاسبة", "الحاسبة", "حاسبة", "كالكيوليتر"),
            listOf(
                "com.google.android.calculator", "com.android.calculator2",
                "com.sec.android.app.popupcalculator", "com.miui.calculator"
            ),
            listOf("calculator", "حاسبة")
        ),
        AppAlias(
            listOf("gallery", "photos", "google photos", "المعرض", "معرض الصور", "الصور", "صور"),
            listOf(
                "com.google.android.apps.photos", "com.sec.android.gallery3d", "com.android.gallery3d",
                "com.miui.gallery"
            ),
            listOf("gallery", "photos", "معرض", "صور")
        ),
        AppAlias(
            listOf("calendar", "التقويم", "تقويم", "الكاليندر"),
            listOf("com.google.android.calendar", "com.android.calendar", "com.samsung.android.calendar"),
            listOf("calendar", "تقويم")
        ),
        AppAlias(
            listOf("play store", "google play", "playstore", "متجر بلاي", "بلاي ستور", "متجر جوجل", "متجر التطبيقات"),
            listOf("com.android.vending"),
            listOf("play store", "play")
        ),
        AppAlias(
            listOf("files", "file manager", "my files", "الملفات", "ملفاتي", "مدير الملفات"),
            listOf(
                "com.google.android.apps.nbu.files", "com.android.documentsui", "com.sec.android.app.myfiles",
                "com.mi.android.globalFileexplorer"
            ),
            listOf("files", "ملفات")
        ),
        AppAlias(listOf("facebook", "فيسبوك", "فيس بوك", "الفيسبوك"), listOf("com.facebook.katana"), listOf("facebook", "فيسبوك")),
        AppAlias(listOf("messenger", "ماسنجر", "الماسنجر"), listOf("com.facebook.orca"), listOf("messenger", "ماسنجر")),
        AppAlias(listOf("instagram", "انستجرام", "انستغرام", "انستا"), listOf("com.instagram.android"), listOf("instagram", "انستجرام")),
        AppAlias(listOf("telegram", "تيليجرام", "تليجرام", "تيليغرام"), listOf("org.telegram.messenger"), listOf("telegram", "تيليجرام")),
        AppAlias(listOf("twitter", "x", "تويتر", "اكس"), listOf("com.twitter.android"), listOf("twitter")),
        AppAlias(listOf("tiktok", "tik tok", "تيك توك", "تيكتوك"), listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), listOf("tiktok")),
        AppAlias(listOf("snapchat", "snap", "سناب شات", "سناب"), listOf("com.snapchat.android"), listOf("snapchat")),
        AppAlias(listOf("spotify", "سبوتيفاي"), listOf("com.spotify.music"), listOf("spotify")),
        AppAlias(listOf("netflix", "نتفلكس", "نتفليكس"), listOf("com.netflix.mediaclient"), listOf("netflix"))
    )
}

/** Resolves a spoken app name to an installed app. Pure Kotlin. */
object AppMatcher {
    private val filler = setOf("app", "application", "the", "تطبيق", "برنامج", "لتطبيق")

    /** Normalized comparison key: filler words dropped, the Arabic article "ال" removed from each word. */
    fun key(text: String): String =
        TextNormalizer.tokens(text)
            .filter { it !in filler }
            .map { if (it.length > 3 && it.startsWith("ال")) it.substring(2) else it }
            .joinToString(" ")

    fun resolve(query: String, installed: List<InstalledApp>, aliases: List<AppAlias> = AppAliases.table): InstalledApp? {
        val qk = key(query)
        if (qk.isEmpty()) return null

        val alias = aliases.firstOrNull { a -> a.names.any { key(it) == qk } }
        if (alias != null) {
            for (pkg in alias.packages) {
                installed.firstOrNull { it.packageName == pkg }?.let { return it }
            }
            val words = alias.labelWords.map { key(it) }.filter { it.isNotEmpty() }
            for (app in installed) {
                val labelKey = key(app.label)
                if (words.any { w -> labelKey.split(' ').contains(w) }) return app
            }
        }

        installed.firstOrNull { key(it.label) == qk }?.let { return it }
        val qTokens = qk.split(' ')
        installed.firstOrNull { app -> key(app.label).split(' ').containsAll(qTokens) }?.let { return it }
        if (qk.length >= MIN_PREFIX) {
            installed.firstOrNull { key(it.label).startsWith(qk) }?.let { return it }
        }
        return null
    }

    private const val MIN_PREFIX = 3
}
