plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pickupstone.ziweistone"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pickupstone.ziweistone"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // 去廣告方案（Google Play 結帳）
    implementation("com.android.billingclient:billing:8.0.0")
    // 看廣告解鎖（AdMob 獎勵廣告，只請求非個人化廣告）
    implementation("com.google.android.gms:play-services-ads:24.5.0")
}
