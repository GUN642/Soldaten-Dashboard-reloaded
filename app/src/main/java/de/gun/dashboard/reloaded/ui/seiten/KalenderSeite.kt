package de.gun.dashboard.reloaded.ui.seiten

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import de.gun.dashboard.reloaded.ui.ECKEN_FELD
import de.gun.dashboard.reloaded.Aktualisierung
import de.gun.dashboard.reloaded.logik.Feiertage
import de.gun.dashboard.reloaded.logik.MONATE
import de.gun.dashboard.reloaded.logik.Termin
import de.gun.dashboard.reloaded.logik.WOCHENTAGE
import de.gun.dashboard.reloaded.logik.kalenderwoche
import de.gun.dashboard.reloaded.logik.lang
import de.gun.dashboard.reloaded.logik.terminFenster
import de.gun.dashboard.reloaded.logik.wochenStart
import de.gun.dashboard.reloaded.ui.Karte
import de.gun.dashboard.reloaded.ui.Leer
import de.gun.dashboard.reloaded.ui.LocalPalette
import de.gun.dashboard.reloaded.ui.LocalSteuerung
import de.gun.dashboard.reloaded.ui.MaskeStart
import de.gun.dashboard.reloaded.ui.Mono
import de.gun.dashboard.reloaded.ui.Punkt
import de.gun.dashboard.reloaded.ui.ECKEN
import de.gun.dashboard.reloaded.ui.Schrift
import de.gun.dashboard.reloaded.ui.Symbol
import de.gun.dashboard.reloaded.ui.textAuf
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val SEITEN = 2400
private const val MITTE = SEITEN / 2

private fun monatZuSeite(anker: LocalDate, seite: Int): LocalDate = anker.plusMonths((seite - MITTE).toLong())
private fun seiteZuMonat(anker: LocalDate, monat: LocalDate): Int =
    (MITTE + ChronoUnit.MONTHS.between(anker, monat.withDayOfMonth(1))).toInt().coerceIn(0, SEITEN - 1)

/** Erster und letzter Tag des Monatsrasters (volle Wochen). */
private fun rasterFenster(monat: LocalDate): Pair<LocalDate, LocalDate> {
    val erster = monat.withDayOfMonth(1)
    val start = wochenStart(erster)
    val wochen = (ChronoUnit.DAYS.between(start, erster) + erster.lengthOfMonth() + 6) / 7
    return start to start.plusDays(wochen * 7 - 1)
}

/** Verteilt die Termine einer Woche auf Spuren (mehrtägige zuerst). */
private fun wochenBalken(termine: List<Termin>, ws: LocalDate): List<Balken> {
    val we = ws.plusDays(6)
    val inWoche = termine.filter { !it.ersterTag.isAfter(we) && !it.letzterTag.isBefore(ws) }
        .sortedWith(compareByDescending<Termin> { ChronoUnit.DAYS.between(it.ersterTag, it.letzterTag) }.thenBy { it.start })
    val spuren = mutableListOf<MutableList<IntRange>>()
    return inWoche.map { t ->
        val von = maxOf(0, ChronoUnit.DAYS.between(ws, t.ersterTag).toInt())
        val bis = minOf(6, ChronoUnit.DAYS.between(ws, t.letzterTag).toInt())
        var s = 0
        while (true) {
            if (s >= spuren.size) spuren.add(mutableListOf())
            if (spuren[s].none { !(bis < it.first || von > it.last) }) { spuren[s].add(von..bis); break }
            s++
        }
        Balken(t, von, bis, s, t.ersterTag.isBefore(ws), t.letzterTag.isAfter(we))
    }
}

private data class Balken(val termin: Termin, val von: Int, val bis: Int, val spur: Int, val offenLinks: Boolean, val offenRechts: Boolean)

