package de.gun.dashboard.reloaded.daten

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passwortgeschützte Sicherungsdatei: gzip, dann AES-256-GCM; der Schlüssel entsteht per
 * PBKDF2-HMAC-SHA256 aus dem Passwort. Aufbau: Kennung (8) | Runden (4) | Salz (16) | IV (12) | Inhalt.
 * Der Kopf ist mitgeprüft, jede Veränderung der Datei fällt beim Öffnen auf.
 */
object Verschluesselung {
    private val KENNUNG = "SDRSICH1".toByteArray(Charsets.US_ASCII)
    const val RUNDEN = 600_000
    private const val SALZ = 16
    private const val IV = 12
    private const val KOPF = 8 + 4 + SALZ + IV

    class FalschesPasswort : Exception("Das Passwort stimmt nicht oder die Datei ist beschädigt.")

    /** Abgeleiteter Schlüssel mit den Angaben, die zum erneuten Ableiten nötig sind. */
    class Schluessel(val roh: ByteArray, val salz: ByteArray, val runden: Int)

    fun ableiten(passwort: String, salz: ByteArray = zufall(SALZ), runden: Int = RUNDEN): Schluessel {
        val angabe = PBEKeySpec(passwort.toCharArray(), salz, runden, 256)
        try {
            return Schluessel(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(angabe).encoded, salz, runden)
        } finally { angabe.clearPassword() }
    }

    fun istVerschluesselt(b: ByteArray): Boolean = b.size > KOPF && KENNUNG.indices.all { b[it] == KENNUNG[it] }

    fun verschluesseln(text: String, k: Schluessel): ByteArray {
        val iv = zufall(IV)
        val kopf = ByteBuffer.allocate(KOPF).put(KENNUNG).putInt(k.runden).put(k.salz).put(iv).array()
        val gepackt = ByteArrayOutputStream().also { aus -> GZIPOutputStream(aus).use { it.write(text.toByteArray(Charsets.UTF_8)) } }.toByteArray()
        return kopf + chiffre(Cipher.ENCRYPT_MODE, k.roh, iv, kopf).doFinal(gepackt)
    }

    fun entschluesseln(b: ByteArray, passwort: String): String {
        require(istVerschluesselt(b)) { "Die Datei ist keine verschlüsselte Sicherung." }
        val p = ByteBuffer.wrap(b, KENNUNG.size, KOPF - KENNUNG.size)
        val runden = p.int
        // Schutz vor präparierten Dateien, die das Gerät minutenlang rechnen ließen
        if (runden !in 10_000..5_000_000) throw FalschesPasswort()
        val salz = ByteArray(SALZ).also { p.get(it) }
        val iv = ByteArray(IV).also { p.get(it) }
        val gepackt = try {
            chiffre(Cipher.DECRYPT_MODE, ableiten(passwort, salz, runden).roh, iv, b.copyOf(KOPF)).doFinal(b, KOPF, b.size - KOPF)
        } catch (e: AEADBadTagException) { throw FalschesPasswort() }
        return GZIPInputStream(ByteArrayInputStream(gepackt)).use { it.readBytes() }.toString(Charsets.UTF_8)
    }

    private fun chiffre(art: Int, schluessel: ByteArray, iv: ByteArray, kopf: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(art, SecretKeySpec(schluessel, "AES"), GCMParameterSpec(128, iv))
            updateAAD(kopf)
        }

    private fun zufall(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
}
