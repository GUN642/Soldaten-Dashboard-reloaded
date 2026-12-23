package de.gun.dashboard.reloaded.ui.seiten

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gun.dashboard.reloaded.daten.AutoSicherung
import de.gun.dashboard.reloaded.daten.Speicher
import de.gun.dashboard.reloaded.ui.Etikett
import de.gun.dashboard.reloaded.ui.Fliesstext
import de.gun.dashboard.reloaded.ui.Hinweis
import de.gun.dashboard.reloaded.ui.Knopf
import de.gun.dashboard.reloaded.ui.Knopfreihe
import de.gun.dashboard.reloaded.ui.LocalPalette
import de.gun.dashboard.reloaded.ui.LocalSteuerung
import de.gun.dashboard.reloaded.ui.Pille
import de.gun.dashboard.reloaded.ui.Punkt
import de.gun.dashboard.reloaded.ui.ECKEN
import de.gun.dashboard.reloaded.ui.ECKEN_FELD
import de.gun.dashboard.reloaded.ui.Schrift
import de.gun.dashboard.reloaded.ui.feldFarben
import kotlinx.coroutines.launch

private const val MIN_LAENGE = 8

/** Wöchentliche verschlüsselte Sicherung: Passwort und Ordner festlegen, ein- und ausschalten. */
@Composable
fun AutoSicherungEinstellungen() {
    val p = LocalPalette.current
    val st = LocalSteuerung.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = aktuelleDaten().sicherung
    var passwortOffen by remember { mutableStateOf(false) }
    var hatPasswort by remember { mutableStateOf(AutoSicherung.hatPasswort(ctx)) }
    // Einschalten führt durch die fehlenden Schritte: Passwort, dann Ordner, dann erste Sicherung
    var einrichten by remember { mutableStateOf(false) }
    var laeuft by remember { mutableStateOf(false) }

    fun sichern() {
        laeuft = true
        scope.launch {
            val fehler = AutoSicherung.ausfuehren(ctx)
            laeuft = false
            if (fehler == null) st.kurz("Verschlüsselte Sicherung gespeichert") else st.melden("Automatische Sicherung", fehler)
        }
    }

    fun einschalten() {
        Speicher.aendern { it.copy(sicherung = it.sicherung.copy(auto = true)) }
        einrichten = false
        sichern()
    }

    val ordnerWahl = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) { einrichten = false; return@rememberLauncherForActivityResult }
        try {
            AutoSicherung.ordnerMerken(ctx, uri)
            if (einrichten) einschalten()
        } catch (e: Exception) {
            einrichten = false
            st.melden("Ordner", "Auf diesen Ordner lässt sich nicht dauerhaft zugreifen. Bitte einen anderen wählen.")
        }
    }

    Etikett("Automatisch, verschlüsselt")
    Knopfreihe {
        Pille("Wöchentlich sichern", s.auto) {
            if (s.auto) Speicher.aendern { it.copy(sicherung = it.sicherung.copy(auto = false, autoFehler = "")) }
            else {
                einrichten = true
                if (!hatPasswort) passwortOffen = true
                else if (s.ordner.isBlank()) ordnerWahl.launch(null)
                else einschalten()
            }
        }
        if (s.auto) Knopf(if (laeuft) "Sichert …" else "Jetzt sichern", klein = true, aktiv = !laeuft) { sichern() }
        if (s.auto || s.ordner.isNotBlank()) Knopf("Ordner ändern", klein = true) { ordnerWahl.launch(null) }
        if (hatPasswort) Knopf("Passwort ändern", klein = true) { passwortOffen = true }
    }
    if (s.auto) {
        Fliesstext(
            "Ordner: " + AutoSicherung.ordnerName(s.ordner) + "\nLetzte: " + s.autoLetzte.ifBlank { "noch keine" }, p.textDim, 13.sp,
            Modifier.padding(top = 6.dp)
        )
        if (s.autoFehler.isNotBlank()) Fliesstext("Zuletzt fehlgeschlagen: " + s.autoFehler, p.rot, 13.sp)
    }
    Hinweis("Legt einmal pro Woche alle Daten samt Anhängen als passwortgeschützte Datei in einen Ordner deiner Wahl; die letzten fünf bleiben erhalten. " +
        "Zum Zurückholen die Datei über „Importieren“ öffnen. Ohne das Passwort sind die Daten nicht wiederherstellbar – auch nicht durch die App.")

    if (passwortOffen) PasswortDialog(
        "Passwort festlegen",
        if (hatPasswort) "Gilt ab der nächsten Sicherung. Ältere Dateien öffnet weiterhin nur das bisherige Passwort."
        else "Mindestens $MIN_LAENGE Zeichen. Bitte gut aufbewahren: Ohne Passwort lässt sich die Sicherung nicht öffnen.",
        wiederholen = true, knopf = "Speichern",
        onAbbruch = { passwortOffen = false; einrichten = false },
    ) { pw ->
        AutoSicherung.passwortSetzen(ctx, pw)
        hatPasswort = true
        passwortOffen = false
        if (einrichten) { if (Speicher.aktuell.sicherung.ordner.isBlank()) ordnerWahl.launch(null) else einschalten() }
    }
}

/** Passwort abfragen; [onFertig] darf dauern, seine Fehlermeldung erscheint im Dialog. */
@Composable
fun PasswortDialog(
    titel: String, text: String, wiederholen: Boolean, knopf: String,
    onAbbruch: () -> Unit, onFertig: suspend (String) -> Unit,
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var sichtbar by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf("") }
    var laeuft by remember { mutableStateOf(false) }

    fun weiter() {
        if (laeuft) return
        fehler = when {
            pw.isEmpty() -> "Bitte ein Passwort eingeben."
            wiederholen && pw.length < MIN_LAENGE -> "Mindestens $MIN_LAENGE Zeichen."
            wiederholen && pw != pw2 -> "Die Passwörter stimmen nicht überein."
            else -> ""
        }
        if (fehler.isNotEmpty()) return
        laeuft = true
        scope.launch {
            try { onFertig(pw) } catch (e: Exception) { fehler = e.message ?: "Fehlgeschlagen." } finally { laeuft = false }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!laeuft) onAbbruch() },
        title = { Punkt(titel.uppercase(), 18.sp) },
        text = {
            Column {
                Fliesstext(text, p.textDim, 13.sp)
                PasswortFeld(pw, { pw = it }, "Passwort", sichtbar)
                if (wiederholen) PasswortFeld(pw2, { pw2 = it }, "Passwort wiederholen", sichtbar)
                Knopfreihe { Pille("Anzeigen", sichtbar) { sichtbar = !sichtbar } }
                if (fehler.isNotEmpty()) Fliesstext(fehler, p.rot, 13.sp, Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { weiter() }) {
                Text(if (laeuft) "BITTE WARTEN …" else knopf.uppercase(), fontFamily = Schrift.mono, color = p.akzent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = { if (!laeuft) onAbbruch() }) { Text("ABBRECHEN", fontFamily = Schrift.mono, color = p.textDim) } },
        containerColor = p.panel, shape = ECKEN,
    )
}

@Composable
private fun PasswortFeld(wert: String, onWert: (String) -> Unit, label: String, sichtbar: Boolean) {
    OutlinedTextField(
        value = wert, onValueChange = onWert, singleLine = true, shape = ECKEN_FELD, colors = feldFarben(),
        label = { Text(label, fontFamily = Schrift.text, fontSize = 12.sp) },
        visualTransformation = if (sichtbar) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}
