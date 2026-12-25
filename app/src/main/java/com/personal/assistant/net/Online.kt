package com.personal.assistant.net

import com.personal.assistant.lang.Marks
import com.personal.assistant.features.Extra
import com.personal.assistant.features.Extras
import com.personal.assistant.data.MiniJson
import com.personal.assistant.features.City
import com.personal.assistant.features.Prayer
import com.personal.assistant.features.number
import com.personal.assistant.features.westernDigits
import java.io.IOException

sealed interface OnlineRequest {
    val arabic: Boolean

    data class Search(val query: String, override val arabic: Boolean) : OnlineRequest
    data class Wiki(val query: String, override val arabic: Boolean) : OnlineRequest
    /** An empty city means the saved one. */
    data class Weather(val city: String, override val arabic: Boolean) : OnlineRequest
    data class Money(val amount: Double, val from: String, val to: String, override val arabic: Boolean) : OnlineRequest
    data class Memes(val query: String, override val arabic: Boolean) : OnlineRequest
    data class Locked(override val arabic: Boolean) : OnlineRequest
    data class News(override val arabic: Boolean) : OnlineRequest
    data class Papers(val query: String, override val arabic: Boolean) : OnlineRequest
}

/**
 * Online features behind fixed phrases. Nothing is sent unless the user turned online mode on, and only the
 * words of the request itself leave the phone. What comes back is shown, never run as a command.
 */
