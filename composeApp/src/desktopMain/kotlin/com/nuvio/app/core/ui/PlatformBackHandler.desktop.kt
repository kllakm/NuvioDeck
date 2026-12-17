package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.nuvio.app.controller.RegisterControllerHandler

// Registers with Compose's window back dispatcher, which already receives Esc and orders
// handlers against dialogs and NavDisplay the same way BackHandler does on Android.
@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    if (enabled) {
        RegisterControllerHandler(onBack = {
            onBack()
            true
        })
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = enabled,
        onBackCompleted = onBack,
    )
}
