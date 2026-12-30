package de.gun.dashboard.reloaded.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LocalAppWidgetOptions
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.size
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.gun.dashboard.reloaded.R
import de.gun.dashboard.reloaded.daten.Speicher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.ceil

/*
 * Der Startbildschirm zeichnet Widgets in seinem eigenen Prozess und lädt dort keine Schriften
 * aus fremden Apps. Für Chakra Petch zeichnet deshalb die App den Text und übergibt ihn als Bild.
 * Mit der Standardschrift bleibt es bei gewöhnlichem Text.
 */

/** Schrift und verfügbare Breite, einmal je Widget bestimmt. */
data class WidgetSchrift(val chakra: Boolean, val breite: Dp)

val LocalWidgetSchrift = staticCompositionLocalOf { WidgetSchrift(false, 300.dp) }

/** Zählt Größenänderungen, damit gekürzte Texte an die neue Breite angepasst werden. */
private val groesseStand = MutableStateFlow(0)

/** Äußerster Rahmen jedes Widgets. exakt = das Widget kennt seine Größe schon selbst (SizeMode.Exact). */
@Composable
fun WidgetRahmen(exakt: Boolean = false, inhalt: @Composable () -> Unit) {
    val d by Speicher.daten.collectAsState()
    val stand by groesseStand.collectAsState()
    // Bilder in Listen verträgt Android erst ab Version 12 zuverlässig
    val chakra = d.design.schrift == "chakra" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val ctx = LocalContext.current
    val id = LocalGlanceId.current
    val optionen = LocalAppWidgetOptions.current
    val vorgabe = LocalSize.current.width
    val breite = if (exakt || !chakra) vorgabe else remember(stand, optionen, vorgabe) {
        val aktuell = runCatching {
            AppWidgetManager.getInstance(ctx).getAppWidgetOptions(GlanceAppWidgetManager(ctx).getAppWidgetId(id)).breite()
        }.getOrNull()
        (aktuell ?: optionen.breite())?.dp ?: vorgabe
    }
    CompositionLocalProvider(LocalWidgetSchrift provides WidgetSchrift(chakra, breite), content = inhalt)
}

/** Breite im Hochformat. */
private fun Bundle.breite(): Int? = getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 }

/**
 * Text im Widget in der gewählten Schriftart.
 * maxBreite gilt nur für Chakra Petch: Dort wird beim Zeichnen gekürzt.
 * einpassen verkleinert zu langen Text zunächst etwas, bevor er gekürzt wird.
 */
@Composable
fun WidgetText(
    text: String,
    farbe: Color,
    groesse: TextUnit,
    modifier: GlanceModifier = GlanceModifier,
    fett: Boolean = false,
    mono: Boolean = false,
    zentriert: Boolean = false,
    zeilen: Int = Int.MAX_VALUE,
    maxBreite: Dp? = null,
    einpassen: Boolean = false,
    alsBild: Boolean = true,
) {
    val schrift = LocalWidgetSchrift.current
    if (!schrift.chakra || !alsBild) {
        Text(
            text, modifier = modifier, maxLines = zeilen,
            style = TextStyle(
                color = ColorProvider(farbe), fontSize = groesse,
                fontWeight = if (fett) FontWeight.Bold else null,
                fontFamily = if (mono && !schrift.chakra) FontFamily.Monospace else null,
                textAlign = if (zentriert) TextAlign.Center else null,
            ),
        )
        return
    }
    if (text.isBlank()) {
        Box(modifier) {}
        return
    }
    val ctx = LocalContext.current
    val platz = (maxBreite?.let { min(it, schrift.breite) } ?: schrift.breite).coerceAtLeast(16.dp)
    val bild = remember(text, farbe, groesse, fett, zeilen, platz, einpassen) {
        textBild(ctx, text, groesse.value, fett, platz.value, zeilen, farbe.toArgb(), einpassen)
    }
    Box(modifier, contentAlignment = if (zentriert) Alignment.Center else Alignment.CenterStart) {
        Image(
            ImageProvider(bild.bitmap), contentDescription = text,
            modifier = GlanceModifier.size(bild.breite.dp, bild.hoehe.dp), contentScale = ContentScale.Fit,
            colorFilter = if (bild.farbig) null else ColorFilter.tint(ColorProvider(farbe)),
        )
    }
}

/** Breite eines einzeiligen Textes in Chakra Petch; mit der Standardschrift 0. */
@Composable
fun chakraBreite(text: String, groesse: TextUnit, fett: Boolean = false): Dp {
    if (!LocalWidgetSchrift.current.chakra) return 0.dp
    val ctx = LocalContext.current
    return remember(text, groesse, fett) {
        (Layout.getDesiredWidth(text, stift(ctx, groesse.value, fett)) / ctx.resources.displayMetrics.density).dp
    }
}

