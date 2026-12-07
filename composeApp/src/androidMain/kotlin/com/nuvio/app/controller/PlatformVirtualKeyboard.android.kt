package com.nuvio.app.controller

actual object PlatformVirtualKeyboard {
    actual var isKeyboardActive: Boolean = false
    actual val supportsNativeWindowsKeyboard: Boolean = false
    actual val isInAppOskSupported: Boolean = false
    actual fun show(fromAutoFocus: Boolean) {}
    actual fun hide() {}
    actual fun registerInputFocusRestorer(restorer: (() -> Unit)?) {}
}
