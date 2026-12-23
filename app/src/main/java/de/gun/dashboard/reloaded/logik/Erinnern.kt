package de.gun.dashboard.reloaded.logik

import de.gun.dashboard.reloaded.daten.EigenerTermin
import de.gun.dashboard.reloaded.geraet.GeraetTermin
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Beginn eines (Serien-)Termins: Uhrzeit in der Zone des Termins. */
data class TerminBeginn(val zeit: LocalDateTime, val zone: ZoneId, val ganztags: Boolean)

/** Eine Erinnerung: Zeitpunkt als Uhrzeit des Geräts, [minuten] vor dem [beginn]. */
data class TerminErinnerung(val zeit: LocalDateTime, val beginn: TerminBeginn, val minuten: Int)

const val TAG_MIN = 1440

/** Vorschläge für Erinnerungszeiten (Minuten vorher). */
val ERINNERUNG_ZEITEN = listOf(0, 10, 15, 30, 60, 120, TAG_MIN, 2 * TAG_MIN, 7 * TAG_MIN)
val ERINNERUNG_TAGE = listOf(0, TAG_MIN, 2 * TAG_MIN, 7 * TAG_MIN)

/** Ganztägige Termine kennen nur ganze Tage; angefangene zählen als Vortag. */
fun erinnerungTage(minuten: Int): Int = if (minuten <= 0) 0 else (minuten + TAG_MIN - 1) / TAG_MIN

/** "30 Min vorher", "1 Tag vorher", "Zum Beginn"; ganztägig "Vortag" bzw. "Am selben Tag". */
fun erinnerungText(minuten: Int, ganztags: Boolean = false): String {
    if (ganztags) return when (val t = erinnerungTage(minuten)) {
        0 -> "Am selben Tag"
        1 -> "Vortag"
        7 -> "1 Woche vorher"
        else -> "$t Tage vorher"
    }
    return when {
        minuten <= 0 -> "Zum Beginn"
        minuten % (7 * TAG_MIN) == 0 -> (minuten / (7 * TAG_MIN)).let { if (it == 1) "1 Woche vorher" else "$it Wochen vorher" }
        minuten % TAG_MIN == 0 -> (minuten / TAG_MIN).let { if (it == 1) "1 Tag vorher" else "$it Tage vorher" }
        minuten % 60 == 0 -> "${minuten / 60} Std vorher"
        else -> "$minuten Min vorher"
    }
}

/** Erinnerungszeiten eines Termins: eigene, sonst die Standardzeiten (ganztägig: Vortag). */
fun erinnerungMinuten(t: EigenerTermin, ganztags: Boolean, standard: List<Int>): List<Int> {
    val l = t.erinnerungen ?: if (ganztags) listOf(TAG_MIN) else standard
    return (if (ganztags) l.map { erinnerungTage(it) * TAG_MIN } else l.map { maxOf(0, it) }).distinct().sortedDescending()
}

/**
 * Alle Beginne eines eigenen Termins ab [ab] (Uhrzeit des Geräts). Liegt der Termin im Gerätekalender,
 * gelten dessen Vorkommen – dort verschobene oder einzeln gelöschte Termine erinnern dann richtig bzw. nicht.
 */
fun terminBeginne(t: EigenerTermin, geraetTermine: List<GeraetTermin>, ab: LocalDateTime): List<TerminBeginn> {
    val eigeneZone = Zeitzonen.zoneOder(t.zeitzone)
    val id = t.nativId.toLongOrNull()
    val imGeraet = if (id == null) emptyList() else geraetTermine.filter { it.eventId == id }
    if (imGeraet.isNotEmpty()) return imGeraet.map { g ->
        if (g.ganztags) TerminBeginn(g.start, eigeneZone, true)
        else {
            val zone = Zeitzonen.zoneOder(g.zone, eigeneZone)
            TerminBeginn(Instant.ofEpochMilli(g.rohBeginn).atZone(zone).toLocalDateTime(), zone, false)
        }
    }
    val s = parseDE(t.von) ?: return emptyList()
    val erster = if (t.ganztags) s.atStartOfDay() else s.atTime(zeitAus(t.zeitVon) ?: LocalTime.of(8, 0))
    val regel = wdhZuRegel(t.wiederholung).ifBlank { null } ?: return listOf(TerminBeginn(erster, eigeneZone, t.ganztags))
    // Jahrestermine weiter voraus, damit auch der 29. Februar gefunden wird
    val tage = if (t.wiederholung == "yearly") 1500L else 400L
    return expandiere(erster, null, t.ganztags, regel, ab.minusDays(2), ab.plusDays(tage))
        .map { TerminBeginn(it.start, eigeneZone, t.ganztags) }
}

