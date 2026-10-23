package hk.hku.hopin.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import hk.hku.hopin.R
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*

private enum class Destination(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.home, Icons.Outlined.Home),
    GOALS("goals", R.string.goals, Icons.Outlined.Adjust),
    PET("pet", R.string.pet, Icons.Rounded.Pets),
    HISTORY("history", R.string.history, Icons.Outlined.AccessTime),
}

@Composable
fun HopInApp(model: MainViewModel, onLanguage: (String) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val checkIn by model.checkIn.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val context = LocalContext.current
    var workspace by remember { mutableStateOf(false) }
    var permissionHint by remember { mutableStateOf(false) }
    var permissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) permissionAction?.invoke() else permissionHint = true
        permissionAction = null
    }
    val requestLocation: (() -> Unit) -> Unit = { action ->
        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) action() else {
            permissionAction = action
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }

    Scaffold(containerColor = Lavender, contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (Destination.entries.any { it.route == route }) {
                Surface(Modifier.navigationBarsPadding().padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 14.dp),
                    shape = RoundedCornerShape(24.dp), color = Color.White, shadowElevation = 1.dp) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                        Destination.entries.forEach { item ->
                            val selected = route == item.route
                            val tint = if (selected) ActiveGold else MutedPurple
                            Column(Modifier.weight(1f).selectable(selected = selected, role = Role.Tab,
                                onClick = { nav.navigate(item.route) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } })
                                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (item == Destination.PET) Bunny(Modifier.width(30.dp).height(26.dp))
                                else Icon(if (selected && item == Destination.HOME) Icons.Rounded.Home else if (selected && item == Destination.HISTORY) Icons.Rounded.WatchLater else item.icon, null, Modifier.size(26.dp), tint = tint)
                                Text(stringResource(item.label), color = tint, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            state.error?.let { error ->
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Notice(stringResource(error.label()), error = true)
                    TextButton(onClick = { if (error == AppError.LOAD) model.refresh() else model.clearError() }) { Text(stringResource(R.string.retry)) }
                }
            }
            if (state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MutedPurple) }
            } else NavHost(nav, startDestination = "home", modifier = Modifier.weight(1f)) {
                composable("home") {
                    HomeScreen(state, { nav.navigate("checkin/${Uri.encode(it.id)}") }, { nav.navigate("editor") }, { workspace = true })
                }
                composable("goals") {
                    GoalsScreen(state, { nav.navigate("checkin/${Uri.encode(it.id)}") }, { nav.navigate("editor?goalId=${it.id}") },
                        { nav.navigate("editor") }, { model.refresh(it) })
                }
                composable("pet") { PetScreen(state) }
                composable("history") { HistoryScreen(state) { nav.navigate("checkin/${Uri.encode(it.id)}") } }
                composable("editor?goalId={goalId}", arguments = listOf(navArgument("goalId") { type = NavType.StringType; defaultValue = "" })) { backStack ->
                    val goal = state.snapshot.goals.firstOrNull { it.id == backStack.arguments?.getString("goalId") }
                    GoalEditorScreen(goal, state, { nav.popBackStack() }, { model.save(it) { nav.popBackStack() } },
                        model::pause, requestLocation, model::currentLocation)
                }
                composable("checkin/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    LaunchedEffect(id) { model.selectCheckIn(id) }
                    val occurrence = state.snapshot.occurrences.firstOrNull { it.id == id }
                    CheckInScreen(occurrence, state, if (checkIn.occurrenceId == id) checkIn else CheckInState(id),
                        { model.cancelCheckIn(); nav.popBackStack() }, { nav.navigate("editor?goalId=${it.id}") },
                        { nav.navigate("history") { popUpTo("home"); launchSingleTop = true } },
                        { requestLocation { model.locate(id) } }, { model.photoCaptured(id, it) }, model::submit,
                        model::cancelCheckIn, model::failCheckIn)
                }
            }
        }
    }
    if (workspace) AlertDialog(onDismissRequest = { workspace = false },
        title = { Text(stringResource(R.string.workspace_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.local_description))
                Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
                listOf("" to R.string.system_language, "en" to R.string.english, "zh-Hant" to R.string.traditional_chinese).forEach { (code, label) ->
                    TextButton(onClick = { workspace = false; onLanguage(code) }) { Text(stringResource(label)) }
                }
            }
        }, confirmButton = { TextButton(onClick = { workspace = false }) { Text(stringResource(R.string.close)) } })
    if (permissionHint) AlertDialog(onDismissRequest = { permissionHint = false },
        title = { Text(stringResource(R.string.place)) }, text = { Text(stringResource(R.string.permission_settings_hint)) },
        confirmButton = { TextButton(onClick = {
            permissionHint = false
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }) { Text(stringResource(R.string.open_settings)) } },
        dismissButton = { TextButton(onClick = { permissionHint = false }) { Text(stringResource(R.string.cancel)) } })
}
