import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
        optIn.add("kotlin.time.ExperimentalTime")
        optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
        freeCompilerArgs.add("-Xreturn-value-checker=check")
    }

    android {
        namespace = "io.github.psm8.kcalibi"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }

        withHostTest {}
    }

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            implementation(libs.androidx.datastore.preferencesCore)
            implementation(libs.androidx.room.runtime)
            implementation(libs.insert.koin.core)
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.ktor.clientCore)
            implementation(libs.touchlab.kermit)
            implementation(libs.vinceglb.filekitCore)
        }

        commonTest.dependencies {
            implementation(libs.androidx.paging.common)
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
        }

        androidMain.dependencies { implementation(libs.ktor.clientOkhttp) }

        jvmMain.dependencies { implementation(libs.ktor.clientOkhttp) }
    }
}
