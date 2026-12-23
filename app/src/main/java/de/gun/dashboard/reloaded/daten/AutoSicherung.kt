package de.gun.dashboard.reloaded.daten

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import de.gun.dashboard.reloaded.logik.heuteDE
import de.gun.dashboard.reloaded.logik.parseDE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Wöchentliche, verschlüsselte Sicherung in einen vom Nutzer gewählten Ordner. */
object AutoSicherung {
    const val ENDUNG = ".sdsich"
    private const val VORNE = "SoldatenDashboard_Sicherung_"
    private const val BEHALTEN = 5
    private const val ALIAS = "autosicherung"
    private val sperre = Mutex()
    private val NAME = Regex(Regex.escape(VORNE) + """\d{4}-\d{2}-\d{2}_\d{6}.*""" + Regex.escape(ENDUNG) + ".*")

    fun dateiname(zeit: LocalDateTime): String = VORNE + zeit.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")) + ENDUNG

    /** Älteste eigene Sicherungen, die über [BEHALTEN] hinausgehen; fremde Dateien bleiben unberührt. */
    fun ueberzaehlige(namen: List<String>): List<String> = namen.filter { NAME.matches(it) }.sortedDescending().drop(BEHALTEN)

    fun faellig(s: SicherungsStand, heute: LocalDate): Boolean {
        if (!s.auto || s.ordner.isBlank()) return false
        val letzte = parseDE(s.autoLetzte) ?: return true
        return !letzte.plusDays(7).isAfter(heute)
    }

    // ---------------- Schlüssel ----------------
    // Das Passwort selbst wird nie gespeichert, nur der daraus abgeleitete Schlüssel –
    // verpackt mit einem Schlüssel, der das Gerät nicht verlassen kann.

    private fun schluesselDatei(ctx: Context) = File(ctx.noBackupFilesDir, "autosicherung.key")

    fun hatPasswort(ctx: Context): Boolean = schluesselDatei(ctx).exists()

