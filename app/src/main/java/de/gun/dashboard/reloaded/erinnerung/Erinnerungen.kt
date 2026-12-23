package de.gun.dashboard.reloaded.erinnerung

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.gun.dashboard.reloaded.Aktualisierung
import de.gun.dashboard.reloaded.MainActivity
import de.gun.dashboard.reloaded.R
import de.gun.dashboard.reloaded.daten.JsonFormat
import de.gun.dashboard.reloaded.daten.Speicher
import de.gun.dashboard.reloaded.daten.neueId
import de.gun.dashboard.reloaded.geraet.GeraeteKalender
import de.gun.dashboard.reloaded.logik.aufgabeUmschalten
import de.gun.dashboard.reloaded.logik.beginnText
import de.gun.dashboard.reloaded.logik.fmt
import de.gun.dashboard.reloaded.logik.navigationsZiel
import de.gun.dashboard.reloaded.logik.parseDE
import de.gun.dashboard.reloaded.logik.terminErinnerungen
import de.gun.dashboard.reloaded.logik.zeitAus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Inhalt einer Benachrichtigung; [aufgabeId] und [terminId] steuern die Knöpfe. */
@Serializable
data class Meldung(
    val id: Int = 1,
    val titel: String = "Erinnerung",
    val text: String = "",
    val ziel: String = "",
    val aufgabeId: String = "",
    val terminId: String = "",
    val ort: String = "",
)

/** Mit „In 1 Stunde“ verschobene Benachrichtigung. */
@Serializable
data class Verschoben(val ms: Long, val meldung: Meldung)

/** Geplante Erinnerung. */
data class Erinnerung(
    val schluessel: String, val titel: String, val text: String, val zeit: LocalDateTime, val ziel: String,
    val aufgabeId: String = "", val terminId: String = "", val ort: String = "",
)

object Erinnerungen {
    const val KANAL = "erinnerungen"
    private const val PREFS = "erinnerungen"
    private const val MAX = 150
    private const val VERSCHIEBEN_MS = 60L * 60 * 1000
    private val sperre = Any()

