package com.abdulrafe89.launcher.runtime

import java.io.File

/** Validates a genuine Android OpenJDK image; the system ART VM is not treated as desktop Java. */
object RuntimeReadiness {
    fun inspect(javaHome: File?): Status = when {
        javaHome == null -> Status.MISSING
        !javaHome.isDirectory -> Status.MISSING
        !File(javaHome, "release").isFile -> Status.INVALID
        !File(javaHome, "lib/server/libjvm.so").isFile -> Status.INVALID
        !File(javaHome, "lib/modules").isFile -> Status.INVALID
        !runCatching { File(javaHome, "release").readText().contains("JAVA_VERSION=\"21") }.getOrDefault(false) -> Status.INVALID
        else -> Status.READY
    }

    enum class Status { MISSING, INVALID, READY }
}
