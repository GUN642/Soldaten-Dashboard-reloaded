package de.gun.dashboard.reloaded.daten

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID


/**
 * Hält den gesamten Datenbestand im Speicher und schreibt ihn bei jeder
 * Änderung (kurz gebündelt) atomar in files/daten.json. Ins Google-Backup
 * kommt nur ein Auszug ohne sensible Bereiche (files/google/daten.json).
 */
object Speicher {
    private lateinit var datei: AtomicFile
    private lateinit var auszug: AtomicFile
    private var auszugStand: AppDaten? = null
    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var schreibJob: Job? = null
    private val sperre = Any()

    private val _daten = MutableStateFlow(AppDaten())
    val daten: StateFlow<AppDaten> = _daten.asStateFlow()

    /** Wird nach jeder Änderung aufgerufen (Widget, Erinnerungen). */
    var beiAenderung: (() -> Unit)? = null

    val aktuell: AppDaten get() = _daten.value

    /** true, sobald beim Start bereits Daten vorlagen (für den Einrichtungsassistenten). */
    var hatteBestand = false
        private set

    @Volatile private var geladen = false

    fun init(context: Context) {
        synchronized(sperre) {
            if (geladen) return
            appContext = context.applicationContext
            datei = AtomicFile(File(appContext.filesDir, "daten.json"))
            auszug = AtomicFile(File(File(appContext.filesDir, "google").apply { mkdirs() }, "daten.json"))
            // Neues Gerät mit Google-Backup: Der vollständige Bestand fehlt, der Auszug ist da
            val gelesen = lesen(datei) ?: if (datei.baseFile.exists()) null else lesen(auszug)
            hatteBestand = gelesen != null
            _daten.value = migrieren(gelesen ?: AppDaten())
            geladen = true
        }
    }

    private fun lesen(f: AtomicFile): AppDaten? = try {
        JsonFormat.decodeFromString(AppDaten.serializer(), String(f.readFully(), Charsets.UTF_8))
    } catch (e: Exception) { null }

    /**
     * Was Google beim Android-Backup bekommt: Einstellungen, Urlaub, Mehrarbeit, DUZ, Lehrgänge und Checklisten.
     * Nicht enthalten sind Akte, Dokumente, Anhänge, Termine und Kalender-Links, Aufgaben, Notizen und Auslandsverwendungen.
     */
    fun googleAuszug(d: AppDaten): AppDaten = d.copy(
        medizin = Medizin(), dokumente = emptyList(), notizen = Notizen(), avz = Avz(),
        todos = d.todos.copy(eintraege = emptyList()),
        kalender = d.kalender.copy(eigene = emptyList(), quellen = emptyList()),
        // Titel aus Terminen stehen auch bei angerechnetem Urlaub und FvD
        urlaub = d.urlaub.copy(
            zugaenge = d.urlaub.zugaenge.map { it.copy(notiz = "") },
            zeitraeume = d.urlaub.zeitraeume.map { it.copy(notiz = "") }, geplant = d.urlaub.geplant.map { it.copy(notiz = "") },
        ),
        ueberstunden = d.ueberstunden.copy(eintraege = d.ueberstunden.eintraege.map { it.copy(notiz = "") }),
        duz = d.duz.copy(dienste = d.duz.dienste.map { it.copy(notiz = "") }),
        // Ordnerzugriff und Schlüssel gelten nur auf diesem Gerät
        sicherung = SicherungsStand(),
    )

    /** Nur für Vorschauen/Tests: Bestand setzen, ohne Datei. */
    fun vorschau(d: AppDaten) {
        _daten.value = d
    }

    fun aendern(block: (AppDaten) -> AppDaten) {
        _daten.update(block)
        schreibenPlanen()
        beiAenderung?.invoke()
    }

    /** Ersetzt den gesamten Bestand (Import). */
    fun ersetzen(neu: AppDaten) {
        _daten.value = migrieren(neu)
        sofortSchreiben()
        beiAenderung?.invoke()
    }

    private fun schreibenPlanen() {
        schreibJob?.cancel()
        schreibJob = scope.launch {
            delay(250)
            schreiben(_daten.value)
        }
    }

    /** Sofort schreiben, etwa wenn die App in den Hintergrund geht. */
    fun sofortSchreiben() {
        schreibJob?.cancel()
        schreiben(_daten.value)
    }

    private fun schreiben(stand: AppDaten) {
        synchronized(sperre) {
            if (!geladen) return
            schreiben(datei, stand)
            val kurz = googleAuszug(stand)
            if (kurz != auszugStand) { schreiben(auszug, kurz); auszugStand = kurz }
        }
    }

    private fun schreiben(f: AtomicFile, stand: AppDaten) {
        val text = JsonFormat.encodeToString(AppDaten.serializer(), stand)
        val aus = try { f.startWrite() } catch (e: Exception) { return }
        try {
            aus.write(text.toByteArray(Charsets.UTF_8))
            f.finishWrite(aus)
        } catch (e: Exception) {
            f.failWrite(aus)
        }
    }

    /** Übernimmt Altlasten aus früheren Fassungen des Datenformats. */
    fun migrieren(d: AppDaten): AppDaten {
        var u = d.urlaub
        // Alte, getrennte "geplant"-Liste in die Hauptliste überführen
        if (u.geplant.isNotEmpty()) {
            u = u.copy(
                zeitraeume = u.zeitraeume + u.geplant.map { it.copy(status = "geplant") },
                geplant = emptyList()
            )
        }
        u = u.copy(zeitraeume = u.zeitraeume.map { if (it.status.isBlank()) it.copy(status = "eingetragen") else it })

        // Kalenderfarben lagen früher im Kalenderbereich
        val farben = d.kalender.farben.filterKeys { it !in d.farbenEigen } + d.farbenEigen

        val w = d.widget.copy(
            modus = if (d.widget.modus in listOf("dunkel", "hell")) d.widget.modus else "dunkel",
            tage = if (d.widget.tage in listOf(1, 2, 3, 7, 14)) d.widget.tage else 1,
            deckkraft = d.widget.deckkraft ?: 85,
        )
        val land = if (d.feiertagsLand.land in BUNDESLAENDER) d.feiertagsLand else FeiertagsLand()
        return d.copy(urlaub = u, farbenEigen = farben, widget = w, feiertagsLand = land)
    }
}

fun neueId(): String = UUID.randomUUID().toString()

val BUNDESLAENDER = linkedMapOf(
    "BW" to "Baden-Württemberg", "BY" to "Bayern", "BE" to "Berlin", "BB" to "Brandenburg",
    "HB" to "Bremen", "HH" to "Hamburg", "HE" to "Hessen", "MV" to "Mecklenburg-Vorpommern",
    "NI" to "Niedersachsen", "NW" to "Nordrhein-Westfalen", "RP" to "Rheinland-Pfalz",
    "SL" to "Saarland", "SN" to "Sachsen", "ST" to "Sachsen-Anhalt",
    "SH" to "Schleswig-Holstein", "TH" to "Thüringen"
)
