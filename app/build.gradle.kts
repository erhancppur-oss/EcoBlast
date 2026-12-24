import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: keystore.properties (git-ignored) - same upload key as the other Maximasoft apps.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
fun prop(name: String, def: String) = (findProperty(name) as String?) ?: def

// Google's official AdMob TEST ids (debug builds) and the real Eco-Blast ids (release builds;
// override with -PADMOB_*).
val testAppId = "ca-app-pub-3940256099942544~3347511713"
val testBanner = "ca-app-pub-3940256099942544/9214589741" // adaptive banner test unit
val testInterstitial = "ca-app-pub-3940256099942544/1033173712"
val testRewarded = "ca-app-pub-3940256099942544/5224354917"
val realAppId = "ca-app-pub-1210933263813150~7962368920"
val realBanner = "ca-app-pub-1210933263813150/2378869753"
val realInterstitial = "ca-app-pub-1210933263813150/1065788089"
val realRewarded = "ca-app-pub-1210933263813150/6426633819"

android {
    namespace = "com.maximasoft.ecoblast"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.maximasoft.ecoblast"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            manifestPlaceholders["admobAppId"] = testAppId
            buildConfigField("String", "AD_BANNER", "\"$testBanner\"")
            buildConfigField("String", "AD_INTERSTITIAL", "\"$testInterstitial\"")
            buildConfigField("String", "AD_REWARDED", "\"$testRewarded\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            manifestPlaceholders["admobAppId"] = prop("ADMOB_APP_ID", realAppId)
            buildConfigField("String", "AD_BANNER", "\"${prop("ADMOB_BANNER", realBanner)}\"")
            buildConfigField("String", "AD_INTERSTITIAL", "\"${prop("ADMOB_INTERSTITIAL", realInterstitial)}\"")
            buildConfigField("String", "AD_REWARDED", "\"${prop("ADMOB_REWARDED", realRewarded)}\"")
            if (keystorePropsFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        generateLocaleConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")

    implementation("com.google.android.gms:play-services-ads:24.7.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    implementation("com.android.billingclient:billing:8.0.0")
    // Newer WorkManager than the one Google Mobile Ads pulls in (avoids the R8 release crash seen in Bubblant)
    implementation("androidx.work:work-runtime-ktx:2.10.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
