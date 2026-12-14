package com.kameri.muzik.data

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Namaz vakitleri, telefonda hesaplanır (Diyanet'e yakın: sabah 18°, yatsı 17°,
 * ikindi gölge 1 kat; öğle +5, ikindi +4, akşam +7 dk temkin). Yaklaşıktır.
 */
object Prayer {

    val names = linkedMapOf("fajr" to "Sabah", "dhuhr" to "Öğle", "asr" to "İkindi", "maghrib" to "Akşam", "isha" to "Yatsı")

    val cities: Map<String, Pair<Double, Double>> = linkedMapOf(
        "Adana" to (37.00 to 35.32), "Adıyaman" to (37.76 to 38.28), "Afyonkarahisar" to (38.76 to 30.54), "Ağrı" to (39.72 to 43.05),
        "Aksaray" to (38.37 to 34.03), "Amasya" to (40.65 to 35.83), "Ankara" to (39.93 to 32.86), "Antalya" to (36.89 to 30.71),
        "Ardahan" to (41.11 to 42.70), "Artvin" to (41.18 to 41.82), "Aydın" to (37.85 to 27.85), "Balıkesir" to (39.65 to 27.88),
        "Bartın" to (41.63 to 32.34), "Batman" to (37.88 to 41.13), "Bayburt" to (40.26 to 40.23), "Bilecik" to (40.14 to 29.98),
        "Bingöl" to (38.88 to 40.50), "Bitlis" to (38.40 to 42.11), "Bolu" to (40.74 to 31.61), "Burdur" to (37.72 to 30.29),
        "Bursa" to (40.19 to 29.06), "Çanakkale" to (40.15 to 26.41), "Çankırı" to (40.60 to 33.62), "Çorum" to (40.55 to 34.95),
        "Denizli" to (37.78 to 29.09), "Diyarbakır" to (37.91 to 40.24), "Düzce" to (40.84 to 31.16), "Edirne" to (41.68 to 26.56),
        "Elazığ" to (38.68 to 39.22), "Erzincan" to (39.75 to 39.49), "Erzurum" to (39.90 to 41.27), "Eskişehir" to (39.78 to 30.52),
        "Gaziantep" to (37.07 to 37.38), "Giresun" to (40.91 to 38.39), "Gümüşhane" to (40.46 to 39.48), "Hakkâri" to (37.58 to 43.74),
        "Hatay" to (36.20 to 36.16), "Iğdır" to (39.92 to 44.04), "Isparta" to (37.76 to 30.55), "İstanbul" to (41.01 to 28.98),
        "İzmir" to (38.42 to 27.14), "Kahramanmaraş" to (37.58 to 36.94), "Karabük" to (41.20 to 32.62), "Karaman" to (37.18 to 33.22),
        "Kars" to (40.60 to 43.10), "Kastamonu" to (41.38 to 33.78), "Kayseri" to (38.73 to 35.49), "Kilis" to (36.72 to 37.12),
        "Kırıkkale" to (39.85 to 33.51), "Kırklareli" to (41.73 to 27.22), "Kırşehir" to (39.15 to 34.16), "Kocaeli" to (40.77 to 29.92),
        "Konya" to (37.87 to 32.48), "Kütahya" to (39.42 to 29.98), "Malatya" to (38.35 to 38.31), "Manisa" to (38.61 to 27.43),
        "Mardin" to (37.31 to 40.74), "Mersin" to (36.81 to 34.64), "Muğla" to (37.22 to 28.36), "Muş" to (38.75 to 41.51),
        "Nevşehir" to (38.62 to 34.71), "Niğde" to (37.97 to 34.68), "Ordu" to (40.98 to 37.88), "Osmaniye" to (37.07 to 36.25),
        "Rize" to (41.02 to 40.52), "Sakarya" to (40.78 to 30.40), "Samsun" to (41.29 to 36.33), "Şanlıurfa" to (37.16 to 38.79),
        "Siirt" to (37.93 to 41.94), "Sinop" to (42.03 to 35.15), "Şırnak" to (37.52 to 42.46), "Sivas" to (39.75 to 37.02),
        "Tekirdağ" to (40.98 to 27.51), "Tokat" to (40.31 to 36.55), "Trabzon" to (41.00 to 39.72), "Tunceli" to (39.11 to 39.55),
        "Uşak" to (38.68 to 29.41), "Van" to (38.49 to 43.38), "Yalova" to (40.65 to 29.27), "Yozgat" to (39.82 to 34.81),
        "Zonguldak" to (41.46 to 31.80),
    )

    private const val R = Math.PI / 180
    private const val D = 180 / Math.PI

    /** Bugünün vakitleri, yerel saatle ondalık saat olarak (13.5 = 13:30). */
    fun times(city: String, cal: Calendar = Calendar.getInstance()): Map<String, Double> {
        val (lat, lng) = cities[city] ?: cities.getValue("İstanbul")
        val tz = TimeZone.getDefault().getOffset(cal.timeInMillis) / 3600000.0
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear(); set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
        }
        val jd = utc.timeInMillis / 86400000.0 + 2440587.5 - lng / 360

        fun sun(t: Double): Pair<Double, Double> {
            val d = jd + t - 2451545.0
            val g = (357.529 + 0.98560028 * d) % 360
            val q = (280.459 + 0.98564736 * d) % 360
            val l = (q + 1.915 * sin(g * R) + 0.020 * sin(2 * g * R)) % 360
            val e = 23.439 - 0.00000036 * d
            val ra = atan2(cos(e * R) * sin(l * R), cos(l * R)) * D / 15
            var eqt = q / 15 - (((ra % 24) + 24) % 24)
            eqt = (((eqt + 12) % 24) + 24) % 24 - 12
            return asin(sin(e * R) * sin(l * R)) * D to eqt
        }
        fun noon(t: Double) = 12 - sun(t).second
        fun angleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sun(t).first
            val x = (-sin(angle * R) - sin(decl * R) * sin(lat * R)) / (cos(decl * R) * cos(lat * R))
            if (x > 1 || x < -1) return Double.NaN
            val tt = acos(x) * D / 15
            return noon(t) + if (ccw) -tt else tt
        }
        fun asr(t: Double): Double {
            val decl = sun(t).first
            val a = -atan(1 / (1 + tan(abs(lat - decl) * R))) * D
            return angleTime(a, t, false)
        }
        fun fix(h: Double) = h + tz - lng / 15
        return linkedMapOf(
            "fajr" to fix(angleTime(18.0, 5 / 24.0, true)),
            "sunrise" to fix(angleTime(0.833, 6 / 24.0, true)) - 7 / 60.0,
            "dhuhr" to fix(noon(12 / 24.0)) + 5 / 60.0,
            "asr" to fix(asr(13 / 24.0)) + 4 / 60.0,
            "maghrib" to fix(angleTime(0.833, 18 / 24.0, false)) + 7 / 60.0,
            "isha" to fix(angleTime(17.0, 18 / 24.0, false)),
        )
    }

    fun hm(h: Double): String {
        if (h.isNaN()) return "–"
        val m = Math.round(h * 60).toInt()
        return "%02d:%02d".format((m / 60) % 24, m % 60)
    }
}
