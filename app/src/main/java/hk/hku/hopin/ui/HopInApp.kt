package hk.hku.hopin.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import hk.hku.hopin.HopInApplication
import hk.hku.hopin.domain.*
import hk.hku.hopin.R
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import kotlinx.coroutines.CancellationException

private enum class Destination(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.home, Icons.Outlined.Home),
    GOALS("goals", R.string.goals, Icons.Outlined.Adjust),
    PET("pet", R.string.pet, Icons.Rounded.Pets),
    FRIENDS("friends", R.string.friends, Icons.Rounded.PeopleAlt),
    PROFILE("profile", R.string.profile, Icons.Outlined.PersonOutline),
}

@Composable
fun HopInApp(model: MainViewModel, pendingOccurrence: String?, onOccurrenceOpened: () -> Unit,
    onSignOut: () -> Unit, onLanguage: (String) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val checkIn by model.checkIn.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val context = LocalContext.current
    val app = context.applicationContext as HopInApplication
    val username by app.auth.username.collectAsStateWithLifecycle()
    val avatar by app.auth.avatar.collectAsStateWithLifecycle()
    val reminders by app.reminders.inbox.collectAsStateWithLifecycle()
    var exactReminderPrompt by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && !app.reminders.exactAlarmsAllowed()) exactReminderPrompt = true
    }
    var reviewingLegacy by remember { mutableStateOf(false) }
    var legacySelection by remember { mutableStateOf(setOf<String>()) }
    if (reviewingLegacy && state.legacy != null) {
        AlertDialog(onDismissRequest = { reviewingLegacy = false },
            title = { Text(stringResource(R.string.cloud_import_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.cloud_import_description))
                    state.legacy!!.goals.forEach { goal ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = goal.id in legacySelection, onCheckedChange = { selected ->
                                legacySelection = if (selected) legacySelection + goal.id else legacySelection - goal.id
                            })
                            Text(goal.title)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { model.importLegacy(legacySelection); reviewingLegacy = false }) { Text(stringResource(R.string.cloud_import_action)) } },
            dismissButton = { TextButton(onClick = { model.keepLegacyOnDevice(); reviewingLegacy = false }) { Text(stringResource(R.string.cloud_keep_device)) } })
    }
    var historyResult by remember { mutableStateOf<Occurrence?>(null) }
    var dismissPlacePicker by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pickingPlace by remember { mutableStateOf(false) }
    var placeId by remember { mutableStateOf<String?>(null) }
    var initialPlace by remember { mutableStateOf<Place?>(null) }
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { app.reminders.reschedule(); model.refresh() }
    LaunchedEffect(state.hasLoaded, state.snapshot.goals.any { it.reminderEnabled && !it.paused }) {
        val preferences = context.getSharedPreferences("preferences", android.content.Context.MODE_PRIVATE)
        if (state.hasLoaded && state.snapshot.goals.any { it.reminderEnabled && !it.paused } && !app.reminders.exactAlarmsAllowed() &&
            !preferences.getBoolean("exact_reminder_prompt_seen", false)) {
            preferences.edit().putBoolean("exact_reminder_prompt_seen", true).apply()
            exactReminderPrompt = true
        }
    }
    fun openOccurrence(id: String, start: Boolean = false) {
        model.openOccurrence(id) {
            nav.navigate("checkin/${Uri.encode(id)}?start=$start") { launchSingleTop = true }
        }
    }
    LaunchedEffect(pendingOccurrence, state.loading, state.hasLoaded) {
        if (pendingOccurrence != null && !state.loading && state.hasLoaded) {
            model.openOccurrence(pendingOccurrence) {
                app.reminders.markRead(pendingOccurrence)
                nav.navigate("checkin/${Uri.encode(pendingOccurrence)}") { launchSingleTop = true }
            }
            onOccurrenceOpened()
        }
    }
    val navigateTopLevel: (String) -> Unit = { target ->
        nav.navigate(target) {
            popUpTo("home")
            launchSingleTop = true
        }
    }
    val actions = AppActions(onProfile = { navigateTopLevel("profile") },
        onNotifications = { nav.navigate("notifications") { launchSingleTop = true } },
        onMap = { place, locate -> nav.navigate("map/${Uri.encode(place.name)}/${place.latitude}/${place.longitude}/${place.radiusMeters}/$locate") },
        hasUnread = reminders.any { !it.read }, avatarPath = avatar)
    CompositionLocalProvider(LocalAppActions provides actions) {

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
                                onClick = { navigateTopLevel(item.route) })
                                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (item == Destination.PET) Bunny(Modifier.width(30.dp).height(26.dp))
                                else Icon(if (selected && item == Destination.HOME) Icons.Rounded.Home else if (selected && item == Destination.PROFILE) Icons.Rounded.Person else item.icon, null, Modifier.size(26.dp), tint = tint)
                                Text(stringResource(item.label), color = tint, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.legacy != null) TextButton(onClick = { reviewingLegacy = true }) { Text(stringResource(R.string.cloud_import_title)) }
            if (state.openingOccurrence) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MutedPurple)
            state.error?.let { error ->
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Notice(stringResource(error.label()), error = true)
                    TextButton(onClick = { if (error == AppError.LOAD) model.refresh() else model.clearError() }) { Text(stringResource(R.string.retry)) }
                }
            }
            if (state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MutedPurple) }
            } else if (state.hasLoaded) NavHost(nav, startDestination = "home", modifier = Modifier.weight(1f)) {
                composable("home") {
                    HomeScreen(state, { openOccurrence(it.id) }, { nav.navigate("editor") }, actions.onProfile,
                        onPet = { navigateTopLevel("pet") }, onGoals = { navigateTopLevel("goals") }, onStartCheckIn = { openOccurrence(it.id, start = true) })
                }
                composable("goals") {
                    GoalsScreen(state, { openOccurrence(it.id) }, { nav.navigate("editor?goalId=${it.id}") },
                        { nav.navigate("editor") }, { model.refresh(it) })
                }
                composable("pet") { PetShopFlowContainer(state, model::petAction) }
                composable("friends") {
                    FriendsScreen(app.auth, state.snapshot, SocialNavigator(
                        friend = { nav.navigate("friend/${Uri.encode(it)}") },
                        find = { nav.navigate("friends/find") },
                        requests = { nav.navigate("friends/requests") },
                        createGroup = { nav.navigate("groups/create") },
                        joinGroup = { nav.navigate("groups/join") },
                        group = { nav.navigate("group/${Uri.encode(it)}") },
                        browse = { nav.navigate("friends/browse") },
                        goal = { nav.navigate("group/${Uri.encode(it)}/goal") },
                    ))
                }
                composable("friends/find") { FindFriendsScreen(app.auth) { nav.popBackStack() } }
                composable("friends/requests") { FriendRequestsScreen(app.auth) { nav.popBackStack() } }
                composable("friends/browse") {
                    FriendsBrowseScreen(app.auth, SocialNavigator(
                        back = { nav.popBackStack() },
                        friend = { nav.navigate("friend/${Uri.encode(it)}") },
                        find = { nav.navigate("friends/find") },
                        createGroup = { nav.navigate("groups/create") },
                        joinGroup = { nav.navigate("groups/join") },
                        group = { nav.navigate("group/${Uri.encode(it)}") },
                        goal = { nav.navigate("group/${Uri.encode(it)}/goal") },
                    ))
                }
                composable("friends/invite/{groupId}") { backStack ->
                    InviteFriendsScreen(app.auth, backStack.arguments?.getString("groupId").orEmpty()) { nav.popBackStack() }
                }
                composable("groups/create") {
                    CreateGroupScreen(app.auth, { nav.popBackStack() }) { id ->
                        nav.navigate("group/${Uri.encode(id)}") { popUpTo("groups/create") { inclusive = true } }
                    }
                }
                composable("groups/join") {
                    JoinGroupScreen(app.auth, { nav.popBackStack() }) { id ->
                        nav.navigate("group/${Uri.encode(id)}") { popUpTo("groups/join") { inclusive = true } }
                    }
                }
                composable("group/{id}") { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    GroupSummaryScreen(app.auth, id, groupNavigator(nav, id))
                }
                composable("group/{id}/feed") { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    GroupDetailsScreen(app.auth, id, membersTab = false, groupNavigator(nav, id))
                }
                composable("group/{id}/members") { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    GroupDetailsScreen(app.auth, id, membersTab = true, groupNavigator(nav, id))
                }
                composable("group/{id}/activity") { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    GroupActivityScreen(app.auth, id, { nav.popBackStack() }) { nav.navigate("friend/${Uri.encode(it)}") }
                }
                composable("group/{id}/goal") { backStack ->
                    GroupGoalScreen(app.auth, backStack.arguments?.getString("id").orEmpty()) { nav.popBackStack() }
                }
                composable("group/{id}/settings") { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    GroupSettingsScreen(app.auth, id, groupNavigator(nav, id))
                }
                composable("friend/{id}") { backStack ->
                    val friendId = backStack.arguments?.getString("id").orEmpty()
                    FriendProfileRoute(app.auth, friendId, onBack = { nav.popBackStack() },
                        onGoals = { nav.navigate("friend/$friendId/goals") }, onPets = { nav.navigate("friend/$friendId/pets") })
                }
                composable("friend/{id}/goals") { backStack ->
                    FriendGoalsRoute(app.auth, backStack.arguments?.getString("id").orEmpty()) { nav.popBackStack() }
                }
                composable("friend/{id}/pets") { backStack ->
                    FriendPetsRoute(app.auth, backStack.arguments?.getString("id").orEmpty()) { nav.popBackStack() }
                }
                composable("profile") {
                    LaunchedEffect(Unit) {
                        try { app.auth.refreshUsername() }
                        catch (error: CancellationException) { throw error }
                        catch (_: Exception) { /* Keep the last known username while offline. */ }
                    }
                    ProfileScreen(state.snapshot, state.now, { nav.navigate("history") }, { nav.navigate("places") },
                        { nav.navigate("categories") }, { nav.navigate("notifications") }, { workspace = true },
                        username.orEmpty(), app.auth::updateUsername, onSignOut,
                        { app.auth.deleteAccount(app::deleteLocalAccountData) }, avatarPath = avatar, onSaveAvatar = app.auth::updateAvatar,
                        onDeleteAvatar = app.auth::deleteAvatar)
                }
                composable("categories") {
                    CategoriesScreen(state.snapshot, { nav.popBackStack() }, model::saveCategory, model::deleteCategory)
                }
                composable("places") {
                    SavedPlacesScreen(state.snapshot, { nav.popBackStack() }, model::deletePlace,
                        { id, place -> placeId = id; initialPlace = place; pickingPlace = true })
                }
                composable("notifications") {
                    NotificationsScreen(reminders, { nav.popBackStack() }) { item ->
                        model.openOccurrence(item.occurrenceId) {
                            app.reminders.markRead(item.id)
                            nav.navigate("checkin/${Uri.encode(item.occurrenceId)}") { launchSingleTop = true }
                        }
                    }
                }
                composable("map/{name}/{lat}/{lon}/{radius}/{locate}") { backStack ->
                    val args = backStack.arguments!!
                    val place = Place(args.getString("name")!!, args.getString("lat")!!.toDouble(), args.getString("lon")!!.toDouble(), args.getString("radius")!!.toInt())
                    LocationMapScreen(place, args.getString("locate").toBoolean(), { nav.popBackStack() }, requestLocation, model::currentLocation)
                }
                composable("history") {
                    HistoryScreen(state, onBack = { nav.popBackStack() }) { historyResult = it }
                }
                composable("editor?goalId={goalId}", arguments = listOf(navArgument("goalId") { type = NavType.StringType; defaultValue = "" })) { backStack ->
                    val goal = state.snapshot.goals.firstOrNull { it.id == backStack.arguments?.getString("goalId") }
                    GoalEditorScreen(goal, state, { nav.popBackStack() }, { edited -> model.save(edited) {
                        nav.popBackStack()
                        if (edited.reminderEnabled && android.os.Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else if (edited.reminderEnabled && !app.reminders.exactAlarmsAllowed()) exactReminderPrompt = true
                    } },
                        model::pause, requestLocation, model::currentLocation, { model.savePlace(SavedPlace(place = it)) })
                }
                composable("checkin/{id}?start={start}", arguments = listOf(navArgument("id") { type = NavType.StringType },
                    navArgument("start") { type = NavType.BoolType; defaultValue = false })) { backStack ->
                    val id = backStack.arguments?.getString("id").orEmpty()
                    LaunchedEffect(id) { model.selectCheckIn(id) }
                    val occurrence = state.snapshot.occurrences.firstOrNull { it.id == id }
                    CheckInScreen(occurrence, state, if (checkIn.occurrenceId == id) checkIn else CheckInState(id),
                        { model.cancelCheckIn(); nav.popBackStack() }, { nav.navigate("editor?goalId=${it.id}") },
                        { nav.navigate("history") { popUpTo("home"); launchSingleTop = true } },
                        { requestLocation { model.locate(id, completeWhenReady = occurrence?.goal?.requirePhoto == false) } },
                        { model.photoCaptured(id, it); model.submit() }, model::submit,
                        model::cancelCheckIn, model::failCheckIn, startOnOpen = backStack.arguments?.getBoolean("start") == true,
                        onPhotoStarted = { model.photoCaptureStarted(id) })
                }
            }
        }
    }
    }
    historyResult?.let { HistoryResultDialog(it, state) { historyResult = null } }
    if (exactReminderPrompt) AlertDialog(onDismissRequest = { exactReminderPrompt = false },
        title = { Text(stringResource(R.string.reminder_precision_title)) },
        text = { Text(stringResource(R.string.reminder_precision_description)) },
        confirmButton = { TextButton(onClick = {
            exactReminderPrompt = false
            if (android.os.Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")))
        }) { Text(stringResource(R.string.reminder_precision_allow)) } },
        dismissButton = { TextButton(onClick = { exactReminderPrompt = false }) { Text(stringResource(R.string.reminder_precision_later)) } })
    if (pickingPlace) androidx.compose.ui.window.Dialog(onDismissRequest = { dismissPlacePicker?.invoke() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Lavender) {
            PlacePickerScreen(initialPlace, state.snapshot.savedPlaces, { pickingPlace = false }, requestLocation, model::currentLocation,
                onSelect = { place, _ -> model.savePlace(SavedPlace(id = placeId ?: java.util.UUID.randomUUID().toString(), place = place)) { pickingPlace = false } }, allowCatalogSave = false, onDismissReady = { dismissPlacePicker = it })
        }
    }
    if (workspace) AlertDialog(onDismissRequest = { workspace = false },
        title = { Text(stringResource(R.string.language)) },
        text = {
            LanguageSettingsContent(context.getSharedPreferences("preferences", android.content.Context.MODE_PRIVATE).getString("language", "").orEmpty()) {
                workspace = false; onLanguage(it)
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

private fun groupNavigator(nav: NavHostController, id: String) = SocialNavigator(
    back = { nav.popBackStack() },
    friend = { nav.navigate("friend/${Uri.encode(it)}") },
    feed = { nav.navigate("group/${Uri.encode(id)}/feed") },
    members = { nav.navigate("group/${Uri.encode(id)}/members") },
    activity = { nav.navigate("group/${Uri.encode(id)}/activity") },
    goal = { nav.navigate("group/${Uri.encode(id)}/goal") },
    settings = { nav.navigate("group/${Uri.encode(id)}/settings") },
    invite = { nav.navigate("friends/invite/${Uri.encode(id)}") },
)
