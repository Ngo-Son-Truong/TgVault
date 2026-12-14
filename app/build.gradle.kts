import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

// local.properties (KHÔNG commit; CI ghi từ GitHub Secrets, không in giá trị ra log):
//  - tgvault.botToken / tgvault.chatId → chỉ bộ test Telegram thật (KHÔNG vào APK)
//  - tgvault.tdlibApiId / tgvault.tdlibApiHash → BuildConfig (api_id/api_hash MTProto —
//    chuẩn mọi client Telegram đều embed trong APK) để app bật MTProto ngay khi cài
val localProps = Properties()
val localPropsFile = rootProject.file("local.properties")
if (localPropsFile.exists()) {
    localPropsFile.inputStream().use { localProps.load(it) }
}

/** Escape giá trị cho buildConfigField kiểu String (value gắn nguyên văn vào BuildConfig.java). */
fun String?.asBuildConfigString(): String {
    val escaped =
        this.orEmpty()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
    return "\"$escaped\""
}

android {
    namespace = "com.tgvault.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tgvault.app"
        minSdk = 29
        targetSdk = 36
        // CI release job khắc version theo tag (v0.1.<run>) — app nhận diện "đã là bản
        // mới nhất" sau khi cập nhật, không bị hỏi lại. Local giữ mặc định 0.1.0.
        versionCode = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("appVersionName").getOrElse("0.1.0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // M10-4: app chỉ ship en + vi → loại tài nguyên locale thừa từ thư viện (nhỏ APK hơn)
        resourceConfigurations += setOf("en", "vi")
        // MTProto (TDLib): api_id/api_hash từ local.properties (CI: Secrets API_ID/API_HASH).
        // ConfigRepositoryImpl dùng làm mặc định khi user chưa nhập trong Cài đặt.
        // KHÔNG log/echo giá trị ở bất kỳ đâu.
        buildConfigField(
            "int",
            "TDLIB_API_ID",
            localProps.getProperty("tgvault.tdlibApiId")?.trim()?.toIntOrNull()?.toString() ?: "0",
        )
        buildConfigField(
            "String",
            "TDLIB_API_HASH",
            localProps.getProperty("tgvault.tdlibApiHash")?.trim().asBuildConfigString(),
        )
    }

    signingConfigs {
        named("debug") {
            // Keystore CỐ ĐỊNH commit kèm repo (DEMO): mọi build local + CI ký cùng một
            // khoá → APK từ GitHub Release cài ĐÈ qua in-app update không lỗi
            // "package conflicts". KHÔNG áp dụng cho app phát hành thật (khoá lộ =
            // ai cũng ký được app giả mạo); SPEC §14 chỉ cấm commit khoá THẬT.
            val demoKeystore = rootProject.file("keystore/tgvault-debug.p12")
            if (demoKeystore.exists()) {
                storeFile = demoKeystore
                storePassword = "android"
                keyAlias = "tgvault"
                keyPassword = "android"
            }
        }
        // M10-7: khoá phát hành THẬT do chủ dự án giữ (KHÔNG commit — SPEC §14).
        // CI truyền qua -PreleaseStoreFile/-PreleaseStorePassword/-PreleaseKeyAlias/
        // -PreleaseKeyPassword (đọc từ GitHub Secrets); thiếu → fallback khoá debug
        // demo (fork/local vẫn build được, release notes ghi chú "demo key").
        create("release") {
            val storePath = providers.gradleProperty("releaseStoreFile").orNull
            val demoKeystore = rootProject.file("keystore/tgvault-debug.p12")
            if (storePath != null) {
                storeFile = rootProject.file(storePath)
                storePassword = providers.gradleProperty("releaseStorePassword").get()
                keyAlias = providers.gradleProperty("releaseKeyAlias").get()
                keyPassword = providers.gradleProperty("releaseKeyPassword").get()
            } else if (demoKeystore.exists()) {
                storeFile = demoKeystore
                storePassword = "android"
                keyAlias = "tgvault"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // thêm bản .txt cạnh .html để CI đọc được lỗi (HTML không grep gọn)
        textReport = true
        // Version pin có chủ đích (docs/DECISIONS.md) — tắt các check "đã có bản mới"
        disable +=
            listOf(
                "GradleDependency",
                "NewerVersionAvailable",
                "OldTargetApi",
                // Media3 đánh dấu phần lớn API là UnstableApi; lint androidx không nhận
                // Kotlin @OptIn — tắt check này (chuẩn trong media3 samples chính chủ).
                "UnsafeOptInUsageError",
                "AndroidGradlePluginVersion",
            )
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes +=
                setOf(
                    "META-INF/DEPENDENCIES",
                    "META-INF/LICENSE",
                    "META-INF/LICENSE.txt",
                    "META-INF/NOTICE",
                    "META-INF/NOTICE.txt",
                    "META-INF/ASL2.0",
                )
        }
    }

    // SPEC §6: Android Lint warnings-as-errors cho :app
    lint {
        abortOnError = true
        warningsAsErrors = true
    }

    testOptions {
        // Robolectric cần truy cập tài nguyên (Room in-memory test)
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    // SPEC §16: exportSchema — schema JSON sinh vào app/schemas/ và được commit
    arg("room.schemaLocation", "$projectDir/schemas")
}

ktlint {
    // version: dùng mặc định của plugin (12.2.0 → ktlint 1.5.x) — tránh khai báo trùng
    android.set(false)
    outputToConsole.set(true)
    ignoreFailures.set(false)
}

detekt {
    config.setFrom("${rootProject.projectDir}/config/detekt/detekt.yml")
    buildUponDefaultConfig = true
    parallel = true
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    jvmTarget = "17"
}

// Robolectric mặc định tải android-all từ Maven LÚC CHẠY TEST → hay flake trên CI.
// Kéo trước bằng Gradle (được setup-gradle cache + retry) và trỏ Robolectric tới thư mục đó;
// artifact nào thiếu Robolectric vẫn tự tải bổ sung.
val robolectricJars = configurations.create("robolectricJars")
dependencies {
    "robolectricJars"(libs.robolectric.android.all)
}
val primeRobolectricJars =
    tasks.register<Copy>("primeRobolectricJars") {
        from(robolectricJars)
        into(layout.buildDirectory.dir("robolectric-jars"))
    }

tasks.withType<Test>().configureEach {
    dependsOn(primeRobolectricJars)
    systemProperty(
        "robolectric.dependency.dir",
        layout.buildDirectory.dir("robolectric-jars").get().asFile.absolutePath,
    )
    if (project.hasProperty("runTelegramLive")) {
        systemProperty("tgvault.runLive", "true")
        systemProperty("tgvault.botToken", localProps.getProperty("tgvault.botToken").orEmpty())
        systemProperty("tgvault.chatId", localProps.getProperty("tgvault.chatId").orEmpty())
    }
}

dependencies {
    // Compose (BOM quản lý phiên bản)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.foundation)
    implementation(libs.compose.runtime)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // AndroidX nền tảng
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)

    // DI
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    // Dữ liệu
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Bất đồng bộ + mạng
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    // Truyền tải nền (M3) + lưu token an toàn (M4)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.common)
    implementation(libs.tink.android)
    implementation(libs.bouncycastle.bcprov)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.process)

    // Log (che token qua TokenRedactor — SPEC §14)
    implementation(libs.timber)

    // Test JVM
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.androidx.work.testing)

    // Test thiết bị (Compose UI — dùng từ M4)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.junit.ext)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.compose.ui.test.junit4)

    // TDLib (MTProto): tải video trực tiếp từ Telegram DC thay vì Bot API (nhanh hơn nhiều)
    implementation(libs.tdl.coroutines)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    // M10-4: LeakCanary tự chạy trong debug, cảnh báo leak Activity/Fragment/ViewModel
    debugImplementation(libs.leakcanary)
}
