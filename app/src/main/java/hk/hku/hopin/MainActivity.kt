package hk.hku.hopin

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import hk.hku.hopin.platform.CurrentLocationSource
import hk.hku.hopin.ui.HopInApp
import hk.hku.hopin.ui.MainViewModel
import hk.hku.hopin.ui.theme.HopInTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val tag = newBase.getSharedPreferences("preferences", MODE_PRIVATE).getString("language", "").orEmpty()
        val localized = if (tag.isEmpty()) newBase else {
            val config = Configuration(newBase.resources.configuration)
            config.setLocales(LocaleList.forLanguageTags(tag))
            newBase.createConfigurationContext(config)
        }
        super.attachBaseContext(localized)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as HopInApplication
        setContent {
            val factory = remember {
                viewModelFactory {
                    initializer { MainViewModel(app.goals, CurrentLocationSource(app), app.photoVerifier, app.clock, createSavedStateHandle()) }
                }
            }
            val model: MainViewModel = viewModel(factory = factory)
            HopInTheme {
                HopInApp(model) { language ->
                    getSharedPreferences("preferences", MODE_PRIVATE).edit().putString("language", language).apply()
                    recreate()
                }
            }
        }
    }
}
