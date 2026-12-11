package com.abdulrafe89.arminecraftlauncher

/** JNI entry point for the separately downloaded Android ARM64 OpenJDK runtime. */
internal object NativeJvm {
    init { System.loadLibrary("ar_runtime") }

    /** Runs a Java main class inside the Android OpenJDK VM. Returns the process result code. */
    external fun run(
        javaHome: String,
        classPath: String,
        mainClass: String,
        gameDirectory: String,
        heapMegabytes: Int,
        jvmOptions: Array<String>,
        gameArguments: Array<String>,
    ): Int
}
