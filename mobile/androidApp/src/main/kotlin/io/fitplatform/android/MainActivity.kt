package io.fitplatform.android

import android.telephony.TelephonyManager
import android.text.format.DateFormat
import io.fitplatform.shared.AndroidCrashes
import io.fitplatform.shared.CrashFile
import io.fitplatform.shared.PhoneHours
import io.fitplatform.shared.health.AndroidHealth
import io.fitplatform.shared.health.HealthStore
import io.fitplatform.shared.plus.PlusShop
import io.fitplatform.shared.profile.PhoneCountry
import io.fitplatform.shared.record.Gps
import io.fitplatform.shared.record.HeartStrap
import io.fitplatform.shared.record.RunVoice
import io.fitplatform.shared.widget.HomeWidgets
import io.fitplatform.shared.reminders.Notifier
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
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.shared.AndroidApp
import io.fitplatform.shared.AppLinks
import io.fitplatform.shared.di.initKoin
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