/** Gezeichneter Text; Maße in dp. farbig = enthält Emojis und wird nicht nachträglich eingefärbt. */
class TextBild(val bitmap: Bitmap, val breite: Float, val hoehe: Float, val farbig: Boolean)

private fun stift(ctx: Context, sp: Float, fett: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
    typeface = ctx.resources.getFont(if (fett) R.font.chakra_petch_bold else R.font.chakra_petch_regular)
    textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, ctx.resources.displayMetrics)
}

/** Kommen Zeichen vor, die das System farbig darstellt (Emojis, Wettersymbole)? */
fun enthaeltFarbiges(text: String): Boolean = text.codePoints().anyMatch {
    it >= 0x1F000 || it in 0x2300..0x23FF || it in 0x2600..0x27BF || it in 0x2B00..0x2BFF || it == 0xFE0F
}

fun textBild(ctx: Context, text: String, sp: Float, fett: Boolean, maxDp: Float, zeilen: Int, farbe: Int, einpassen: Boolean): TextBild {
    val dichte = ctx.resources.displayMetrics.density
    val maxPx = (maxDp * dichte).toInt().coerceAtLeast(1)
    val farbig = enthaeltFarbiges(text)
    val p = stift(ctx, sp, fett)
    p.color = if (farbig) farbe else android.graphics.Color.BLACK
    var inhalt: CharSequence = if (zeilen == 1) text.replace('\n', ' ') else text
    var breite = Layout.getDesiredWidth(inhalt, p)
    if (einpassen && breite > maxPx) {
        p.textSize *= (maxPx / breite).coerceAtLeast(0.8f)
        breite = Layout.getDesiredWidth(inhalt, p)
    }
    if (zeilen == 1 && breite > maxPx) {
        inhalt = TextUtils.ellipsize(inhalt, p, maxPx.toFloat(), TextUtils.TruncateAt.END)
        breite = Layout.getDesiredWidth(inhalt, p)
    }
    val satz = StaticLayout.Builder.obtain(inhalt, 0, inhalt.length, p, ceil(breite).toInt().coerceIn(1, maxPx))
        .setMaxLines(zeilen).setEllipsize(TextUtils.TruncateAt.END)
        .setIncludePad(false).build() // ohne die üppigen Ränder der Schrift, sonst stehen die Zeilen zu weit auseinander
    // Einfarbiger Text braucht nur die Deckkraft: ein Byte je Bildpunkt statt vier
    val roh = Bitmap.createBitmap(ctx.resources.displayMetrics, satz.width, satz.height.coerceAtLeast(1),
        if (farbig) Bitmap.Config.ARGB_8888 else Bitmap.Config.ALPHA_8)
    satz.draw(Canvas(roh))
    // Als gemeinsamer Speicher übergeben, sonst zählt jedes kleine Bild gegen die 1-MB-Grenze der Übertragung
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { roh.asShared() }.getOrDefault(roh) else roh
    return TextBild(bitmap, roh.width / dichte, roh.height / dichte, farbig)
}

/**
 * Wie viele Listenzeilen dürfen als Bild gezeichnet werden? Android begrenzt den Bildspeicher eines
 * Widgets (6 Byte je Bildschirmpunkt); genutzt wird höchstens ein Drittel. Weitere Zeilen erscheinen in der Systemschrift.
 */
fun zeilenAlsBild(texte: List<String>, dichte: Float, breiteDp: Float, bildpunkte: Long): Int {
    var summe = 0L
    texte.forEachIndexed { i, t ->
        val b = (t.length * 9f).coerceAtMost(breiteDp) * dichte * 20f * dichte * (if (enthaeltFarbiges(t)) 4 else 1)
        summe += b.toLong()
        if (i >= 120 || summe > bildpunkte * 2) return i
    }
    return texte.size
}

@Composable
fun zeilenAlsBild(texte: List<String>): Int {
    val s = LocalWidgetSchrift.current
    if (!s.chakra) return 0
    val dm = LocalContext.current.resources.displayMetrics
    return remember(texte, s) { zeilenAlsBild(texte, dm.density, s.breite.value, dm.widthPixels.toLong() * dm.heightPixels) }
}

/** Empfänger, der nach dem Skalieren auf dem Startbildschirm neu zeichnen lässt. */
abstract class SkalierbarerEmpfaenger : GlanceAppWidgetReceiver() {
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        Speicher.init(context)
        if (Speicher.aktuell.design.schrift != "chakra") return
        groesseStand.update { it + 1 }
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { glanceAppWidget.update(app, GlanceAppWidgetManager(app).getGlanceIdBy(appWidgetId)) }
        }
    }
}
