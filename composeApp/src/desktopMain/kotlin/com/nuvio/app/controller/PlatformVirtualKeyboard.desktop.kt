package com.nuvio.app.controller

import com.nuvio.app.features.player.desktop.DesktopHostOs

actual object PlatformVirtualKeyboard {
    @Volatile
    actual var isKeyboardActive: Boolean = false

    actual val supportsNativeWindowsKeyboard: Boolean
        get() = DesktopHostOs.current == DesktopHostOs.WINDOWS

    actual val isInAppOskSupported: Boolean = true

    actual fun show(fromAutoFocus: Boolean) {
        if (!ControllerManager.isControllerActive.value) return
        if (InAppOskSettings.shouldUseInAppOsk()) {
            InAppOskController.openRegistered(fromAutoFocus = fromAutoFocus)
            return
        }
        if (DesktopHostOs.current != DesktopHostOs.WINDOWS) return
        WindowsVirtualKeyboardManager.showKeyboard(fromAutoFocus = fromAutoFocus)
    }

    actual fun hide() {
        if (InAppOskController.isVisible.value) {
            InAppOskController.dismiss()
        }
        if (DesktopHostOs.current == DesktopHostOs.WINDOWS) {
            WindowsVirtualKeyboardManager.hideKeyboard()
        }
    }

    actual fun registerInputFocusRestorer(restorer: (() -> Unit)?) {
        if (DesktopHostOs.current != DesktopHostOs.WINDOWS) return
        WindowsVirtualKeyboardManager.registerInputFocusRestorer(restorer)
    }
}
