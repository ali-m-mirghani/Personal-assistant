package com.personal.assistant.features

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class City(val lat: Double, val lng: Double, val zone: String, val method: String, val names: List<String>)

/** Local astronomical calculation; mosque timetables may differ by a few minutes. */
object Prayer {
    private fun city(lat: Double, lng: Double, zone: String, method: String, vararg names: String) =
        City(lat, lng, zone, method, names.toList())

    val cities = listOf(
        city(15.50, 32.56, "Africa/Khartoum", "egypt", "الخرطوم", "khartoum"),
        city(15.64, 32.48, "Africa/Khartoum", "egypt", "أم درمان", "ام درمان", "omdurman"),
        city(19.62, 37.22, "Africa/Khartoum", "egypt", "بورتسودان", "port sudan"),
        city(30.04, 31.24, "Africa/Cairo", "egypt", "القاهرة", "cairo"),
        city(31.20, 29.92, "Africa/Cairo", "egypt", "الإسكندرية", "الاسكندرية", "alexandria"),
        city(21.42, 39.83, "Asia/Riyadh", "makkah", "مكة", "mecca", "makkah"),
        city(24.47, 39.61, "Asia/Riyadh", "makkah", "المدينة المنورة", "المدينة", "medina"),
        city(21.54, 39.17, "Asia/Riyadh", "makkah", "جدة", "jeddah"),
        city(24.71, 46.68, "Asia/Riyadh", "makkah", "الرياض", "riyadh"),
        city(33.31, 44.37, "Asia/Baghdad", "mwl", "بغداد", "baghdad"),
        city(30.51, 47.78, "Asia/Baghdad", "mwl", "البصرة", "basra"),
        city(36.34, 43.13, "Asia/Baghdad", "mwl", "الموصل", "mosul"),
        city(36.19, 44.01, "Asia/Baghdad", "mwl", "أربيل", "اربيل", "erbil"),
        city(32.00, 44.34, "Asia/Baghdad", "jafari", "النجف", "najaf"),
        city(32.62, 44.02, "Asia/Baghdad", "jafari", "كربلاء", "karbala"),
        city(25.20, 55.27, "Asia/Dubai", "mwl", "دبي", "dubai"),
        city(25.29, 51.53, "Asia/Qatar", "makkah", "الدوحة", "doha"),
        city(29.38, 47.99, "Asia/Kuwait", "mwl", "الكويت", "kuwait"),
        city(31.95, 35.93, "Asia/Amman", "mwl", "عمان", "amman"),
        city(31.78, 35.23, "Asia/Jerusalem", "mwl", "القدس", "jerusalem"),
        city(33.51, 36.29, "Asia/Damascus", "mwl", "دمشق", "damascus"),
        city(33.89, 35.50, "Asia/Beirut", "mwl", "بيروت", "beirut"),
        city(41.01, 28.98, "Europe/Istanbul", "mwl", "إسطنبول", "اسطنبول", "istanbul"),
        city(51.51, -0.13, "Europe/London", "mwl", "لندن", "london"),
    )

    val methods = mapOf(
        "egypt" to listOf("مصر", "egypt"), "makkah" to listOf("أم القرى", "ام القرى", "umm al qura", "makkah"),
        "mwl" to listOf("رابطة العالم الإسلامي", "رابطة", "mwl"), "karachi" to listOf("كراتشي", "karachi"),
        "jafari" to listOf("جعفري", "الجعفري", "jafari")
    )

    fun find(name: String): City? = cities.firstOrNull { name.trim().lowercase() in it.names }

    private fun rad(d: Double) = Math.toRadians(d)
    private fun fix(a: Double, m: Double) = ((a % m) + m) % m

    /** Fajr, sunrise, dhuhr, asr, maghrib, isha as "HH:mm", or "—" where the sun never reaches the angle. */
    fun times(city: City, date: LocalDate, method: String = city.method): List<String> {
        val d = date.toEpochDay() + 2440587.5 + 0.5 - city.lng / 360 - 2451545.0
        val g = rad(fix(357.529 + 0.98560028 * d, 360.0))
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = rad(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val e = rad(23.439 - 0.00000036 * d)
        val ra = fix(Math.toDegrees(atan2(cos(e) * sin(l), cos(l))) / 15, 24.0)
        var eqt = q / 15 - ra
        if (eqt > 12) eqt -= 24
        if (eqt < -12) eqt += 24
        val decl = asin(sin(e) * sin(l))
        val offset = date.atTime(12, 0).atZone(ZoneId.of(city.zone)).offset.totalSeconds / 3600.0
        val noon = 12 + offset - city.lng / 15 - eqt
        val lat = rad(city.lat)

        /** Hours between noon and the sun at [altitude] degrees. */
        fun arc(altitude: Double): Double =
            Math.toDegrees(acos((sin(rad(altitude)) - sin(lat) * sin(decl)) / (cos(lat) * cos(decl)))) / 15

        val (fajr, isha) = when (method) {
            "egypt" -> 19.5 to 17.5
            "makkah" -> 18.5 to 0.0
            "karachi" -> 18.0 to 18.0
            "jafari" -> 16.0 to 14.0
            else -> 18.0 to 17.0
        }
        val asr = Math.toDegrees(atan(1 / (1 + tan(abs(lat - decl)))))
        val maghrib = noon + arc(if (method == "jafari") -4.0 else -0.833)
        val ishaTime = if (method == "makkah") maghrib + 1.5 else noon + arc(-isha)
        return listOf(noon - arc(-fajr), noon - arc(-0.833), noon, noon + arc(asr), maghrib, ishaTime).map { format(it) }
    }

    private fun format(hours: Double): String {
        if (hours.isNaN()) return "—"
        val minutes = fix((hours * 60).roundToInt().toDouble(), 1440.0).toInt()
        return "%02d:%02d".format(java.util.Locale.US, minutes / 60, minutes % 60)
    }

    /** Degrees clockwise from true north. */
    fun qibla(city: City): Int {
        val lat = rad(city.lat)
        val kaaba = rad(21.4225)
        val diff = rad(39.8262 - city.lng)
        val angle = atan2(sin(diff), cos(lat) * tan(kaaba) - sin(lat) * cos(diff))
        return fix(Math.toDegrees(angle), 360.0).roundToInt()
    }
}
