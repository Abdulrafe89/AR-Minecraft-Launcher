package com.abdulrafe89.launcher.core

data class LauncherState(
    val selectedVersion: String? = null,
    val accountName: String? = null,
    val ownedJavaEdition: Boolean = false,
    val runtimeReady: Boolean = false,
) {
    val canLaunch: Boolean
        get() = selectedVersion != null && accountName != null && ownedJavaEdition && runtimeReady
}
