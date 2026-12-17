package fr.ridesight.regles

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Lever et coucher du soleil (approximation de la NOAA, à quelques minutes près) pour le thème jour/nuit. */
object Soleil {
    private val PARIS = ZoneId.of("Europe/Paris")

    /** Heures de lever et de coucher à Paris, à cette date et cette position. */
    fun leverCoucher(jour: LocalDate, p: Position = Position(48.8566, 2.3522)): Pair<LocalTime, LocalTime> {
        val n = jour.dayOfYear
        val g = 2 * Math.PI / 365 * (n - 1)
        val eqTemps = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val lat = Math.toRadians(p.latitude)
        val ha = Math.toDegrees(acos(cos(Math.toRadians(90.833)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)))
        val midiUtc = 720 - 4 * p.longitude - eqTemps
        fun heure(minutesUtc: Double): LocalTime {
            val utc = jour.atStartOfDay(ZoneId.of("UTC")).plusSeconds((minutesUtc * 60).toLong())
            return ZonedDateTime.ofInstant(utc.toInstant(), PARIS).toLocalTime()
        }
        return heure(midiUtc - 4 * ha) to heure(midiUtc + 4 * ha)
    }

    /** Thème clair entre le lever et le coucher du soleil, sombre le reste du temps. */
    fun faitJour(maintenant: ZonedDateTime, p: Position = Position(48.8566, 2.3522)): Boolean {
        val local = maintenant.withZoneSameInstant(PARIS)
        val (lever, coucher) = leverCoucher(local.toLocalDate(), p)
        val t = local.toLocalTime()
        return !t.isBefore(lever) && t.isBefore(coucher)
    }
}