@Composable
fun KalenderSeite() {
    val st = LocalSteuerung.current
    if (st.kalenderEinstellungen) {
        KalenderEinstellungen()
        return
    }
    val p = LocalPalette.current
    val b = rememberBestand()
    val d = b.daten
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val monat = st.kalenderMonat
    val skala = ((d.kalender.schriftgroesse ?: 100).coerceIn(70, 160)) / 100f

    // Ferien des angezeigten Jahres bei Bedarf nachladen
    androidx.compose.runtime.LaunchedEffect(monat.year, d.feiertagsLand.land, d.ferien.an) { ferienSicherstellen(monat.year) }

    // Woche und Agenda als eigene Ansichten mit gemeinsamem Umschalter
    val ansichtKopf: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            AnsichtWahl()
            Spacer(Modifier.weight(1f))
            Symbol("↻") { scope.launch { Aktualisierung.geraetLadenJetzt(ctx); st.kurz("Kalender neu eingelesen") } }
            Symbol("⚙") { st.kalenderEinstellungen = true }
        }
    }
    when (d.kalender.ansicht) {
        "woche" -> { WochenAnsicht(b, ansichtKopf); return }
        "agenda" -> { AgendaAnsicht(b, ansichtKopf); return }
    }

    // Monate als Seiten: flüssiges Mitziehen mit dem Finger, Nachbarmonate werden vorab aufgebaut
    val anker = remember { st.kalenderMonat.withDayOfMonth(1) }
    val pager = rememberPagerState(initialPage = seiteZuMonat(anker, monat)) { SEITEN }
    val cache = remember(b) { ConcurrentHashMap<LocalDate, List<Termin>>() }
    // Wischen -> angezeigter Monat
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { st.kalenderMonat = monatZuSeite(anker, it) }
    }
    // Knöpfe (‹ › ◎) -> Seite
    LaunchedEffect(monat) {
        val ziel = seiteZuMonat(anker, monat)
        if (ziel != pager.currentPage) {
            if (kotlin.math.abs(ziel - pager.currentPage) > 1) pager.scrollToPage(ziel) else pager.animateScrollToPage(ziel, animationSpec = tween(240, easing = FastOutSlowInEasing))
        }
    }

    fun wechseln(delta: Long) {
        st.kalenderMonat = st.kalenderMonat.withDayOfMonth(1).plusMonths(delta)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Raster füllt mindestens die sichtbare Höhe unter dem Kopf (dessen Höhe hängt von der Legende ab)
        var kopfPx by remember { mutableStateOf(0) }
        val kopfHoehe = if (kopfPx > 0) with(LocalDensity.current) { kopfPx.toDp() } else 170.dp
        val rasterMin = if (constraints.hasBoundedHeight) (maxHeight - kopfHoehe).coerceAtLeast(0.dp) else 0.dp
        Column(Modifier.fillMaxSize().then(if (st.kalenderGross) Modifier else Modifier.verticalScroll(rememberScrollState()))) {
            Column(Modifier.onSizeChanged { kopfPx = it.height }) {
                if (!st.kalenderGross) ansichtKopf()
                // Monat links, Blättern rechts
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).clickable { st.kalenderGross = !st.kalenderGross }) {
                        Punkt(MONATE[monat.monthValue - 1].uppercase() + " " + monat.year, 20.sp)
                    }
                    KopfKnopf("‹", "Vorheriger Monat") { wechseln(-1) }
                    KopfKnopf("Heute") { st.kalenderMonat = LocalDate.now().withDayOfMonth(1); st.kalenderTag = LocalDate.now() }
                    KopfKnopf("›", "Nächster Monat") { wechseln(1) }
                    if (st.kalenderGross) KopfKnopf("✕", "Große Ansicht schließen") { st.kalenderGross = false }
                }
                if (d.kalender.legende && !st.kalenderGross) Legende(b, monat, cache)
                // Wochentage
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 4.dp)) {
                    WOCHENTAGE.forEachIndexed { i, w ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(w, color = if (i >= 5) p.rot else p.textDim,
                                style = TextStyle(fontFamily = Schrift.text, fontSize = (13 * skala).sp, fontWeight = FontWeight.Medium))
                        }
                    }
                }
            }
            HorizontalPager(
                state = pager,
                modifier = if (st.kalenderGross) Modifier.weight(1f) else Modifier,
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    snapPositionalThreshold = 0.2f,
                    snapAnimationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
                verticalAlignment = Alignment.Top,
                key = { it },
            ) { seite ->
                MonatsRaster(monatZuSeite(anker, seite), b, skala, st.kalenderGross, rasterMin, cache, seite == pager.currentPage)
            }
        }
        // Termine des gewählten Tages als Einblendung am unteren Rand – unabhängig von der Rasterhöhe immer sichtbar
        val gewaehlterTag = st.kalenderTag
        var zuletztTag by remember { mutableStateOf(gewaehlterTag) }
        if (gewaehlterTag != null) zuletztTag = gewaehlterTag
        val panelOffen = gewaehlterTag != null && !st.kalenderGross
        AnimatedVisibility(
            visible = panelOffen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(200)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(160)),
        ) {
            zuletztTag?.let { tag ->
                Box(Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.55f).navigationBarsPadding().verticalScroll(rememberScrollState())) {
                    TagesDetail(tag, b)
                }
            }
        }
        if (!panelOffen) FloatingActionButton(
            onClick = { st.maske = MaskeStart(datum = st.kalenderTag ?: LocalDate.now()) },
            containerColor = p.akzent, contentColor = textAuf(p.akzent),
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).size(46.dp),
        ) { Text("+", fontSize = 22.sp, fontFamily = Schrift.mono) }
    }
}

