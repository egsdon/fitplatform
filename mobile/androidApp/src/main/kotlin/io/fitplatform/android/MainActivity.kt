package io.fitplatform.android

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.shared.AndroidApp
import io.fitplatform.shared.di.initKoin
import org.koin.android.ext.koin.androidContext

class FitApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(ApiConfig(baseUrl = BuildConfig.API_BASE_URL, logging = BuildConfig.DEBUG)) {
            androidContext(this@FitApplication)
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AndroidApp() }
    }
}
