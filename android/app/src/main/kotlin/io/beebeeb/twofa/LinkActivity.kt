package io.beebeeb.twofa

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * "Add this code", from a browser, a password manager or the camera of the phone. Shows nothing and hands the link over in memory: such a
 * link holds a setup key, and Android writes to disk with what an activity of a kept task was started.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.takeIf { it.action == Intent.ACTION_VIEW }?.data
        if (link != null && link.scheme?.lowercase() in SCHEMES) {
            (application as TwoFactorApp).links.trySend(link.toString())
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    private companion object {
        val SCHEMES = setOf("otpauth", "otpauth-migration")
    }
}