@Composable
private fun MonatsRaster(
    monat: LocalDate, b: de.gun.dashboard.reloaded.logik.TerminBestand, skala: Float, gross: Boolean, rasterMin: Dp,
    cache: ConcurrentHashMap<LocalDate, List<Termin>>,
    sofort: Boolean,
) {
    val p = LocalPalette.current
    val st = LocalSteuerung.current
    val haptik = LocalHapticFeedback.current
    val d = b.daten
    val (start, ende) = rasterFenster(monat)
    val wochen = ((ChronoUnit.DAYS.between(start, ende) + 1) / 7).toInt()
    // Termine im Hintergrund berechnen und je Monat zwischenspeichern, damit das Blättern nicht ruckelt
    // Der gerade sichtbare Monat wird bei einem Cache-Fehlschlag sofort berechnet, Nachbarmonate im Hintergrund
    val termine by produceState(cache[start] ?: if (sofort) terminFenster(b, start, ende).also { cache[start] = it } else emptyList(), b, start) {
        value = cache[start] ?: withContext(Dispatchers.Default) { terminFenster(b, start, ende) }.also { cache[start] = it }
    }
    val heute = LocalDate.now()
    val spurH = (20 * skala).dp
    val kopfH = (25 * skala).dp
    // Alle Tage gleich ruhig hinterlegt; Farbe tragen nur Termine, Feiertage und der heutige Tag
    val zellenHg = if (p.hell) p.panel else p.panelAlt
    val terminHg = p.text.copy(alpha = if (p.hell) 0.08f else 0.14f).compositeOver(zellenHg)

    BoxWithConstraints(
        Modifier.fillMaxWidth().then(if (gross) Modifier.fillMaxHeight() else Modifier).padding(horizontal = 6.dp)
    ) {
        val zeilenH: Dp = if (gross) (maxHeight / wochen).coerceAtLeast(60.dp) else maxOf(kopfH + spurH * 4 + 4.dp, rasterMin / wochen) // mindestens vier Termine je Tag
        val zellenB = maxWidth / 7
        Column {
            for (w in 0 until wochen) {
                val ws = start.plusDays(w * 7L)
                val balken = remember(termine, ws) { wochenBalken(termine, ws) }
                val platz = zeilenH - kopfH - 2.dp
                val maxSpuren = maxOf(1, (platz / spurH).toInt())

                Box(Modifier.fillMaxWidth().height(zeilenH)) {
                    Row(Modifier.fillMaxSize()) {
                        for (i in 0..6) {
                            val tag = ws.plusDays(i.toLong())
                            val fremd = tag.monthValue != monat.monthValue
                            val ft = Feiertage.name(tag, d.feiertagsLand.land)
                            val fer = Feiertage.ferien(tag, d.ferien)
                            val gewaehlt = tag == st.kalenderTag
                            val istHeute = tag == heute
                            val mehr = balken.count { it.spur >= maxSpuren && i in it.von..it.bis }
                            val hg = when {
                                gewaehlt -> p.akzentDim
                                // Feiertage deutlich rot hinterlegt und rot umrandet
                                ft != null -> p.rot.copy(alpha = 0.30f)
                                else -> zellenHg
                            }
                            Box(
                                Modifier.weight(1f).fillMaxHeight().padding(1.dp).background(hg)
                                    .border(
                                        if (istHeute) 2.dp else 1.dp,
                                        if (istHeute || gewaehlt) p.akzent else if (ft != null) p.rot.copy(alpha = 0.85f) else p.randLeise,
                                    )
                                    .pointerInput(tag) {
                                        detectTapGestures(
                                            onTap = { st.kalenderTag = if (st.kalenderTag == tag && !gross) null else tag; if (gross) st.kalenderGross = false },
                                            onLongPress = {
                                                haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                                                st.maske = MaskeStart(datum = tag)
                                            },
                                        )
                                    }
                            ) {
                                Row(Modifier.fillMaxWidth().height(kopfH).padding(start = 3.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        tag.dayOfMonth.toString(),
                                        color = when {
                                            istHeute -> textAuf(p.akzent)
                                            fremd -> if (i >= 5 || ft != null) p.rot.copy(alpha = 0.55f) else p.textFaint.copy(alpha = 0.8f)
                                            i >= 5 || ft != null -> p.rot
                                            else -> p.text
                                        },
                                        modifier = Modifier.background(if (istHeute) p.akzent else Color.Transparent).padding(horizontal = 3.dp),
                                        style = TextStyle(fontFamily = Schrift.text, fontSize = (14 * skala).sp, fontWeight = FontWeight.Medium, lineHeight = (18 * skala).sp)
                                    )
                                    Spacer(Modifier.weight(1f))
                                    // Rechts oben: Zahl der ausgeblendeten Termine, sonst montags die Kalenderwoche
                                    if (mehr > 0) Text("+$mehr", color = p.textDim, maxLines = 1, softWrap = false,
                                        style = TextStyle(fontFamily = Schrift.mono, fontSize = (9 * skala).sp, fontWeight = FontWeight.Bold))
                                    else if (i == 0) Text(kalenderwoche(tag).toString(), color = p.textFaint, maxLines = 1, softWrap = false,
                                        style = TextStyle(fontFamily = Schrift.mono, fontSize = (8 * skala).sp))
                                }
                                // Schulferien: schmale Linie am unteren Rand statt eingefärbter Tage
                                if (fer != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(p.gruen.copy(alpha = 0.7f)))
                            }
                        }
                    }
                    // Terminbalken
                    val sichtbar = balken.filter { it.spur < maxSpuren }
                    sichtbar.forEach { bk ->
                        val farbe = Color(bk.termin.farbe)
                        val ganz = bk.termin.ganztags || bk.bis > bk.von
                        Box(
                            Modifier
                                .offset(x = zellenB * bk.von + 2.dp, y = kopfH + spurH * bk.spur)
                                .width(zellenB * (bk.bis - bk.von + 1) - 4.dp)
                                .height(spurH - 2.dp)
                                // Mit Uhrzeit: ruhiger Grund und Farbstreifen; ganztägig: volle Farbe
                                .background(if (ganz) farbe else terminHg)
                                .clickable { st.terminDetail = bk.termin }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
                                if (!ganz) Box(Modifier.width(3.dp).fillMaxHeight().background(farbe))
                                Text(
                                    bk.termin.titel, color = if (ganz) textAuf(farbe) else p.text, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                                    modifier = Modifier.padding(start = 4.dp),
                                    style = TextStyle(fontFamily = Schrift.text, fontSize = (11 * skala).sp, fontWeight = FontWeight.Medium, lineHeight = (14 * skala).sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Knopf im Kopf des Monats. */
@Composable
private fun KopfKnopf(text: String, ansage: String = text, onKlick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.height(38.dp).widthIn(min = 40.dp).clip(ECKEN_FELD).background(p.panel).border(1.dp, p.randLeise, ECKEN_FELD)
            .clickable(onClickLabel = ansage, onClick = onKlick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = p.text, maxLines = 1, style = TextStyle(fontFamily = Schrift.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)) }
}

/** Kalender eines Jahres, die häufigsten zuerst – damit die Legende beim Blättern gleich bleibt. */
internal val legendenJahre = ConcurrentHashMap<Int, List<Pair<String, Int>>>()

private val ANBIETER = listOf("Google", "Outlook", "iCloud", "Samsung", "Lokal", "Abonniert")

/** Name und Farbe der Kalender, die in den Terminen vorkommen; höchstens acht. */
internal fun legende(termine: List<Termin>): List<Pair<String, Int>> =
    termine.groupBy { it.quelleId }.values.sortedByDescending { it.size }.take(8).map { gruppe ->
        val t = gruppe.first()
        val name = when (t.quelleId) {
            "todo" -> "Aufgaben"
            "eigene" -> "Eigene Termine"
            "kontakte" -> "Geburtstage"
            // Den Anbieter hinter dem Namen weglassen
            else -> ANBIETER.fold(t.quelleName) { n, a -> n.removeSuffix(" · $a") }
        }
        name to gruppe.groupingBy { it.farbe }.eachCount().maxBy { it.value }.key
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legende(b: de.gun.dashboard.reloaded.logik.TerminBestand, monat: LocalDate, cache: ConcurrentHashMap<LocalDate, List<Termin>>) {
    val p = LocalPalette.current
    val jahr = monat.year
    // Sofort das, was der sichtbare Monat zeigt; das ganze Jahr folgt im Hintergrund
    val anfang = remember(b, jahr) {
        legendenJahre[jahr] ?: rasterFenster(monat).let { (von, bis) ->
            legende(cache[von] ?: terminFenster(b, von, bis).also { cache[von] = it })
        }
    }
    val eintraege by produceState(anfang, b, jahr) {
        value = withContext(Dispatchers.Default) {
            legende(terminFenster(b, LocalDate.of(jahr, 1, 1), LocalDate.of(jahr, 12, 31)))
        }.also { legendenJahre[jahr] = it }
    }
    if (eintraege.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        eintraege.forEach { (name, farbe) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Color(farbe)))
                Spacer(Modifier.width(6.dp))
                Text(name, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp),
                    style = TextStyle(fontFamily = Schrift.text, fontSize = 12.sp))
            }
        }
    }
}

@Composable
private fun TagesDetail(tag: LocalDate, b: de.gun.dashboard.reloaded.logik.TerminBestand) {
    val p = LocalPalette.current
    val st = LocalSteuerung.current
    val d = b.daten
    val liste = remember(b, tag) { de.gun.dashboard.reloaded.logik.termineAm(b, tag, true) }
    Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Karte(
            titel = null,
            modifier = Modifier.shadow(16.dp, ECKEN),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Punkt(tag.lang().uppercase(), 15.sp)
                    Mono(
                        listOfNotNull("KW " + kalenderwoche(tag), Feiertage.name(tag, d.feiertagsLand.land), Feiertage.ferien(tag, d.ferien))
                            .joinToString(" · "), p.textDim, 11.sp
                    )
                }
                Symbol("+", p.akzent) { st.maske = MaskeStart(datum = tag) }
                Symbol("✕") { st.kalenderTag = null }
            }
            Spacer(Modifier.height(8.dp))
            if (liste.isEmpty()) Leer("Keine Termine. Zum Anlegen einen Tag lange drücken oder auf + tippen.")
            liste.forEach { t ->
                TerminZeile(t) {
                    if (t.istTodo) st.reiter = de.gun.dashboard.reloaded.ui.Reiter.TODO else st.terminDetail = t
                }
            }
        }
    }
}
