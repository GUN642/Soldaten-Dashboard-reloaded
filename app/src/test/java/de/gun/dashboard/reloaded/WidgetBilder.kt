package de.gun.dashboard.reloaded

import android.app.Application
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import de.gun.dashboard.reloaded.daten.*
import de.gun.dashboard.reloaded.logik.alsDE
import de.gun.dashboard.reloaded.widget.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Zeichnet die Widgets so, wie es der Startbildschirm tut (zur Sichtprüfung). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetBilder {
    private fun t(tage: Long) = LocalDate.now().plusDays(tage).alsDE()

    private fun beispiel(schrift: String, hell: Boolean) = AppDaten(
        design = Design(schrift = schrift),
        widget = WidgetEinstellungen(modus = if (hell) "hell" else "dunkel", deckkraft = 100, aufgaben = true, tage = 5),
        urlaub = Urlaub(24.0, letztesJahr = LocalDate.now().year),
        ueberstunden = Ueberstunden(listOf(UeberstundenEintrag("o1", t(-3), 4.5, "Übung"))),
        todos = Aufgaben(listOf(Aufgabe("a1", "Lehrgangsantrag einreichen", t(0), "09:30", "hoch"), Aufgabe("a2", "Reisekosten abrechnen", t(-2)))),
        kalender = Kalender(eigene = listOf(
            EigenerTermin("e1", "u1", 0, t(0), "Besprechung Staffel", t(0), t(0), false, "10:00", "11:30", "Stabsgebäude"),
            EigenerTermin("e2", "u2", 0, t(0), "Truppenübungsplatz mit einem sehr langen Titel zum Kürzen", t(1), t(2), true),
            EigenerTermin("e3", "u3", 0, t(0), "Geburtstag 🎂 Max Mustermann", t(1), t(1), true),
            EigenerTermin("e4", "u4", 0, t(0), "Sport", t(2), t(2), false, "07:30", "08:30"),
        )),
    )

    private fun bild(name: String, widget: GlanceAppWidget, breite: Int, hoehe: Int, daten: AppDaten) {
        val ctx: Context = RuntimeEnvironment.getApplication()
        Speicher.init(ctx)
        Speicher.vorschau(daten)
        val optionen = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, breite); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, breite)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hoehe); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hoehe)
        }
        val rv = runBlocking { widget.compose(ctx, options = optionen, size = DpSize(breite.dp, hoehe.dp)) }
        val d = ctx.resources.displayMetrics.density
        val b = (breite * d).toInt(); val h = (hoehe * d).toInt()
        // Listen füllt Android nur innerhalb eines AppWidgetHostView
        val rahmen: FrameLayout = AppWidgetHostView(ctx)
        rahmen.addView(rv.apply(ctx, rahmen))
        repeat(2) {
            rahmen.measure(View.MeasureSpec.makeMeasureSpec(b, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            rahmen.layout(0, 0, b, h)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        val ziel = Bitmap.createBitmap(b, h, Bitmap.Config.ARGB_8888)
        rahmen.draw(Canvas(ziel).apply { drawColor(0xFF5A6A7A.toInt()) })
        val datei = File("src/test/snapshots/images/widget_$name.png").apply { parentFile?.mkdirs() }
        datei.outputStream().use { ziel.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun alle(schrift: String, hell: Boolean) {
        val d = beispiel(schrift, hell)
        val n = schrift + if (hell) "_hell" else ""
        bild("${n}_agenda", AgendaWidget(), 350, 260, d)
        bild("${n}_kacheln", KachelWidget(), 350, 300, d)
        bild("${n}_kennzahlen", KennzahlenWidget(), 350, 90, d)
        bild("${n}_wetter", WetterWidget(), 300, 130, d)
        bild("${n}_wettergross", WetterGrossWidget(), 350, 330, d)
    }

    @Test fun chakra() = alle("chakra", false)
    @Test fun chakraHell() = alle("chakra", true)
    @Test fun standard() = alle("standard", false)
}
