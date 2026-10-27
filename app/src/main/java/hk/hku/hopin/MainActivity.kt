package hk.hku.hopin

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import hk.hku.hopin.platform.GoalReminders
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hk.hku.hopin.data.AuthStatus
import hk.hku.hopin.ui.AuthScreen
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import hk.hku.hopin.platform.CurrentLocationSource
import hk.hku.hopin.ui.HopInApp
import hk.hku.hopin.ui.MainViewModel
import hk.hku.hopin.ui.theme.HopInTheme

class MainActivity : ComponentActivity() {
    private var pendingOccurrence by mutableStateOf<String?>(null)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingOccurrence = intent.getStringExtra(GoalReminders.EXTRA_OCCURRENCE_ID)
    }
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
        pendingOccurrence = intent.getStringExtra(GoalReminders.EXTRA_OCCURRENCE_ID)
        enableEdgeToEdge()
        val app = application as HopInApplication
        setContent {
            val status by app.auth.status.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            androidx.compose.runtime.LaunchedEffect(status) {
                if (status is AuthStatus.SignedOut) viewModelStore.clear()
            }
            val changeLanguage: (String) -> Unit = { language ->
                getSharedPreferences("preferences", MODE_PRIVATE).edit().putString("language", language).apply()
                recreate()
            }
            HopInTheme {
                when (val current = status) {
                    AuthStatus.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    AuthStatus.RestoreFailed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.auth_network_error))
                            Button(onClick = { scope.launch { app.auth.restore() } }) { Text(stringResource(R.string.retry)) }
                            androidx.compose.material3.TextButton(onClick = { scope.launch { app.auth.signOut() } }) {
                                Text(stringResource(R.string.auth_sign_out))
                            }
                        }
                    }
                    AuthStatus.SignedOut -> AuthScreen(app.auth, changeLanguage)
                    is AuthStatus.SignedIn -> key(current.sessionId) {
                        val factory = remember(current.sessionId) {
                            viewModelFactory {
                                initializer { MainViewModel(app.goalsForUser(current.userId), CurrentLocationSource(app), app.photoVerifier, app.clock, createSavedStateHandle()) }
                            }
                        }
                        val model: MainViewModel = viewModel(key = "main-${current.sessionId}", factory = factory)
                        HopInApp(model, pendingOccurrence, { pendingOccurrence = null; intent.removeExtra(GoalReminders.EXTRA_OCCURRENCE_ID) },
                            onSignOut = { scope.launch { runCatching { app.auth.signOut() } } }, onLanguage = changeLanguage)
                    }
                }
            }
        }
    }
}
