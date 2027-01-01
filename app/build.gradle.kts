import java.io.File
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 고정 업로드 서명 키 — 키 파일(.jks)과 비밀번호는 저장소에 커밋하지 않고
// 로컬 파일(RELEASE_SIGNING_PROPERTIES)이나 환경 변수로만 주입한다.
// Android Studio에서 바로 빌드할 수 있게 ~/.gradle/gradle.properties의 RELEASE_SIGNING_PROPERTIES도 읽는다.
val releaseProps = Properties().apply {
    val path = System.getenv("RELEASE_SIGNING_PROPERTIES")
        ?: (project.findProperty("RELEASE_SIGNING_PROPERTIES") as String?)
    if (!path.isNullOrBlank()) {
        val f = File(path)
        if (f.isFile) f.inputStream().use { load(it) }
    }
}
fun signingValue(env: String, key: String): String =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: releaseProps.getProperty(key).orEmpty()

val uploadKeystoreFile = File(signingValue("RELEASE_KEYSTORE_FILE", "KEYSTORE_FILE"))
val uploadStorePassword = signingValue("RELEASE_KEYSTORE_PASSWORD", "KEYSTORE_PASSWORD")
val uploadKeyAlias = signingValue("RELEASE_KEY_ALIAS", "KEY_ALIAS")
val uploadKeyPassword = signingValue("RELEASE_KEY_PASSWORD", "KEY_PASSWORD")
val hasUploadKey = uploadKeystoreFile.isFile && uploadStorePassword.isNotEmpty() &&
    uploadKeyAlias.isNotEmpty() && uploadKeyPassword.isNotEmpty()

android {
    namespace = "com.opinionranking.app"
    compileSdk = 36

    defaultConfig {
        // Google Play 스토어용 고유 앱 ID
        applicationId = "com.opinionranking.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "1.2.8"
        // Google AdMob 앱 ID (신문 집합소, pub-4656291081553950).
        // AndroidManifest.xml 의 com.google.android.gms.ads.APPLICATION_ID 로 들어간다.
        // 디버그 빌드는 아래 debug 블록에서 Google 공식 테스트 앱 ID로 덮어쓴다.
        manifestPlaceholders["admobAppId"] = "ca-app-pub-4656291081553950~1540482109"
    }

    signingConfigs {
        if (hasUploadKey) {
            create("upload") {
                storeFile = uploadKeystoreFile
                storePassword = uploadStorePassword
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPassword
                // 세 서명 방식을 모두 명시한다: v1(JAR) + v2 + v3.
                // 일부 제조사 패키지 인스톨러/구형 검증기는 v1을 함께 요구하므로 v1을 끄지 않는다.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // 로컬에 고정 업로드 키가 있으면 debug도 같은 키로 서명한다(업데이트·덮어 설치 일관성).
            // 키가 없는 CI에서는 기본 디버그 키로 서명된다.
            if (hasUploadKey) signingConfig = signingConfigs.getByName("upload")
            // 디버그 빌드에서는 실제 광고를 요청하지 않도록 Google 공식 테스트 앱 ID를 쓴다.
            // (배너 단위 ID는 app/src/debug/res/values/strings.xml 의 테스트 ID)
            manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
        }
        release {
            isMinifyEnabled = false
            // 고정 업로드 키가 있을 때만 서명한다. 없으면 unsigned로 남는다(키를 저장소에 두지 않는다).
            if (hasUploadKey) signingConfig = signingConfigs.getByName("upload")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        viewBinding = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.jvmArgs("-Xmx1024m")
                test.maxHeapSize = System.getenv("TEST_MAX_HEAP")?.takeIf { it.isNotBlank() } ?: "2g"
                // 이 작업 환경(오프라인 Robolectric 캐시)에서만 적용되는 설정 — GitHub Actions 등 일반 환경에서는 건너뛴다.
                val tmpDir = File("/workspace/tmp/jt")
                if (tmpDir.isDirectory) test.systemProperty("java.io.tmpdir", tmpDir.absolutePath)
                val offlineDir = File("/workspace/.m2/repository/org/robolectric/android-all-instrumented/15-robolectric-14663667-2-i7")
                if (offlineDir.isDirectory && File("/workspace/.m2").isDirectory) {
                    test.systemProperty("user.home", "/workspace")
                    test.systemProperty("robolectric.offline", "true")
                    test.systemProperty("robolectric.dependency.dir", offlineDir.absolutePath)
                }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Google AdMob (하단 배너 광고). 실제 앱 ID·배너 단위 ID는 1.2.1부터 적용된다.
    // 25.x는 Kotlin 2.4 메타데이터로 컴파일되어 이 프로젝트(Kotlin 2.1.21)와 호환되지 않는다 → 24.9.0(최신 24.x 안정판, morning-alarm과 동일).
    implementation("com.google.android.gms:play-services-ads:24.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
}
