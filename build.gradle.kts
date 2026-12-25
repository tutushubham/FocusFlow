import com.android.build.api.dsl.CommonExtension

// AGP's built-in Kotlin is older than the factory libraries' and cannot read them, so it is raised to `kotlin`.
buildscript {
    dependencies { classpath(libs.kotlin.gradle.plugin) }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

val ktlintVersion = libs.versions.ktlint.get()

// The same for every module, so a module's own build file holds only its name and what it depends on.
fun Project.androidDefaults() =
    extensions.configure<CommonExtension>("android") {
        compileSdk = 37
        compileSdkMinor = 2
        defaultConfig.minSdk = 33
        compileOptions.sourceCompatibility = JavaVersion.VERSION_17
        compileOptions.targetCompatibility = JavaVersion.VERSION_17
        testOptions.unitTests.isIncludeAndroidResources = true
        pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") { buildFeatures.compose = true }
    }

subprojects {
    pluginManager.withPlugin("com.android.application") { androidDefaults() }
    pluginManager.withPlugin("com.android.library") { androidDefaults() }
    pluginManager.withPlugin("org.jlleitschuh.gradle.ktlint") {
        extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
            version.set(ktlintVersion)
            android.set(true)
        }
    }
}