/** Zeitpunkt der Erinnerung als Uhrzeit des Geräts; ganztägig zur eingestellten Uhrzeit, am selben Tag um 7 Uhr. */
fun erinnerungZeit(b: TerminBeginn, minuten: Int, ganztagsZeit: LocalTime, geraet: ZoneId): LocalDateTime {
    if (b.ganztags) {
        val tage = erinnerungTage(minuten)
        return if (tage == 0) b.zeit.toLocalDate().atTime(7, 0) else b.zeit.toLocalDate().minusDays(tage.toLong()).atTime(ganztagsZeit)
    }
    return Zeitzonen.umrechnen(b.zeit, b.zone, geraet).minusMinutes(minuten.toLong())
}

/**
 * Anstehende Erinnerungen an einen eigenen Termin nach [jetzt]. Bei Serien alle der nächsten [serienTage] Tage,
 * mindestens aber die nächste – spätere kommen bei der täglichen Neuplanung hinzu.
 */
fun terminErinnerungen(
    t: EigenerTermin, standard: List<Int>, ganztagsZeit: LocalTime, jetzt: LocalDateTime,
    geraet: ZoneId = ZoneId.systemDefault(), geraetTermine: List<GeraetTermin> = emptyList(), serienTage: Long = 35,
): List<TerminErinnerung> {
    val beginne = terminBeginne(t, geraetTermine, jetzt)
    val alle = beginne.flatMap { b ->
        erinnerungMinuten(t, b.ganztags, standard).map { TerminErinnerung(erinnerungZeit(b, it, ganztagsZeit, geraet), b, it) }
    }.filter { it.zeit.isAfter(jetzt) }.sortedBy { it.zeit }
    if (beginne.size <= 1) return alle
    val grenze = jetzt.plusDays(serienTage)
    return alle.filter { !it.zeit.isAfter(grenze) }.ifEmpty { alle.take(1) }
}

/**
 * Text der Benachrichtigung, die am Tag [am] erscheint. Uhrzeit in der Anzeigezone,
 * bei anderer Terminzone zusätzlich die Ortszeit dort.
 */
fun beginnText(b: TerminBeginn, am: LocalDate, anzeige: ZoneId = Zeitzonen.anzeige): String {
    fun tag(d: LocalDate) = WOCHENTAGE[d.dayOfWeek.value - 1] + " " + zwei(d.dayOfMonth) + "." + zwei(d.monthValue) + "."
    if (b.ganztags) {
        val d = b.zeit.toLocalDate()
        return when (d) {
            am -> "Heute ganztägig"
            am.plusDays(1) -> "Morgen ganztägig"
            else -> "Ganztägig am " + tag(d)
        }
    }
    val hier = Zeitzonen.umrechnen(b.zeit, b.zone, anzeige)
    val dort = if (hier == b.zeit) "" else " (" + b.zeit.hhmm() + " " + Zeitzonen.name(b.zone.id) + ")"
    return (if (hier.toLocalDate() == am) "Beginnt um " else "Beginnt am " + tag(hier.toLocalDate()) + " um ") + hier.hhmm() + dort
}

/** Ort, zu dem sich navigieren lässt; Links (Videokonferenz) zählen nicht. */
fun navigationsZiel(ort: String): String? =
    ort.trim().takeIf { it.length >= 3 && !it.contains("://") && !it.startsWith("www.", true) }

/** Geteilten Text in Überschrift (erste Zeile bzw. Betreff) und übrigen Text zerlegen. */
fun geteiltZerlegen(text: String, betreff: String = ""): Pair<String, String> {
    val t = text.trim()
    val b = betreff.trim()
    if (b.isNotEmpty() && !t.startsWith(b)) return b.take(MAX_TITEL) to t
    val erste = t.lineSequence().firstOrNull()?.trim() ?: ""
    val rest = t.removePrefix(erste).trim()
    if (erste.length <= MAX_TITEL) return erste to rest
    // Lange erste Zeile: an der Wortgrenze kürzen und den vollen Text behalten
    val kurz = erste.take(MAX_TITEL).substringBeforeLast(' ', erste.take(MAX_TITEL)).trimEnd(',', '.', ';', ':') + " …"
    return kurz to t
}

private const val MAX_TITEL = 100
