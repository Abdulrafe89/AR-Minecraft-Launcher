#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <string>
#include <vector>

#define LOG_TAG "ARMinecraftRuntime"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

using CreateJavaVM = jint (*)(JavaVM **, void **, void *);

static std::string read_string(JNIEnv *env, jstring value) {
    if (!value) return {};
    const char *utf = env->GetStringUTFChars(value, nullptr);
    if (!utf) return {};
    std::string copy(utf);
    env->ReleaseStringUTFChars(value, utf);
    return copy;
}

static std::vector<std::string> read_array(JNIEnv *env, jobjectArray values) {
    std::vector<std::string> result;
    if (!values) return result;
    const jsize count = env->GetArrayLength(values);
    result.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        result.push_back(read_string(env, item));
        env->DeleteLocalRef(item);
    }
    return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_abdulrafe89_arminecraftlauncher_NativeJvm_run(
        JNIEnv *androidEnv, jclass,
        jstring javaHomeValue, jstring classPathValue, jstring mainClassValue,
        jstring gameDirectoryValue, jint heapMegabytes,
        jobjectArray jvmOptionValues, jobjectArray gameArgumentValues) {
    const std::string javaHome = read_string(androidEnv, javaHomeValue);
    const std::string classPath = read_string(androidEnv, classPathValue);
    const std::string mainClass = read_string(androidEnv, mainClassValue);
    const std::string gameDirectory = read_string(androidEnv, gameDirectoryValue);
    auto customOptions = read_array(androidEnv, jvmOptionValues);
    auto gameArguments = read_array(androidEnv, gameArgumentValues);
    if (javaHome.empty() || classPath.empty() || mainClass.empty() || gameDirectory.empty()) {
        LOGE("Refusing to start Java with incomplete paths or main class");
        return -10;
    }
    if (heapMegabytes < 256 || heapMegabytes > 8192) {
        LOGE("Heap allocation is outside the safe range");
        return -11;
    }

    const std::string vmPath = javaHome + "/lib/server/libjvm.so";
    void *handle = dlopen(vmPath.c_str(), RTLD_NOW | RTLD_GLOBAL);
    if (!handle) {
        LOGE("Unable to load Android JVM %s: %s", vmPath.c_str(), dlerror());
        return -1;
    }
    auto createVm = reinterpret_cast<CreateJavaVM>(dlsym(handle, "JNI_CreateJavaVM"));
    if (!createVm) {
        LOGE("Android JVM does not export JNI_CreateJavaVM: %s", dlerror());
        dlclose(handle);
        return -2;
    }

    std::vector<std::string> optionStorage;
    optionStorage.reserve(customOptions.size() + 7);
    optionStorage.push_back("-Djava.home=" + javaHome);
    optionStorage.push_back("-Djava.class.path=" + classPath);
    optionStorage.push_back("-Djava.library.path=" + javaHome + "/lib:" + gameDirectory + "/natives");
    optionStorage.push_back("-Duser.dir=" + gameDirectory);
    optionStorage.push_back("-Duser.home=" + gameDirectory);
    optionStorage.push_back("-Dfile.encoding=UTF-8");
    optionStorage.push_back("-Xmx" + std::to_string(heapMegabytes) + "m");
    for (const auto &option : customOptions) {
        if (option.rfind("-Xmx", 0) == 0 || option.rfind("-Djava.home", 0) == 0 ||
            option.rfind("-Djava.class.path", 0) == 0 || option.rfind("-Djava.library.path", 0) == 0) {
            LOGE("Ignoring a custom JVM option that overrides a protected launch value");
            continue;
        }
        optionStorage.push_back(option);
    }

    std::vector<JavaVMOption> options(optionStorage.size());
    for (size_t i = 0; i < optionStorage.size(); ++i) {
        options[i].optionString = optionStorage[i].data();
        options[i].extraInfo = nullptr;
    }
    JavaVMInitArgs args{};
    args.version = JNI_VERSION_1_8;
    args.nOptions = static_cast<jint>(options.size());
    args.options = options.data();
    args.ignoreUnrecognized = JNI_FALSE;

    JavaVM *vm = nullptr;
    JNIEnv *gameEnv = nullptr;
    const jint createResult = createVm(&vm, reinterpret_cast<void **>(&gameEnv), &args);
    if (createResult != JNI_OK || !vm || !gameEnv) {
        LOGE("JNI_CreateJavaVM failed: %d", createResult);
        dlclose(handle);
        return createResult == JNI_OK ? -3 : createResult;
    }
    LOGI("OpenJDK VM started. Calling %s", mainClass.c_str());

    std::string className(mainClass);
    for (char &c : className) if (c == '.') c = '/';
    jclass entry = gameEnv->FindClass(className.c_str());
    if (!entry) {
        if (gameEnv->ExceptionCheck()) gameEnv->ExceptionDescribe();
        gameEnv->ExceptionClear();
        LOGE("Could not load game entry class %s", className.c_str());
        vm->DestroyJavaVM();
        dlclose(handle);
        return -4;
    }
    jmethodID mainMethod = gameEnv->GetStaticMethodID(entry, "main", "([Ljava/lang/String;)V");
    if (!mainMethod) {
        if (gameEnv->ExceptionCheck()) gameEnv->ExceptionDescribe();
        gameEnv->ExceptionClear();
        LOGE("Entry class has no public static main(String[]) method");
        vm->DestroyJavaVM();
        dlclose(handle);
        return -5;
    }
    jclass stringClass = gameEnv->FindClass("java/lang/String");
    jobjectArray argsArray = gameEnv->NewObjectArray(static_cast<jsize>(gameArguments.size()), stringClass, nullptr);
    for (size_t i = 0; argsArray && i < gameArguments.size(); ++i) {
        jstring value = gameEnv->NewStringUTF(gameArguments[i].c_str());
        gameEnv->SetObjectArrayElement(argsArray, static_cast<jsize>(i), value);
        gameEnv->DeleteLocalRef(value);
    }
    if (argsArray) gameEnv->CallStaticVoidMethod(entry, mainMethod, argsArray);
    const bool threw = gameEnv->ExceptionCheck();
    if (threw) {
        gameEnv->ExceptionDescribe();
        gameEnv->ExceptionClear();
        LOGE("Java main method exited with an exception");
    }
    gameEnv->DeleteLocalRef(argsArray);
    gameEnv->DeleteLocalRef(stringClass);
    gameEnv->DeleteLocalRef(entry);
    vm->DestroyJavaVM();
    dlclose(handle);
    return threw ? -6 : 0;
}
