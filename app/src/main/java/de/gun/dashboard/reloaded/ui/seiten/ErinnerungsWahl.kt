package de.gun.dashboard.reloaded.ui.seiten

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.gun.dashboard.reloaded.logik.ERINNERUNG_TAGE
import de.gun.dashboard.reloaded.logik.ERINNERUNG_ZEITEN
import de.gun.dashboard.reloaded.logik.TAG_MIN
import de.gun.dashboard.reloaded.logik.erinnerungTage
import de.gun.dashboard.reloaded.logik.erinnerungText
import de.gun.dashboard.reloaded.ui.Auswahl
import de.gun.dashboard.reloaded.ui.Etikett
import de.gun.dashboard.reloaded.ui.Feld
import de.gun.dashboard.reloaded.ui.Knopf
import de.gun.dashboard.reloaded.ui.KnopfArt
import de.gun.dashboard.reloaded.ui.Knopfreihe
import de.gun.dashboard.reloaded.ui.Pille

/** Höchstens ein Jahr vorher. */
private const val MAX_MINUTEN = 366 * TAG_MIN

/**
 * Mehrere Erinnerungszeiten antippen oder frei eingeben. [wert] in Minuten vorher:
 * null = [vorgabe] (z. B. „Standard: 15 Min vorher“; ohne Vorgabe nicht wählbar), leer = keine.
 */
@Composable
fun ErinnerungsWahl(titel: String, wert: List<Int>?, ganztags: Boolean, vorgabe: String?, onWert: (List<Int>?) -> Unit) {
    var eigene by remember { mutableStateOf(false) }
    var anzahl by remember { mutableStateOf("") }
    var einheit by remember { mutableStateOf("60") }

    // Ganztägige Termine rechnen in ganzen Tagen
    val gewaehlt = wert?.map { if (ganztags) erinnerungTage(it) * TAG_MIN else it }?.distinct()
    val vorschlaege = if (ganztags) ERINNERUNG_TAGE else ERINNERUNG_ZEITEN
    val zeiten = (vorschlaege + gewaehlt.orEmpty()).distinct().sorted()

    Etikett(titel)
    Knopfreihe {
        if (vorgabe != null) Pille(vorgabe, wert == null) { onWert(null) }
        Pille("Keine", gewaehlt != null && gewaehlt.isEmpty()) { onWert(emptyList()) }
        zeiten.forEach { min ->
            val an = gewaehlt != null && min in gewaehlt
            Pille(erinnerungText(min, ganztags), an) {
                onWert((if (an) gewaehlt.orEmpty() - min else gewaehlt.orEmpty() + min).sorted())
            }
        }
        Knopf(if (eigene) "✕ Eigene Zeit" else "+ Eigene Zeit", klein = true) { eigene = !eigene }
    }
    if (eigene) {
        val faktor = if (ganztags && einheit.toInt() < TAG_MIN) TAG_MIN else einheit.toInt()
        val einheiten = listOf("1" to "Minuten", "60" to "Stunden", "$TAG_MIN" to "Tage", "${7 * TAG_MIN}" to "Wochen")
        val minuten = anzahl.toLongOrNull()?.times(faktor)?.takeIf { it in 1L..MAX_MINUTEN.toLong() }?.toInt()
        Row {
            Feld(anzahl, { anzahl = it.filter(Char::isDigit).take(5) }, "Anzahl", Modifier.weight(0.7f), platzhalter = "z. B. 3", tastatur = KeyboardType.Number)
            Spacer(Modifier.width(8.dp))
            Auswahl("Einheit", if (ganztags) einheiten.drop(2) else einheiten, faktor.toString(), Modifier.weight(1f)) { einheit = it }
        }
        Knopfreihe {
            Knopf("+ Hinzufügen", art = KnopfArt.PRIMAER, klein = true, aktiv = minuten != null) {
                if (minuten != null) onWert((gewaehlt.orEmpty() + minuten).distinct().sorted())
                anzahl = ""; eigene = false
            }
        }
    }
}

/** "1 Tag vorher, 30 Min vorher" oder "Keine". */
fun erinnerungenText(minuten: List<Int>, ganztags: Boolean): String =
    if (minuten.isEmpty()) "Keine" else minuten.joinToString(", ") { erinnerungText(it, ganztags) }
