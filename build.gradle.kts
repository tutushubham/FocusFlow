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

subprojects {
    plugins.withType<com.android.build.gradle.api.AndroidBasePlugin> {
        extensions.configure<com.android.build.api.dsl.CommonExtension> {
            compileSdk { version = release(37) { minorApiLevel = 2 } }
            defaultConfig.minSdk = 33
            compileOptions.sourceCompatibility = JavaVersion.VERSION_17
            compileOptions.targetCompatibility = JavaVersion.VERSION_17
            testOptions.unitTests.isIncludeAndroidResources = true
            // Every module but core:decisions draws something.
            pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") { buildFeatures.compose = true }
        }
    }
    pluginManager.withPlugin("org.jlleitschuh.gradle.ktlint") {
        extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
            version.set(ktlintVersion)
            android.set(true)
        }
    }
}
