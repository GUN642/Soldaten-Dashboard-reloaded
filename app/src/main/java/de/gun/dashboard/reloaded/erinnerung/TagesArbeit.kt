package de.gun.dashboard.reloaded.erinnerung

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.gun.dashboard.reloaded.daten.AutoSicherung
import de.gun.dashboard.reloaded.daten.Speicher
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Täglich im Hintergrund: Erinnerungen nachplanen und, wenn fällig, die wöchentliche Sicherung schreiben. */
class TagesArbeit(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Speicher.init(ctx)
        try { Erinnerungen.neuPlanen(ctx) } catch (e: Exception) { }
        val vorher = Speicher.aktuell.sicherung
        if (AutoSicherung.faellig(vorher, LocalDate.now())) {
            val fehler = AutoSicherung.ausfuehren(ctx)
            // Nur beim ersten Mal melden, nicht jeden Tag erneut
            if (fehler != null && vorher.autoFehler.isBlank()) Erinnerungen.zeigen(
                ctx, Meldung(Erinnerungen.kennung("autosicherung"), "Automatische Sicherung fehlgeschlagen", fehler, "menue")
            )
        }
        return Result.success()
    }

    companion object {
        fun planen(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "tagesarbeit", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<TagesArbeit>(24, TimeUnit.HOURS).build()
            )
        }
    }
}