    fun kanalAnlegen(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(KANAL, "Erinnerungen", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Termine, Aufgaben, ablaufende Lehrgänge, Dokumente und Fristen"
            })
        }
    }

    fun darfBenachrichtigen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Stabile Ganzzahl je Eintrag. */
    fun kennung(text: String): Int {
        var h = 0
        for (c in text) h = 31 * h + c.code
        return (Math.abs(h % 2_000_000_000)) + 1
    }

    /** Stellt alle anstehenden Erinnerungen zusammen (wie im alten Dashboard). */
    fun sammeln(): List<Erinnerung> {
        val d = Speicher.aktuell
        val jetzt = LocalDateTime.now()
        val liste = mutableListOf<Erinnerung>()
        val ganztagsZeit = zeitAus(d.ben.ganztagsZeit) ?: LocalTime.of(21, 0)

        // 1) Eigene Termine: jedes Vorkommen einer Serie, mit allen eingestellten Vorläufen
        val geraetTermine = GeraeteKalender.termine.value
        for (t in d.kalender.eigene) {
            for (e in terminErinnerungen(t, d.ben.standard, ganztagsZeit, jetzt, geraetTermine = geraetTermine)) liste += Erinnerung(
                "termin:" + t.id + ":" + e.beginn.zeit + ":" + e.minuten, t.titel,
                beginnText(e.beginn, e.zeit.toLocalDate()) + if (t.ort.isNotBlank()) " · " + t.ort else "",
                e.zeit, "kalender", terminId = t.id, ort = t.ort,
            )
        }

        // 2) Lehrgänge und Dokumente: 6 Monate, 3 Monate, 2 Wochen vorher
        fun ablauf(prefix: String, id: String, titel: String, bisText: String, ziel: String) {
            val bis = parseDE(bisText) ?: return
            listOf(bis.minusMonths(6), bis.minusMonths(3), bis.minusDays(14)).forEachIndexed { i, tag ->
                val z = tag.atTime(9, 0)
                if (z.isAfter(jetzt)) liste += Erinnerung("$prefix:$id:$i", titel, "Gültig bis " + fmt(bisText), z, ziel)
            }
        }
        d.ablaufregister.forEach { ablauf("lehrgang", it.id, "Lehrgang läuft ab: " + it.art, it.gueltigBis, "lehrgaenge") }
        d.dokumente.forEach {
            ablauf("dokument", it.id, "Dokument läuft ab: " + it.art + if (it.inhaber.isNotBlank()) " (${it.inhaber})" else "", it.gueltigBis, "dokumente")
        }

        // 3) Akte: 3 Monate, 1 Monat, 1 Woche vorher
        listOf("IGF" to d.medizin.igf, "ICCS" to d.medizin.iccs, "Untersuchung" to d.medizin.avu, "Impfung" to d.medizin.impfungen)
            .forEach { (bez, l) ->
                l.forEach { u ->
                    val bis = parseDE(u.gueltigBis) ?: return@forEach
                    listOf(bis.minusMonths(3), bis.minusMonths(1), bis.minusDays(7)).forEachIndexed { i, tag ->
                        val z = tag.atTime(9, 0)
                        if (z.isAfter(jetzt)) liste += Erinnerung("med:$bez:${u.id}:$i", "$bez läuft ab: ${u.art}", "Gültig bis " + fmt(u.gueltigBis), z, "akte")
                    }
                }
            }

        // 4) Eigene Sicherung: 30 Tage nach der letzten, danach wöchentlich – außer sie läuft automatisch
        if (!d.sicherung.auto) {
            val letzte = parseDE(d.sicherung.letzte)
            var faellig = (letzte?.plusDays(30) ?: (parseDE(d.einrichtung.am) ?: LocalDate.now()).plusDays(7)).atTime(9, 0)
            while (!faellig.isAfter(jetzt)) faellig = faellig.plusDays(7)
            liste += Erinnerung(
                "sicherung", "Sicherung erstellen",
                if (letzte != null) "Die letzte eigene Sicherung ist vom ${d.sicherung.letzte}. Im Menü unter „Sicherung“ exportieren."
                else "Es wurde noch keine eigene Sicherung erstellt. Im Menü unter „Sicherung“ exportieren.",
                faellig, "menue"
            )
        }

        // 5) Fällige Aufgaben
        for (t in d.todos.eintraege) {
            if (t.erledigt) continue
            val tag = parseDE(t.faellig) ?: continue
            val z = tag.atTime(zeitAus(t.uhrzeit) ?: LocalTime.of(9, 0))
            if (z.isAfter(jetzt)) liste += Erinnerung("todo:" + t.id, "Aufgabe fällig",
                t.text + if (t.notiz.isNotBlank()) " — " + t.notiz.take(80) else "", z, "todo", aufgabeId = t.id)
        }
        return liste.sortedBy { it.zeit }.take(MAX)
    }

    /** Dürfen Alarme auf die Minute genau gestellt werden? */
    fun genauMoeglich(am: AlarmManager): Boolean = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    /** Alarm auf die Minute genau; ohne Erlaubnis ersatzweise ungefähr. */
    fun alarmStellen(am: AlarmManager, ms: Long, absicht: PendingIntent) {
        try {
            if (genauMoeglich(am)) { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, absicht); return }
        } catch (e: SecurityException) { }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, absicht)
    }

    fun planen(ctx: Context): Int = synchronized(sperre) { planenGesperrt(ctx) }

    private fun planenGesperrt(ctx: Context): Int {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return 0
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Bisherige Planung zurücknehmen
        prefs.getStringSet("ids", emptySet())?.forEach { id -> am.cancel(absicht(ctx, id.toInt(), null)) }
        if (!Speicher.aktuell.ben.an) {
            verschobene(ctx).forEach { am.cancel(absicht(ctx, verschobenId(it.meldung.id), null)) }
            prefs.edit().putStringSet("ids", emptySet()).remove("verschoben").apply()
            return 0
        }
        val liste = sammeln()
        val ids = mutableSetOf<String>()
        for (e in liste) {
            val id = kennung(e.schluessel)
            // Erinnerungszeiten sind Uhrzeiten des Geräts (dort, wo man gerade ist)
            val ms = e.zeit.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            alarmStellen(am, ms, absicht(ctx, id, Meldung(id, e.titel, e.text, e.ziel, e.aufgabeId, e.terminId, e.ort)))
            ids += id.toString()
        }
        prefs.edit().putStringSet("ids", ids).apply()
        // Verschobene überstehen so auch einen Neustart
        verschobene(ctx).forEach { alarmStellen(am, it.ms, absicht(ctx, verschobenId(it.meldung.id), it.meldung, true)) }
        return liste.size
    }

    /** Neu planen; liest vorher den Gerätekalender ein, falls er noch nicht oder lange nicht gelesen wurde. */
    suspend fun neuPlanen(ctx: Context): Int {
        if (System.currentTimeMillis() - GeraeteKalender.stand.value > 6 * 3_600_000L && GeraeteKalender.darfLesen(ctx)) GeraeteKalender.einlesen(ctx)
        return planen(ctx)
    }

    private fun absicht(ctx: Context, alarmId: Int, m: Meldung?, verschoben: Boolean = false): PendingIntent {
        val i = Intent(ctx, ErinnerungEmpfaenger::class.java).putExtra("verschoben", verschoben)
        if (m != null) i.putExtra("meldung", JsonFormat.encodeToString(Meldung.serializer(), m))
        return PendingIntent.getBroadcast(ctx, alarmId, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // ---------------- „In 1 Stunde“ ----------------

    private fun verschobenId(id: Int) = kennung("verschoben:$id")

    private fun verschobene(ctx: Context): List<Verschoben> = try {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("verschoben", null)
            ?.let { JsonFormat.decodeFromString(ListSerializer(Verschoben.serializer()), it) } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun verschobeneSpeichern(ctx: Context, l: List<Verschoben>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("verschoben", JsonFormat.encodeToString(ListSerializer(Verschoben.serializer()), l)).commit()
    }

    fun verschieben(ctx: Context, m: Meldung) = synchronized(sperre) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return@synchronized
        val v = Verschoben(System.currentTimeMillis() + VERSCHIEBEN_MS, m)
        verschobeneSpeichern(ctx, verschobene(ctx).filter { it.meldung.id != m.id } + v)
        alarmStellen(am, v.ms, absicht(ctx, verschobenId(m.id), m, true))
    }

    fun verschobenErledigt(ctx: Context, id: Int) = synchronized(sperre) {
        verschobeneSpeichern(ctx, verschobene(ctx).filter { it.meldung.id != id })
    }

    // ---------------- Anzeigen ----------------

    /** Aufgabe inzwischen erledigt oder Termin gelöscht: nicht mehr erinnern. */
    fun nochAktuell(m: Meldung): Boolean {
        val d = Speicher.aktuell
        if (m.aufgabeId.isNotBlank()) return d.todos.eintraege.any { it.id == m.aufgabeId && !it.erledigt }
        if (m.terminId.isNotBlank()) return d.kalender.eigene.any { it.id == m.terminId }
        return true
    }

    private fun aktion(ctx: Context, m: Meldung, aktion: String): PendingIntent {
        val i = Intent(ctx, AktionEmpfaenger::class.java).setAction(aktion)
            .putExtra("meldung", JsonFormat.encodeToString(Meldung.serializer(), m))
        return PendingIntent.getBroadcast(ctx, m.id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Navigation in der Karten-App; ohne Google Maps in jeder App, die Orte öffnet. */
    private fun navigation(ctx: Context, m: Meldung): PendingIntent? {
        val ort = navigationsZiel(m.ort) ?: return null
        val pm = ctx.packageManager
        val i = listOf("google.navigation:q=", "geo:0,0?q=")
            .map { Intent(Intent.ACTION_VIEW, Uri.parse(it + Uri.encode(ort))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { it.resolveActivity(pm) != null } ?: return null
        return PendingIntent.getActivity(ctx, m.id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun zeigen(ctx: Context, m: Meldung) {
        if (!darfBenachrichtigen(ctx)) return
        val oeffnen = PendingIntent.getActivity(
            ctx, m.id, Intent(ctx, MainActivity::class.java).putExtra("ziel", m.ziel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(ctx, KANAL)
            .setSmallIcon(R.drawable.ic_benachrichtigung)
            .setContentTitle(m.titel)
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setAutoCancel(true)
            .setContentIntent(oeffnen)
        if (m.aufgabeId.isNotBlank()) b.addAction(0, "Erledigt", aktion(ctx, m, AktionEmpfaenger.ERLEDIGT))
        if (m.terminId.isNotBlank()) navigation(ctx, m)?.let { b.addAction(0, "Navigation starten", it) }
        if (m.aufgabeId.isNotBlank() || m.terminId.isNotBlank()) b.addAction(0, "In 1 Stunde", aktion(ctx, m, AktionEmpfaenger.SPAETER))
        try { NotificationManagerCompat.from(ctx).notify(m.id, b.build()) } catch (e: SecurityException) { }
    }

    /** Aufgabe aus Benachrichtigung oder Widget abhaken, ohne die App zu öffnen. */
    suspend fun aufgabeAbhaken(ctx: Context, aufgabeId: String) {
        NotificationManagerCompat.from(ctx).cancel(kennung("todo:$aufgabeId"))
        // Nur offene Aufgaben: ein zweites Antippen darf nichts wieder öffnen
        Speicher.aendern { d ->
            if (d.todos.eintraege.none { it.id == aufgabeId && !it.erledigt }) d
            else d.copy(todos = d.todos.copy(eintraege = aufgabeUmschalten(d.todos.eintraege, aufgabeId, LocalDate.now(), ::neueId)))
        }
        Speicher.sofortSchreiben()
        Aktualisierung.sofort(ctx)
    }
}

/** Führt [arbeit] in einem Empfänger zu Ende, auch wenn die App nicht läuft. */
internal fun BroadcastReceiver.imHintergrund(arbeit: suspend () -> Unit) {
    val ergebnis = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try { arbeit() } catch (e: Exception) { } finally { ergebnis.finish() }
    }
}

private fun Intent.meldung(): Meldung? = getStringExtra("meldung")?.let {
    try { JsonFormat.decodeFromString(Meldung.serializer(), it) } catch (e: Exception) { null }
}

/** Zeigt eine fällige Erinnerung und plant die nächsten (Serientermine rücken nach). */
class ErinnerungEmpfaenger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Speicher.init(context)
        val m = intent.meldung() ?: return
        if (intent.getBooleanExtra("verschoben", false)) Erinnerungen.verschobenErledigt(context, m.id)
        if (Erinnerungen.nochAktuell(m)) Erinnerungen.zeigen(context, m)
        imHintergrund { Erinnerungen.neuPlanen(context) }
    }
}

/** Knöpfe der Benachrichtigung. */
class AktionEmpfaenger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Speicher.init(context)
        val m = intent.meldung() ?: return
        NotificationManagerCompat.from(context).cancel(m.id)
        when (intent.action) {
            ERLEDIGT -> imHintergrund { Erinnerungen.aufgabeAbhaken(context, m.aufgabeId) }
            SPAETER -> Erinnerungen.verschieben(context, m)
        }
    }

    companion object {
        const val ERLEDIGT = "de.gun.dashboard.reloaded.ERLEDIGT"
        const val SPAETER = "de.gun.dashboard.reloaded.SPAETER"
    }
}

/** Nach Neustart, Update oder Zeitzonenwechsel die Erinnerungen neu einplanen. */
class NeustartEmpfaenger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Speicher.init(context)
        try { Tagesueberblick.planen(context) } catch (e: Exception) { }
        imHintergrund { Erinnerungen.neuPlanen(context) }
    }
}
