import buildlogic.TimestampedApkCopyTask
import buildlogic.WebDistTask
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.VariantOutputConfiguration.OutputType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}
dependencies {
    implementation(projects.shared)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okio)

    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.windowSizeClass)
    implementation(libs.androidx.compose.material.iconsExtended)
    implementation(libs.androidx.lifecycle.viewmodelCompose.android)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.graphics.path)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp.urlconnection)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.kyant.backdrop)
    implementation(libs.kyant.capsule)
    implementation(libs.jsoup)
    implementation(libs.material.kolor)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)

    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.testRunner)
}

android {
    namespace = "com.nekolaska.calabiyau"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 2 }
    }
    buildFeatures { buildConfig = true }
    androidResources {
        // Keep dependency translations aligned with locales_config.xml, including legacy zh-CN.
        localeFilters += listOf("en", "b+zh+Hans", "zh-rCN")
    }
    sourceSets.getByName("main").assets.directories.apply {
        add("../downloadPage/public/data/weapons")
        add("../downloadPage/src/i18n/data")
    }

    defaultConfig {
        applicationId = "com.nekolaska.calabiyau"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 79
        versionName = "2.6.0"
    }

    val localProps = Properties()
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { localProps.load(it) }
    }
    val keystoreFile = localProps.getProperty("KEYSTORE_FILE")

    if (keystoreFile != null && file(keystoreFile).exists()) {
        signingConfigs {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = localProps.getProperty("KEYSTORE_PASSWORD")
                keyAlias = localProps.getProperty("KEY_ALIAS")
                keyPassword = localProps.getProperty("KEY_PASSWORD")
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            pickFirsts += "META-INF/*"
            pickFirsts += "META-INF/versions/**"
        }
    }

    buildTypes {
        getByName("debug") {
            val community = providers.gradleProperty("communityPreview").orNull == "true"
            buildConfigField("boolean", "COMMUNITY_PREVIEW", community.toString())
        }
        getByName("release") {
            buildConfigField("boolean", "COMMUNITY_PREVIEW", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-android.pro"
            )
            if (keystoreFile != null && file(keystoreFile).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
    }
}

val publishWebRelease = tasks.register<WebDistTask>("publishWebRelease") {
    repositoryDirectory.set(layout.settingsDirectory)
    r2Bucket.set("calabiyau-releases")
}

androidComponents {
    onVariants(selector().withName("release")) { variant ->
        val output = variant.outputs.singleOrNull()
        val signing = android.buildTypes.getByName("release").signingConfig
        val keystore = signing?.storeFile
        val keyAlias = signing?.keyAlias
        val configurationError = when {
            signing == null || keystore?.isFile != true || signing.storePassword == null ||
                keyAlias.isNullOrBlank() || signing.keyPassword == null ->
                "webDist requires a release keystore, alias and passwords configured in local.properties"
            output?.outputType != OutputType.SINGLE -> "webDist requires one unfiltered release APK"
            else -> null
        }
        if (configurationError != null) {
            // Omit the APK dependency so this fails before running the release build.
            publishWebRelease.configure { releaseConfigurationError.set(configurationError) }
            return@onVariants
        }

        val releaseOutput = checkNotNull(output)
        val apkDirectory = variant.artifacts.get(SingleArtifact.APK)
        val buildToolsVersion = android.buildToolsVersion
        val buildTools = sdkComponents.sdkDirectory.map { it.dir("build-tools/$buildToolsVersion") }
        val variantName = variant.name
        val applicationId = variant.applicationId
        publishWebRelease.configure {
            apkOutputDirectory.set(apkDirectory)
            releaseVariantName.set(variantName)
            releaseApplicationId.set(applicationId)
            releaseVersionName.set(releaseOutput.versionName)
            releaseVersionCode.set(releaseOutput.versionCode)
            buildToolsDirectory.set(buildTools)
            releaseKeystoreFile.fileValue(keystore)
            releaseKeyAlias.set(keyAlias)
        }
    }
}

val releaseVersionName = android.defaultConfig.versionName.orEmpty()

tasks.register<TimestampedApkCopyTask>("copyReleaseApkWithTimestamp") {
    group = "build"
    description = "Copies release APK with a fresh timestamped file name."
    dependsOn("assembleRelease")

    releaseApkDirectory.set(layout.buildDirectory.dir("outputs/apk/release"))
    outputDirectory.set(layout.buildDirectory.dir("outputs/apk/timestampedRelease"))
    versionName.set(releaseVersionName)
}
