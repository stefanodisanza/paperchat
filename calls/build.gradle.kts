// PaperChat call engine (audio calls): Telegram's tgcalls + WebRTC, compiled with Telegram X's CMake files.
// Telegram X (github.com/TGX-Android/Telegram-X) is GPLv3: so is this module, and PaperChat with it.
// Sources: tools/fetch-calls.sh (into ../../.toolchain/tgx-src), then tools/build-calls-deps.sh.
plugins {
    id("com.android.library")
}

val toolchain = rootProject.file("../.toolchain")
val tgx = File(toolchain, "tgx-src")
val webrtc = File(tgx, "app/jni/tgvoip/third_party/webrtc")

android {
    namespace = "app.paperchat.calls"
    compileSdk = 35
    ndkVersion = "30.0.16248370"

    defaultConfig {
        minSdk = 29
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DTGX_ROOT_DIR=${tgx.absolutePath}",
                    "-DCALLS_DEPS_DIR=${File(toolchain, "calls-deps").absolutePath}",
                    "-DOPENSSL_DIR=${File(toolchain, "td-src/example/android/third-party/openssl").absolutePath}",
                    "-DANDROID_STL=c++_static",
                    // Same flags as Telegram X's build of tgcalls.
                    "-DCMAKE_C_FLAGS=-D_LARGEFILE_SOURCE=1 -w -Werror=return-type -ferror-limit=0 -fno-exceptions -O3 -finline-functions",
                    "-DCMAKE_CXX_FLAGS=-std=c++17 -w -Werror=return-type -ferror-limit=0 -fno-exceptions -O3 -finline-functions",
                    "-DCMAKE_C_VISIBILITY_PRESET=hidden",
                    "-DCMAKE_CXX_VISIBILITY_PRESET=hidden",
                    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,--gc-sections,--icf=safe -Wl,--build-id=sha1",
                    "-DCMAKE_BUILD_TYPE=Release",
                )
                targets += "tgcallsjni"
            }
        }
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        // The engine is always built optimized: a debug WebRTC is huge and too slow for real-time audio.
        getByName("debug") { externalNativeBuild { cmake { arguments += "-DCMAKE_BUILD_TYPE=Release" } } }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets["main"].java.srcDirs(
        "src/main/java",
        rootProject.file("tdlib/java"),
        "$webrtc/rtc_base/java/src",
        "$webrtc/modules/audio_device/android/java/src",
        "$webrtc/sdk/android/api",
        "$webrtc/sdk/android/src/java",
        File(tgx, "thirdparty/WebRTC/src/java"),
    )

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("androidx.annotation:annotation:1.6.0")
}
