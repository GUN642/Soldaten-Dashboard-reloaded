package de.gun.dashboard.reloaded.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.gun.dashboard.reloaded.MainActivity
import de.gun.dashboard.reloaded.daten.Speicher
import de.gun.dashboard.reloaded.geraet.GeraeteKalender
import de.gun.dashboard.reloaded.geraet.Kontakte
import de.gun.dashboard.reloaded.logik.MONATE_KURZ
import de.gun.dashboard.reloaded.logik.WOCHENTAGE
import de.gun.dashboard.reloaded.logik.kalenderwoche
import java.time.LocalDate

/** Eine Kachel: Uhrzeit und Titel; ziel "tag" kennzeichnet eine Tagesüberschrift. */
data class Kachel(val zeit: String, val titel: String, val ziel: String, val aufgabeId: String = "")

/** Termine als kompakte Kacheln untereinander – im Stil der VOID-Favoriten. */
class KachelWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Speicher.init(context)
        if (GeraeteKalender.darfLesen(context) &&
            System.currentTimeMillis() - GeraeteKalender.stand.value > 20 * 60_000
        ) {
            GeraeteKalender.einlesen(context)
            if (Speicher.aktuell.nativ.kontaktdaten) Kontakte.einlesen(context)
        }
        provideContent {
            val d by Speicher.daten.collectAsState()
            val termine by GeraeteKalender.termine.collectAsState()
            val heute = LocalDate.now()
            val kacheln = remember(d, termine, heute) { kachelnBilden(AgendaWidget.zeilenBilden()) }
            val w = d.widget
            WidgetRahmen { KachelInhalt(kacheln, w.modus == "hell", ((w.deckkraft ?: 85).coerceIn(0, 100)) / 100f, heute, w.endzeit) }
        }
    }

    companion object {
        /** Aus den Agenda-Zeilen; „Heute“ bekommt keine eigene Überschrift. */
        fun kachelnBilden(zeilen: List<WidgetZeile>, endzeit: Boolean = Speicher.aktuell.widget.endzeit): List<Kachel> {
            val aus = mutableListOf<Kachel>()
            for (z in zeilen) {
                if (z.art == "tag") {
                    if (!z.titel.startsWith("Heute")) aus += Kachel("", z.titel + if (z.unter.isNotEmpty()) " · " + z.unter else "", "tag")
                    continue
                }
                val teile = z.zeit.split("|")
                val uhr = when {
                    teile[0].isEmpty() -> "ganztägig"
                    endzeit && teile.size > 1 -> teile[0] + "–" + teile[1]
                    else -> teile[0]
                }
                aus += Kachel(uhr, z.titel.removePrefix("☐ "), z.ziel, z.aufgabeId)
            }
            return aus
        }
    }
}

private fun appAktion(ziel: String): Action = actionStartActivity(
    Intent().setClassName("de.gun.dashboard.reloaded", MainActivity::class.java.name).putExtra("ziel", ziel)
)

