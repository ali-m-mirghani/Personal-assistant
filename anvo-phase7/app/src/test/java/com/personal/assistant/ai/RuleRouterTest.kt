package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RuleRouterTest {
    private fun m(text: String) = DefaultRuleRouter.match(text)
    private fun alarm(text: String, h: Int, min: Int, days: List<Int>? = null) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "set_alarm", c.name)
        assertEquals(text, h, c.args["hour"]); assertEquals(text, min, c.args["minute"])
        assertEquals(text, days, c.args["days"])
    }
    private fun timer(text: String, s: Int) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "set_timer", c.name); assertEquals(text, s, c.args["seconds"])
    }
    private fun panel(text: String, p: String) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "open_settings_panel", c.name); assertEquals(text, p, c.args["panel"])
    }
    private fun nav(text: String, d: String) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "navigate_to", c.name); assertEquals(text, d, c.args["destination"])
    }
    private fun call(text: String, key: String, v: String) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "make_call", c.name); assertEquals(text, v, c.args[key])
    }
    private fun app(text: String, a: String) {
        val c = m(text) ?: error("no match: $text")
        assertEquals(text, "open_app", c.name); assertEquals(text, a, c.args["app_name"])
    }
    private fun none(text: String) = assertNull(text, m(text))

    // ---- alarm EN
    @Test fun alarmEn() {
        alarm("Set an alarm for 7 am", 7, 0)
        alarm("set alarm at 6:30", 6, 30)
        alarm("alarm 7 pm", 19, 0)
        alarm("please set an alarm for 5:45 pm", 17, 45)
        alarm("wake me up at 6 am", 6, 0)
        alarm("set an alarm for seven thirty am", 7, 30)
        alarm("set an alarm for half past 7 pm", 19, 30)
        alarm("set an alarm for quarter to 8 am", 7, 45)
        alarm("set a 7 am alarm", 7, 0)
        alarm("set an alarm for noon", 12, 0)
        alarm("set an alarm for midnight", 0, 0)
        alarm("set alarm for 12 am", 0, 0)
        alarm("set an alarm for 8 in the morning", 8, 0)
        alarm("I want to set an alarm at 9 pm", 21, 0)
        alarm("set an alarm for 19:15", 19, 15)
    }
    @Test fun alarmEnRecurring() {
        alarm("set an alarm every day at 7 am", 7, 0, (1..7).toList())
        alarm("alarm at 7 am every day", 7, 0, (1..7).toList())
        alarm("set a daily alarm at 6:30 am", 6, 30, (1..7).toList())
        alarm("set an alarm for 8 am every monday", 8, 0, listOf(2))
        alarm("set an alarm every friday and saturday at 9 am", 9, 0, listOf(6, 7))
    }
    @Test fun alarmEnRelativeBecomesTimer() {
        timer("wake me in 20 minutes", 1200)
        timer("set an alarm in 10 minutes", 600)
        timer("set a 20 minute alarm", 1200)
        timer("alarm after an hour", 3600)
    }
    // ---- alarm AR
    @Test fun alarmAr() {
        alarm("اضبط منبهاً الساعة 7 صباحاً", 7, 0)
        alarm("اضبط منبه الساعة ٧ مساء", 19, 0)
        alarm("منبه 6:30 الصبح", 6, 30)
        alarm("ظبطلي منبه الساعة 7 ونص الصبح", 7, 30)
        alarm("صحيني الساعة 5 الا ربع", 4, 45)
        alarm("صحيني 7 و ربع الصبح", 7, 15)
        alarm("اعمل منبه الساعة سبعة صباحا", 7, 0)
        alarm("عايز منبه الساعة 8 بالليل", 20, 0)
        alarm("من فضلك اضبط منبه الساعة 9 مساء", 21, 0)
        alarm("نبهني الساعة 6 الصبح", 6, 0)
        alarm("منبه الساعة 7 الا 10 الصبح", 6, 50)
        alarm("حط منبه الساعة 12 بالليل", 0, 0)
        alarm("اضبط منبه الساعة 3 بعد الظهر", 15, 0)
    }
    @Test fun alarmArRecurring() {
        alarm("اضبط منبه كل يوم الساعة 7 صباحا", 7, 0, (1..7).toList())
        alarm("صحيني كل يوم الساعة 6 الصبح", 6, 0, (1..7).toList())
        alarm("اضبط منبه الساعة 7 صباحا كل يوم", 7, 0, (1..7).toList())
        alarm("اضبط منبه يومي الساعة 7 صباحا", 7, 0, (1..7).toList())
        alarm("اضبط منبه كل خميس الساعة 8 صباحا", 8, 0, listOf(5))
        alarm("اضبط منبه كل يوم جمعة الساعة 9 صباحا", 9, 0, listOf(6))
    }
    @Test fun alarmArRelativeBecomesTimer() {
        timer("اضبط منبه بعد 20 دقيقة", 1200)
        timer("صحيني بعد ساعة", 3600)
        timer("نبهني بعد ربع ساعة", 900)
    }
    // ---- timer EN
    @Test fun timerEn() {
        timer("Timer for 5 minutes", 300)
        timer("set a timer for 10 minutes", 600)
        timer("start a timer for an hour", 3600)
        timer("set a 5 minute timer", 300)
        timer("set a ten-minute timer", 600)
        timer("timer 30 seconds", 30)
        timer("set a timer for 1 hour 30 minutes", 5400)
        timer("timer for an hour and a half", 5400)
        timer("timer for half an hour", 1800)
        timer("timer for 1.5 hours", 5400)
        timer("set a timer for forty five minutes", 2700)
        timer("5 minute timer", 300)
        timer("countdown 2 minutes", 120)
        timer("timer for 90 sec", 90)
    }
    // ---- timer AR
    @Test fun timerAr() {
        timer("مؤقت 5 دقائق", 300)
        timer("اضبط مؤقتاً لمدة 10 دقائق", 600)
        timer("ظبطلي تايمر 5 دقايق", 300)
        timer("مؤقت ربع ساعة", 900)
        timer("مؤقت نص ساعة", 1800)
        timer("مؤقت ساعة ونص", 5400)
        timer("اضبط مؤقت ساعتين", 7200)
        timer("مؤقت ساعة و 20 دقيقة", 4800)
        timer("عايز تايمر عشر دقايق", 600)
        timer("مؤقت ٣٠ ثانية", 30)
        timer("تايمر تلت ساعة", 1200)
        timer("شغل مؤقت دقيقتين", 120)
    }
    // ---- settings panel
    @Test fun panelEn() {
        panel("Open Wi-Fi settings", "wifi")
        panel("open wifi", "wifi")
        panel("show internet settings", "internet")
        panel("open the volume panel", "volume")
        panel("turn up the volume", "volume")
        panel("turn on wifi", "wifi")
        panel("volume settings", "volume")
        panel("open mobile data settings", "internet")
        panel("please open the network settings", "internet")
        panel("lower the volume", "volume")
    }
    @Test fun panelAr() {
        panel("افتح إعدادات الواي فاي", "wifi")
        panel("افتح الواي فاي", "wifi")
        panel("شغل الواي فاي", "wifi")
        panel("افتح إعدادات الإنترنت", "internet")
        panel("افتح النت", "internet")
        panel("افتح إعدادات الصوت", "volume")
        panel("وطي الصوت", "volume")
        panel("ارفع الصوت", "volume")
        panel("اعدادات الواي فاي", "wifi")
        panel("افتحلي الشبكة", "internet")
    }
    // ---- navigate
    @Test fun navigateEn() {
        nav("Navigate to Cairo Airport", "Cairo Airport")
        nav("take me to Tahrir Square", "Tahrir Square")
        nav("directions to the nearest pharmacy", "the nearest pharmacy")
        nav("how do I get to Maadi", "Maadi")
        nav("I want to go to City Stars", "City Stars")
        nav("drive me to work", "work")
        nav("get me to the airport", "the airport")
        nav("start navigation to Alexandria", "Alexandria")
        nav("show me the way to the pyramids", "the pyramids")
        nav("let's go to Zamalek", "Zamalek")
    }
    @Test fun navigateAr() {
        nav("خذني إلى مطار القاهرة", "مطار القاهرة")
        nav("وديني ميدان التحرير", "ميدان التحرير")
        nav("خدني على المعادي", "المعادي")
        nav("عايز اروح سيتي ستارز", "سيتي ستارز")
        nav("ازاي اروح المطار", "المطار")
        nav("خذني للمطار", "المطار")
        nav("اتجاهات الى الاسكندرية", "الاسكندرية")
        nav("أوصلني إلى الشغل", "الشغل")
        nav("ملاحة إلى الهرم", "الهرم")
        nav("اريد الذهاب الى المطار", "المطار")
    }
    // ---- call
    @Test fun callEn() {
        call("Call Ahmed", "recipient_query", "Ahmed")
        call("call mom", "recipient_query", "mom")
        call("phone Sara Ali", "recipient_query", "Sara Ali")
        call("please call Dr Hassan", "recipient_query", "Dr Hassan")
        call("ring Omar", "recipient_query", "Omar")
        call("can you call Mona", "recipient_query", "Mona")
        call("give Ahmed a call", "recipient_query", "Ahmed")
        call("make a call to Ahmed", "recipient_query", "Ahmed")
        call("dial 01012345678", "phone_number", "01012345678")
        call("call +20 101 234 5678", "phone_number", "+20 101 234 5678")
    }
    @Test fun callAr() {
        call("اتصل بأحمد", "recipient_query", "بأحمد")
        call("اتصل بـ أحمد علي", "recipient_query", "أحمد علي")
        call("كلم ماما", "recipient_query", "ماما")
        call("كلملي أحمد", "recipient_query", "أحمد")
        call("رن على سارة", "recipient_query", "سارة")
        call("عايز اكلم محمد", "recipient_query", "محمد")
        call("اتصللي بمنى", "recipient_query", "بمنى")
        call("اعملي مكالمة لأحمد", "recipient_query", "لأحمد")
        call("من فضلك اتصل بأبي", "recipient_query", "بأبي")
        call("اتصل بـ 01012345678", "phone_number", "01012345678")
    }
    // ---- open app
    @Test fun openAppEn() {
        app("Open WhatsApp", "WhatsApp")
        app("open the camera", "camera")
        app("launch YouTube", "YouTube")
        app("start Chrome", "Chrome")
        app("open the calculator app", "calculator")
        app("please open Settings", "Settings")
        app("run Spotify", "Spotify")
        app("open Google Maps", "Google Maps")
        app("can you open Gmail", "Gmail")
        app("bring up the clock", "clock")
    }
    @Test fun openAppAr() {
        app("افتح واتساب", "واتساب")
        app("افتح الكاميرا", "الكاميرا")
        app("شغل يوتيوب", "يوتيوب")
        app("افتحلي الآلة الحاسبة", "الآلة الحاسبة")
        app("افتح تطبيق الصور", "الصور")
        app("ادخل على فيسبوك", "فيسبوك")
        app("من فضلك افتح كروم", "كروم")
        app("عايز افتح جيميل", "جيميل")
        app("افتح الإعدادات", "الإعدادات")
        app("ممكن تفتح خرائط جوجل", "خرائط جوجل")
    }
    // ---- negatives
    @Test fun negatives() {
        listOf(
            "what is a timer", "what is an alarm", "ما هو المنبه؟", "ما هو المؤقت", "hello", "مرحبا", "how are you",
            "what time is it", "كم الساعة", "tell me a joke", "who is Ahmed", "remind me in ninety minutes",
            "ذكرني بعد ساعة ونصف", "set an alarm", "اضبط منبه", "timer", "timer for a while", "timer 5",
            "set an alarm for tomorrow at 7", "call me later", "اتصل بي", "open the door", "open 5 apps",
            "navigate", "take me", "email Ahmed hello", "my alarm is broken", "the timer finished",
            "alarm for 25 pm", "set an alarm every weekday at 7", "turn on the lights", "افتح",
            "open a new tab and search", "can you call", "كلم"
        ).forEach {
            val c = m(it)
            if (it == "open the door") assertEquals("open_app", c?.name) // goes on to AppNotFound, never to a wrong tool
            else if (it == "open a new tab and search") assertNull(it, c)
            else assertNull("should not match: $it", c)
        }
    }
    @Test fun whatsappStillFirst() {
        assertEquals("send_whatsapp_message", m("Send Ahmed good evening")?.name)
        assertEquals("send_whatsapp_message", m("أرسل لأحمد مساء الخير")?.name)
    }
}
