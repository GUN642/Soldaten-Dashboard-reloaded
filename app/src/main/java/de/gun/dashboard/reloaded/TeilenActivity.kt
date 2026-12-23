package de.gun.dashboard.reloaded

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Nimmt über „Teilen“ geschickten Text an (z. B. aus WhatsApp) und reicht ihn an die App weiter.
 * Eigene, unsichtbare Activity, damit die App nicht ein zweites Mal im Fenster der anderen App startet.
 */
class TeilenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val betreff = intent?.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        if (text.isNotEmpty() || betreff.isNotEmpty()) startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("geteilt", text.take(MAX_ZEICHEN)).putExtra("geteiltBetreff", betreff.take(200))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private companion object { const val MAX_ZEICHEN = 50_000 }
}