    private fun geraeteSchluessel(anlegen: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!anlegen) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build()
            )
        }.generateKey()
    }

    suspend fun passwortSetzen(ctx: Context, passwort: String) = withContext(Dispatchers.Default) {
        val k = Verschluesselung.ableiten(passwort)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, geraeteSchluessel(true)) }
        val verpackt = c.doFinal(ByteBuffer.allocate(4 + k.salz.size + k.roh.size).putInt(k.runden).put(k.salz).put(k.roh).array())
        // Erst vollständig schreiben, dann ersetzen
        val ziel = schluesselDatei(ctx)
        val neu = File(ziel.path + ".neu")
        neu.writeBytes(byteArrayOf(c.iv.size.toByte()) + c.iv + verpackt)
        if (!neu.renameTo(ziel)) throw IllegalStateException("Das Passwort konnte nicht gespeichert werden.")
    }

    private fun schluesselLesen(ctx: Context): Verschluesselung.Schluessel = try {
        val b = schluesselDatei(ctx).readBytes()
        val n = b[0].toInt()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, geraeteSchluessel(false), GCMParameterSpec(128, b, 1, n))
        }
        val p = ByteBuffer.wrap(c.doFinal(b, 1 + n, b.size - 1 - n))
        val runden = p.int
        val salz = ByteArray(16).also { p.get(it) }
        Verschluesselung.Schluessel(ByteArray(p.remaining()).also { p.get(it) }, salz, runden)
    } catch (e: Exception) {
        throw IllegalStateException("Das Passwort muss neu festgelegt werden.")
    }

    // ---------------- Ordner ----------------

    /** Dauerhaften Zugriff auf den gewählten Ordner sichern, den bisherigen freigeben. */
    fun ordnerMerken(ctx: Context, uri: Uri) {
        val rechte = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        ctx.contentResolver.takePersistableUriPermission(uri, rechte)
        val alt = Speicher.aktuell.sicherung.ordner
        if (alt.isNotBlank() && alt != uri.toString()) try {
            ctx.contentResolver.releasePersistableUriPermission(Uri.parse(alt), rechte)
        } catch (e: Exception) { }
        Speicher.aendern { it.copy(sicherung = it.sicherung.copy(ordner = uri.toString(), autoFehler = "")) }
    }

    /** Lesbarer Name des Ordners, z. B. "Documents/Sicherung". */
    fun ordnerName(ordner: String): String = try {
        DocumentsContract.getTreeDocumentId(Uri.parse(ordner)).let { id ->
            id.substringAfter(':', id).ifBlank { if (id.startsWith("primary")) "Interner Speicher" else id }
        }
    } catch (e: Exception) { "gewählter Ordner" }

    // ---------------- Sichern ----------------

    /** Sicherung jetzt schreiben. Wirft nichts, sondern liefert den Fehlertext (null = gelungen) und merkt ihn sich. */
    suspend fun ausfuehren(ctx: Context): String? = sperre.withLock {
        withContext(Dispatchers.IO) {
            val fehler = try { schreiben(ctx); null }
            catch (e: SecurityException) { "Kein Zugriff mehr auf den Ordner. Bitte neu auswählen." }
            catch (e: OutOfMemoryError) { "Zu wenig Arbeitsspeicher für die Sicherung." }
            catch (e: Exception) { e.message?.takeIf { it.isNotBlank() } ?: "Unbekannter Fehler (${e.javaClass.simpleName})." }
            Speicher.aendern {
                it.copy(sicherung = if (fehler == null) it.sicherung.copy(letzte = heuteDE(), autoLetzte = heuteDE(), autoFehler = "")
                else it.sicherung.copy(autoFehler = fehler))
            }
            Speicher.sofortSchreiben()
            fehler
        }
    }

    private fun schreiben(ctx: Context) {
        val cr = ctx.contentResolver
        val baum = Uri.parse(Speicher.aktuell.sicherung.ordner.ifBlank { throw IllegalStateException("Es ist kein Ordner ausgewählt.") })
        val ordnerId = DocumentsContract.getTreeDocumentId(baum)
        val inhalt = Verschluesselung.verschluesseln(Sicherung.exportieren(ctx, Speicher.aktuell), schluesselLesen(ctx))
        val datei = try {
            DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(baum, ordnerId), "application/octet-stream", dateiname(LocalDateTime.now()))
        } catch (e: java.io.FileNotFoundException) { null } catch (e: IllegalArgumentException) { null }
            ?: throw IllegalStateException("Der Ordner ist nicht erreichbar. Bitte neu auswählen.")
        try {
            (cr.openOutputStream(datei) ?: throw IllegalStateException("Die Datei lässt sich nicht schreiben.")).use { it.write(inhalt) }
            // Gegenlesen: erst danach dürfen ältere Sicherungen weichen
            val gelesen = cr.openInputStream(datei)?.use { it.readBytes() }
            if (gelesen == null || !gelesen.contentEquals(inhalt)) throw IllegalStateException("Die Datei wurde nicht vollständig geschrieben.")
        } catch (e: Exception) {
            try { DocumentsContract.deleteDocument(cr, datei) } catch (x: Exception) { }
            throw e
        }
        try { aufraeumen(ctx, baum, ordnerId) } catch (e: Exception) { /* ältere Dateien bleiben liegen */ }
    }

    private fun aufraeumen(ctx: Context, baum: Uri, ordnerId: String) {
        val cr = ctx.contentResolver
        val dateien = mutableMapOf<String, String>()
        cr.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(baum, ordnerId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
        )?.use { c -> while (c.moveToNext()) dateien[c.getString(1) ?: continue] = c.getString(0) ?: continue }
        for (name in ueberzaehlige(dateien.keys.toList()))
            DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(baum, dateien.getValue(name)))
    }
}