class Online(
    private val transport: Transport,
    private val enabled: () -> Boolean,
    private val searchKey: () -> String,
    private val savedCity: () -> City?,
    private val feeds: () -> List<String>,
    /** All search services with their settings; without it only Tavily with [searchKey] is used. */
    private val web: WebSearch = WebSearch(transport, { if (it == SearchProvider.TAVILY) searchKey() else "" }),
    /** Writes an answer from the results; null shows the results. */
    private val answer: (String, List<SearchHit>, Boolean) -> String? = { _, _, _ -> null }
) {
    fun parse(text: String): OnlineRequest? {
        val t = westernDigits(text).trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 300) return null
        val ar = t.any { it in '\u0600'..'\u06FF' }
        memes.matchEntire(t)?.let {
            return if (Extras.on(Extra.MEMES)) OnlineRequest.Memes(it.groupValues[1], ar) else OnlineRequest.Locked(ar)
        }
        papers.matchEntire(t)?.let {
            return if (Extras.on(Extra.PAPERS)) OnlineRequest.Papers(it.groupValues[1], ar) else OnlineRequest.Locked(ar)
        }
        search.matchEntire(t)?.let { return OnlineRequest.Search(it.groupValues[1], ar) }
        wiki.matchEntire(t)?.let { return OnlineRequest.Wiki(it.groupValues[1], ar) }
        weather.matchEntire(t)?.let { return OnlineRequest.Weather(it.groupValues[1], ar) }
        if (t.lowercase() in newsPhrases) return OnlineRequest.News(ar)
        return money(t, ar)
    }

    private fun money(t: String, ar: Boolean): OnlineRequest? {
        for ((regex, order) in moneyShapes) {
            val m = regex.matchEntire(t) ?: continue
            val g = m.groupValues
            val amount = if (order) g[1].toDoubleOrNull() ?: continue else 1.0
            val from = currency(if (order) g[2] else g[1]) ?: continue
            val to = currency(if (order) g[3] else g[2]) ?: continue
            return OnlineRequest.Money(amount, from, to, ar)
        }
        return null
    }

    /** Blocking: call it off the main thread. */
    fun run(request: OnlineRequest): String {
        val ar = request.arabic
        fun say(a: String, e: String) = if (ar) a else e
        if (request is OnlineRequest.Locked) return Extras.locked(ar)
        if (!enabled()) return say("وضع الاتصال مطفأ. اضغط أيقونة الاتصال.", "Online mode is off. Tap the globe icon.")
        return try {
            when (request) {
                is OnlineRequest.Search -> webSearch(request)
                is OnlineRequest.Wiki -> orElse({ wikipedia(request) }) { webSearch(OnlineRequest.Search(request.query, ar)) }
                is OnlineRequest.Weather -> weatherReport(request)
                is OnlineRequest.Money -> orElse({ exchange(request) }) { exchangeBackup(request) }
                is OnlineRequest.News -> headlines(request)
                is OnlineRequest.Locked -> Extras.locked(ar)
                is OnlineRequest.Papers -> paperSearch(request)
                is OnlineRequest.Memes -> memeLinks(request)
            }
        } catch (e: HttpStatusException) {
            if (e.code == 401) say("مفتاح البحث غير صحيح.", "The search key was rejected.")
            else say("رفضت الخدمة الطلب (${e.code}).", "The service refused the request (${e.code}).")
        } catch (e: IOException) {
            say("تعذّر الاتصال. تحقق من الإنترنت.", "Could not connect. Check the internet.")
        } catch (e: RuntimeException) {
            say("وصل رد غير مفهوم من الخدمة.", "The service sent an unreadable answer.")
        }
    }

    /** The second source answers when the first fails; with no usable second one, the first failure is reported. */
    private fun orElse(first: () -> String, second: () -> String): String = try {
        first()
    } catch (e: Exception) {
        try {
            second()
        } catch (other: Exception) {
            throw e
        }
    }

    private fun map(value: Any?) = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
    private fun list(value: Any?) = value as? List<*> ?: emptyList<Any?>()
    private fun json(text: String) = map(MiniJson.parse(text))

    private fun webSearch(r: OnlineRequest.Search): String {
        val found = web.search(r.query) ?: return if (r.arabic) {
            "أضف مفتاح بحث مجاني (Tavily أو Exa أو Brave أو Serper) في الإعدادات أولاً."
        } else {
            "Add a free search key (Tavily, Exa, Brave or Serper) in Settings first."
        }
        val skipped = found.failed.joinToString("، ") { it.title }
        // Named only when it is worth knowing: a service other than the usual one answered.
        val note = if (skipped.isEmpty() && found.provider == SearchProvider.TAVILY) "" else
            (if (r.arabic) "المصدر: " else "Source: ") + found.provider.title +
                if (skipped.isEmpty()) "" else if (r.arabic) " (تعذّر: $skipped)" else " (failed: $skipped)"
        if (found.hits.isEmpty()) return (if (r.arabic) "لا نتائج." else "No results.") + if (note.isEmpty()) "" else "\n" + note
        answer(r.query, found.hits, r.arabic)?.let { return it + if (note.isEmpty()) "" else "\n\n" + note }
        return found.hits.joinToString("\n\n") { "${it.title}\n${it.snippet.take(200)}\n${it.url}" } + if (note.isEmpty()) "" else "\n\n" + note
    }

    /** Search pages only: nothing is fetched, and the words reach a site when its button is tapped. */
    private fun memeLinks(r: OnlineRequest.Memes): String {
        val q = encode(r.query)
        val head = if (r.arabic) "صفحات البحث عن الميم، اضغط أيها تشاء:" else "Meme search pages, tap one:"
        return "$head\nhttps://www.google.com/search?udm=2&q=$q+meme\n" +
            "https://knowyourmeme.com/search?q=$q\nhttps://www.reddit.com/search/?q=$q+meme"
    }

    /** Crossref, the DOI registry: free, no key. Every line comes from the record, nothing is written by a model. */
    private fun paperSearch(r: OnlineRequest.Papers): String {
        val url = "https://api.crossref.org/works?rows=6&select=title,author,issued,DOI,container-title&query.bibliographic=" +
            encode(r.query)
        val items = list(map(json(transport.fetch(url))["message"])["items"]).map { map(it) }
        fun first(v: Any?) = (list(v).firstOrNull() as? String).orEmpty().replace(Regex("<[^>]+>"), "").trim()
        val found = items.mapNotNull { item ->
            val title = first(item["title"])
            val doi = item["DOI"] as? String
            if (title.isEmpty() || doi.isNullOrEmpty()) return@mapNotNull null
            val authors = list(item["author"]).mapNotNull { map(it)["family"] as? String }
            val names = authors.take(3).joinToString(", ") + if (authors.size > 3) " et al." else ""
            val year = (list(list(map(item["issued"])["date-parts"]).firstOrNull()).firstOrNull() as? Number)?.toInt()
            val meta = listOf(names, year?.toString().orEmpty(), first(item["container-title"]))
                .filter { it.isNotEmpty() }.joinToString(" · ")
            listOf(title, meta, "https://doi.org/$doi").filter { it.isNotEmpty() }.joinToString("\n")
        }
        if (found.isEmpty()) return if (r.arabic) "لم أجد أوراقاً. جرّب كتابة الموضوع بالإنجليزية." else "No papers found."
        val head = if (r.arabic) "من سجل Crossref. اقرأ الورقة قبل الاستشهاد بها:" else "From Crossref. Read a paper before citing it:"
        return head + "\n\n" + found.mapIndexed { i, p -> "${i + 1}. $p" }.joinToString("\n\n")
    }

    private fun wikipedia(r: OnlineRequest.Wiki): String {
        val lang = if (r.arabic) "ar" else "en"
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1" +
            "&prop=extracts&exintro=1&explaintext=1&gsrsearch=" + encode(r.query)
        val page = map(map(json(transport.fetch(url))["query"])["pages"]).values.firstOrNull()?.let { map(it) }
            ?: return if (r.arabic) "لا توجد مقالة." else "No article found."
        val title = page["title"] as? String ?: ""
        val extract = (page["extract"] as? String).orEmpty().take(900)
        return "$title\n\n$extract\n\nhttps://$lang.wikipedia.org/wiki/${encode(title.replace(' ', '_'))}"
    }

    private fun weatherReport(r: OnlineRequest.Weather): String {
        val lang = if (r.arabic) "ar" else "en"
        val saved = savedCity()
        val name: String
        val lat: Double
        val lng: Double
        val known = if (r.city.isEmpty()) saved else Prayer.find(r.city)
        if (known != null) {
            name = if (r.arabic) known.names.first() else known.names.last()
            lat = known.lat
            lng = known.lng
        } else {
            if (r.city.isEmpty()) return if (r.arabic) "اذكر المدينة، أو قل: مدينتي الخرطوم" else "Name a city, or say: my city is Khartoum"
            val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=$lang&name=" + encode(r.city)
            val place = list(json(transport.fetch(url))["results"]).firstOrNull()?.let { map(it) }
                ?: return if (r.arabic) "لم أجد هذه المدينة." else "City not found."
            name = place["name"] as? String ?: r.city
            lat = (place["latitude"] as Number).toDouble()
            lng = (place["longitude"] as Number).toDouble()
        }
        return orElse({ openMeteo(name, lat, lng, r.arabic) }) { wttr(name, lat, lng, r.arabic) }
    }

    private fun openMeteo(name: String, lat: Double, lng: Double, arabic: Boolean): String {
        val data = json(
            transport.fetch(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng&timezone=auto&forecast_days=1" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min"
            )
        )
        val now = map(data["current"])
        val day = map(data["daily"])
        fun n(v: Any?) = (v as? Number)?.let { number(it.toDouble()) } ?: "—"
        val sky = sky((now["weather_code"] as? Number)?.toInt() ?: -1, arabic)
        val max = n(list(day["temperature_2m_max"]).firstOrNull())
        val min = n(list(day["temperature_2m_min"]).firstOrNull())
        return if (arabic) {
            "$name: ${n(now["temperature_2m"])}° ($sky)، المحسوسة ${n(now["apparent_temperature"])}°\n" +
                "العظمى $max° والصغرى $min°، الرياح ${n(now["wind_speed_10m"])} كم/س\nالمصدر: Open-Meteo"
        } else {
            "$name: ${n(now["temperature_2m"])}° ($sky), feels like ${n(now["apparent_temperature"])}°\n" +
                "High $max°, low $min°, wind ${n(now["wind_speed_10m"])} km/h\nSource: Open-Meteo"
        }
    }

    private fun wttr(name: String, lat: Double, lng: Double, arabic: Boolean): String {
        val data = json(transport.fetch("https://wttr.in/$lat,$lng?format=j1"))
        val now = map(list(data["current_condition"]).first())
        val day = map(list(data["weather"]).first())
        val t = now["temp_C"] as String
        val feels = now["FeelsLikeC"] as String
        val wind = now["windspeedKmph"] as String
        val max = day["maxtempC"] as String
        val min = day["mintempC"] as String
        return if (arabic) "$name: $t°، المحسوسة $feels°\nالعظمى $max° والصغرى $min°، الرياح $wind كم/س\nالمصدر: wttr.in"
        else "$name: $t°, feels like $feels°\nHigh $max°, low $min°, wind $wind km/h\nSource: wttr.in"
    }

    private fun sky(code: Int, ar: Boolean): String {
        val (a, e) = when (code) {
            0 -> "صحو" to "clear"
            in 1..3 -> "غائم جزئياً" to "partly cloudy"
            45, 48 -> "ضباب" to "fog"
            in 51..67, in 80..82 -> "مطر" to "rain"
            in 71..77, 85, 86 -> "ثلج" to "snow"
            in 95..99 -> "عواصف رعدية" to "thunderstorm"
            else -> "—" to "—"
        }
        return if (ar) a else e
    }

    private fun exchange(r: OnlineRequest.Money): String {
        val data = json(transport.fetch("https://api.frankfurter.dev/v2/rate/${r.from}/${r.to}"))
        val rate = (data["rate"] as Number).toDouble()
        val line = "${number(r.amount)} ${r.from} = ${number(r.amount * rate)} ${r.to}"
        val date = data["date"] as? String ?: ""
        return if (r.arabic) "$line\nسعر رسمي متوسط بتاريخ $date، وقد يختلف عن سعر السوق.\nالمصدر: Frankfurter"
        else "$line\nOfficial mid rate of $date; the street rate may differ.\nSource: Frankfurter"
    }

    private fun exchangeBackup(r: OnlineRequest.Money): String {
        val data = json(transport.fetch("https://open.er-api.com/v6/latest/${r.from}"))
        val rate = (map(data["rates"])[r.to] as Number).toDouble()
        val line = "${number(r.amount)} ${r.from} = ${number(r.amount * rate)} ${r.to}"
        val date = (data["time_last_update_utc"] as? String).orEmpty().take(16)
        return if (r.arabic) "$line\nسعر تقريبي بتاريخ $date، وقد يختلف عن سعر السوق.\nRates By Exchange Rate API https://www.exchangerate-api.com"
        else "$line\nIndicative rate of $date; the street rate may differ.\nRates By Exchange Rate API https://www.exchangerate-api.com"
    }

    private fun headlines(r: OnlineRequest.News): String {
        val sources = feeds().take(3)
        if (sources.isEmpty()) {
            return if (r.arabic) "أضف مصدراً أولاً: أضف مصدر أخبار ثم رابط RSS الذي يبدأ بـ https"
            else "Add a source first: add news source followed by an https RSS link"
        }
        return sources.joinToString("\n\n") { source ->
            try {
                Feed.items(transport.fetch(source)).take(5)
                    .joinToString("\n") { "• ${it.first}\n${it.second}" }
                    .ifEmpty { source + " — ?" }
            } catch (e: IOException) {
                "$source — ${Marks.failed}"
            }
        }
    }

    private companion object {
        fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

        val memes = rx("^(?:(?:(?:ابحث|دور|فتش)\\s+(?:لي\\s+)?عن\\s+)?(?:ميم|ميمز)(?:\\s+(?:عن|حول))?|(?:find|search)\\s+(?:a\\s+)?memes?(?:\\s+(?:about|for|on))?)\\s+(.+)$")
        val papers = rx("^(?:(?:ابحث|دور|فتش)\\s+(?:لي\\s+)?عن\\s+(?:أوراق|اوراق)(?:\\s+(?:علمية|بحثية))?\\s+(?:عن|حول|في)|(?:أوراق|اوراق)\\s+(?:علمية|بحثية)\\s+(?:عن|حول|في)|(?:find|search)\\s+(?:research\\s+|scientific\\s+)?papers\\s+(?:about|on))\\s+(.+)$")
        val search = rx("^(?:(?:ابحث|دور|فتش)\\s+(?:في|ب)\\s*(?:الانترنت|الإنترنت|النت|الويب|قوقل|جوجل)\\s+(?:عن|على)|ابحث أونلاين عن|search (?:the )?(?:web|internet|online) for|google)\\s+(.+)$")
        val wiki = rx("^(?:ويكيبيديا|wikipedia)\\s*[:\\s]\\s*(.+)$")
        val weather = rx("^(?:(?:كيف\\s+|ما هو\\s+|ما\\s+)?(?:حالة\\s+)?(?:الطقس|طقس)|weather|what(?:'s| is) the weather)(?:\\s+(?:اليوم|today))?(?:\\s+(?:في|in)\\s+(.+?))?(?:\\s+(?:اليوم|today))?$")
        val newsPhrases = setOf("الأخبار", "الاخبار", "آخر الأخبار", "اخر الاخبار", "news", "latest news", "headlines")

        /** true: amount, from, to. false: from, to. */
        val moneyShapes = listOf(
            rx("^(?:(?:حول|حوّل|convert|كم)\\s+)?(\\d+(?:\\.\\d+)?)\\s*(.+?)\\s+(?:إلى|الى|to|in|بال|كم بال)\\s*(.+)$") to true,
            rx("^(?:سعر(?: صرف)?|exchange rate)\\s+(.+?)\\s+(?:مقابل|إلى|الى|to|بال)\\s*(.+)$") to false,
        )

        val currencies: Map<String, String> = listOf(
            "USD" to "دولار|دولار أمريكي|دولار امريكي|dollar|dollars",
            "EUR" to "يورو|euro|euros",
            "GBP" to "جنيه استرليني|استرليني|إسترليني|sterling|british pound",
            "SDG" to "جنيه سوداني|سوداني|sudanese pound",
            "EGP" to "جنيه مصري|مصري|egyptian pound",
            "SAR" to "ريال|ريال سعودي|سعودي|saudi riyal|riyal",
            "AED" to "درهم|درهم إماراتي|درهم اماراتي|dirham",
            "QAR" to "ريال قطري|قطري",
            "IQD" to "دينار عراقي|عراقي|iraqi dinar",
            "KWD" to "دينار كويتي|كويتي|kuwaiti dinar",
            "JOD" to "دينار أردني|دينار اردني",
            "TRY" to "ليرة تركية|تركي|turkish lira",
            "JPY" to "ين|ين ياباني|yen",
            "CNY" to "يوان|yuan",
        ).flatMap { (code, names) -> names.split('|').map { it to code } }.toMap()

        private val codes = currencies.values.toSet() + setOf("CHF", "CAD", "AUD", "INR", "MYR", "OMR", "BHD", "LYD", "MAD", "TND", "DZD", "SYP", "LBP", "YER", "ETB")

        /** Accepts "الدولار", "بالجنيه السوداني" or an ISO code. */
        fun currency(name: String): String? {
            val clean = name.trim().lowercase()
            val code = clean.uppercase()
            if (code in codes) return code
            val bare = clean.split(' ').joinToString(" ") { word ->
                word.removePrefix("بال").removePrefix("ال")
            }
            return currencies[bare] ?: currencies[clean]
        }
    }
}

/** Titles and links of an RSS or Atom document, without an XML library. */
object Feed {
    private val block = Regex("<(item|entry)[\\s>].*?</\\1>", RegexOption.DOT_MATCHES_ALL)
    private val title = Regex("<title[^>]*>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
    private val link = Regex("<link>\\s*(.*?)\\s*</link>|<link[^>]*href=\"([^\"]+)\"", RegexOption.DOT_MATCHES_ALL)

    private fun clean(raw: String) = raw.replace("<![CDATA[", "").replace("]]>", "")
        .replace(Regex("<[^>]+>"), "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&").trim()

    fun items(xml: String): List<Pair<String, String>> = block.findAll(xml).take(20).mapNotNull { m ->
        val name = title.find(m.value)?.let { clean(it.groupValues[1]) } ?: return@mapNotNull null
        val url = link.find(m.value)?.let { clean(it.groupValues[1].ifEmpty { it.groupValues[2] }) }.orEmpty()
        name to url
    }.toList()
}