@Composable
private fun KachelInhalt(kacheln: List<Kachel>, hell: Boolean, deck: Float, heute: LocalDate, endzeit: Boolean) {
    val hg = (if (hell) Color.White else Color.Black).copy(alpha = deck)
    val kachelHg = if (hell) Color(0xFFEDEDED) else Color(0xFF1E1E1E)
    val text = if (hell) Color(0xFF111111) else Color.White
    val leise = if (hell) Color(0xFF6A6A6A) else Color(0xFF9B9B9B)
    val rot = Color(0xFFD71921)
    val breite = LocalWidgetSchrift.current.breite
    val alsBild = zeilenAlsBild(kacheln.map { it.titel })

    Column(GlanceModifier.fillMaxSize().background(hg).cornerRadius(26.dp).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
        Row(GlanceModifier.fillMaxWidth().clickable(appAktion("kalender")), verticalAlignment = Alignment.CenterVertically) {
            WidgetText("TERMINE", text, 21.sp, fett = true)
            WidgetText(".", rot, 21.sp, fett = true)
            Spacer(GlanceModifier.width(10.dp))
            WidgetText(
                WOCHENTAGE[heute.dayOfWeek.value - 1].uppercase() + " " + heute.dayOfMonth + ". " +
                    MONATE_KURZ[heute.monthValue - 1].uppercase() + " · KW " + kalenderwoche(heute),
                leise, 12.sp, GlanceModifier.defaultWeight(), zeilen = 1, einpassen = true,
                maxBreite = breite - 76.dp - chakraBreite("TERMINE.", 21.sp, fett = true)
            )
            Box(
                GlanceModifier.size(38.dp).cornerRadius(19.dp).background(rot).clickable(appAktion("neuerTermin")),
                contentAlignment = Alignment.Center
            ) {
                WidgetText("+", Color.White, 22.sp, fett = true, zentriert = true)
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        if (kacheln.isEmpty()) {
            Box(GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(kachelHg).padding(horizontal = 12.dp, vertical = 9.dp).clickable(appAktion("kalender"))) {
                WidgetText("Keine Termine.", leise, 13.sp)
            }
        } else {
            LazyColumn(GlanceModifier.fillMaxSize()) {
                itemsIndexed(kacheln) { i, k -> KachelAnzeigen(k, kachelHg, text, leise, rot, endzeit, i < alsBild) }
            }
        }
    }
}

@Composable
private fun KachelAnzeigen(k: Kachel, hg: Color, text: Color, leise: Color, rot: Color, endzeit: Boolean, alsBild: Boolean) {
    val zeitBreite = if (endzeit) 82.dp else 46.dp
    val titelBreite = LocalWidgetSchrift.current.breite - 66.dp - zeitBreite
    if (k.ziel == "tag") {
        WidgetText(
            k.titel.uppercase(), leise, 10.sp, GlanceModifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
            fett = true, mono = true, zeilen = 1, maxBreite = LocalWidgetSchrift.current.breite - 32.dp, alsBild = alsBild,
        )
        return
    }
    // Abstand zwischen den Kacheln über eine umschließende Box
    Box(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
        if (k.aufgabeId.isNotEmpty()) {
            // Kästchen statt Punkt: antippen hakt ab, der Rest öffnet die App
            Row(GlanceModifier.fillMaxWidth().height(34.dp).cornerRadius(12.dp).background(hg), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.width(32.dp).height(34.dp).clickable(abhakenAktion(k.aufgabeId)), contentAlignment = Alignment.Center) {
                    Text("☐", style = TextStyle(color = ColorProvider(rot), fontSize = 18.sp))
                }
                Row(GlanceModifier.defaultWeight().height(34.dp).padding(end = 10.dp).clickable(appAktion("todo")), verticalAlignment = Alignment.CenterVertically) {
                    WidgetText(k.zeit, leise, 11.sp, GlanceModifier.width(zeitBreite), mono = true, zeilen = 1, maxBreite = zeitBreite - 4.dp, einpassen = true, alsBild = alsBild)
                    WidgetText(k.titel, text, 14.sp, zeilen = 1, maxBreite = titelBreite, alsBild = alsBild)
                }
            }
        } else Row(
            GlanceModifier.fillMaxWidth().height(34.dp).cornerRadius(12.dp).background(hg).padding(end = 10.dp)
                .clickable(appAktion(if (k.ziel == "todo") "todo" else "kalender")),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(GlanceModifier.width(32.dp), contentAlignment = Alignment.Center) {
                Text("●", style = TextStyle(color = ColorProvider(rot), fontSize = 8.sp))
            }
            WidgetText(k.zeit, leise, 11.sp, GlanceModifier.width(zeitBreite), mono = true, zeilen = 1, maxBreite = zeitBreite - 4.dp, einpassen = true, alsBild = alsBild)
            WidgetText(k.titel, text, 14.sp, zeilen = 1, maxBreite = titelBreite, alsBild = alsBild)
        }
    }
}

class KachelWidgetEmpfaenger : SkalierbarerEmpfaenger() {
    override val glanceAppWidget: GlanceAppWidget = KachelWidget()
}
