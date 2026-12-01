// LightningOS: Gradle build for testing the redesign on any phone. Without the FM library
// the app runs a demo tuner (see FmTuner.java). The ROM still builds from Android.bp.
plugins {
    alias(libs.plugins.android.application)
}

val srcManifest = rootProject.file("AndroidManifest.xml")
val devManifest = file("build-manifest/AndroidManifest.xml")
devManifest.parentFile.mkdirs()
devManifest.writeText(
    srcManifest.readText()
        .replace(Regex("\\s+package=\"[^\"]+\""), "")
        // a test build can't join the system user
        .replace(Regex("\\s+android:sharedUserId=\"[^\"]+\""), "")
        .replace(Regex("<uses-sdk[^>]*/>", RegexOption.DOT_MATCHES_ALL), "")
        // test builds show crashes on screen (see CrashActivity.java)
        .replace("</application>", """
        <activity android:name=".CrashActivity" android:process=":crash"
            android:exported="false" android:theme="@android:style/Theme.Material.NoActionBar" />
    </application>""")
)

android {
    namespace = "com.android.fmradio"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.android.fmradio"
        minSdk = 31
        targetSdk = 35
        versionCode = 3
        versionName = "1.0-lightning"
    }
    buildTypes {
        getByName("debug") { applicationIdSuffix = ".dev" }
    }
    sourceSets.getByName("main") {
        java.srcDir("../src")
        res.srcDir("../res")
        manifest.srcFile(devManifest)
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.cardview:cardview:1.0.0")
}
