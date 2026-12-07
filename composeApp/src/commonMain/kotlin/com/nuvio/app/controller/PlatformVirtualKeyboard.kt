package com.nuvio.app.controller

expect object PlatformVirtualKeyboard {
    var isKeyboardActive: Boolean
    val supportsNativeWindowsKeyboard: Boolean
    val isInAppOskSupported: Boolean
    fun show(fromAutoFocus: Boolean = false)
    fun hide()
    fun registerInputFocusRestorer(restorer: (() -> Unit)?)
}
