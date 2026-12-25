package io.streethold.android

import android.telephony.TelephonyManager
import android.text.format.DateFormat
import io.streethold.shared.AndroidCrashes
import io.streethold.shared.CrashFile
import io.streethold.shared.PhoneHours
import io.streethold.shared.health.AndroidHealth
import io.streethold.shared.health.HealthStore
import io.streethold.shared.plus.PlusShop
import io.streethold.shared.profile.PhoneCountry
import io.streethold.shared.record.Gps
import io.streethold.shared.record.HeartStrap
import io.streethold.shared.record.RunVoice
import io.streethold.shared.widget.HomeWidgets
import io.streethold.shared.reminders.Notifier
import java.util.Locale
import org.koin.dsl.module
import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.streethold.data.api.ApiConfig
import io.streethold.shared.AndroidApp
import io.streethold.shared.AppLinks
import io.streethold.shared.di.initKoin
import org.koin.android.ext.koin.androidContext

class FitApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val crashes = AndroidCrashes(this, BuildConfig.VERSION_NAME).also { it.watch() }
        initKoin(ApiConfig(baseUrl = BuildConfig.API_BASE_URL, logging = BuildConfig.DEBUG, version = BuildConfig.VERSION_NAME)) {
            androidContext(this@FitApplication)
            modules(
                module {
                    single<CrashFile> { crashes }
                    single<Notifier> { AndroidNotifier(this@FitApplication) }
                    single {
                        PhoneCountry {
                            val phone = getSystemService(TelephonyManager::class.java)
                            listOf(phone?.networkCountryIso, phone?.simCountryIso, Locale.getDefault().country).firstOrNull { !it.isNullOrBlank() }
                        }
                    }
                    single { PhoneHours { DateFormat.is24HourFormat(this@FitApplication) } }
                    single<Gps> { AndroidGps(this@FitApplication) }
                    single<RunVoice> { AndroidRunVoice(this@FitApplication) }
                    single<HeartStrap> { AndroidHeartStrap(this@FitApplication) }
                    single<HealthStore> { AndroidHealth(this@FitApplication) }
                    single<PlusShop> { PlayShop(this@FitApplication) }
                    single<HomeWidgets> { AndroidHomeWidgets(this@FitApplication) }
                },
            )
        }
        AndroidPush.start(this)
        CheckWorker.schedule(this)
    }
}

/** `singleTask` in the manifest: the browser coming back with an app link reaches this activity in [onNewIntent]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is dark whatever the phone is set to, so the clock and battery are always white.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // The sign that showed while the app loaded: the app's own first frame has it in the same place (Opening.kt).
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() } else window.setBackgroundDrawableResource(R.color.ground)
        // A recreated activity gets its old intent again: that link was already handled.
        if (savedInstanceState == null) handleLink(intent)
        setContent { AndroidApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent?) {
        // Opened again from the recent apps, the phone hands over the link of last time.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let(AppLinks::handle)
    }
}
