package com.abdulrafe89.launcher.runtime

/** The Android system VM is not treated as a Minecraft desktop Java runtime. */
object RuntimeReadiness {
    fun inspect(installedRuntimeDirectory: java.io.File?): Status = when {
        installedRuntimeDirectory == null -> Status.MISSING
        !installedRuntimeDirectory.isDirectory -> Status.INVALID
        else -> Status.MISSING
    }

    enum class Status { MISSING, INVALID }
}
