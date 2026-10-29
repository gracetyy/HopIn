package hk.hku.hopin.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import hk.hku.hopin.domain.Place

data class AppActions(
    val onProfile: () -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onMap: (Place, Boolean) -> Unit = { _, _ -> },
    val hasUnread: Boolean = false,
    val avatarPath: String? = null,
)
val LocalAppActions = staticCompositionLocalOf { AppActions() }
