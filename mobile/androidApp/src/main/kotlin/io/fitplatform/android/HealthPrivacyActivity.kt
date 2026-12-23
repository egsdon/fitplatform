package io.fitplatform.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import io.fitplatform.contracts.api.account.Terms

/** Health Connect asks an app why it wants its data: this opens the privacy policy and is gone. */
class HealthPrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.API_BASE_URL.trimEnd('/') + Terms.PRIVACY)))
        } catch (_: ActivityNotFoundException) {
            // No browser: nothing to show it in.
        }
        finish()
    }
}
