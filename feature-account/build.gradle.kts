plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

android {
    namespace = "yorin.account"

    sqldelight {
        databases {
            // Its own file: the cloud mirror never touches the manga or media databases' migrations
            create("AccountDatabase") {
                packageName.set("yorin.account.db")
                dialect(libs.sqldelight.sqliteDialect338)
                generateAsync.set(true)
            }
        }
    }
}

dependencies {
    implementation(libs.bundles.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp.core)

    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.bundles.sqldelight)

    testImplementation(libs.bundles.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.sqldelight.sqliteDriver)
    testRuntimeOnly(libs.junit.platform.launcher)
}
