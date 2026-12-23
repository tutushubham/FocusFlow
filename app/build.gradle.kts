plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.tutushubham.keeportoss"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.tutushubham.keeportoss"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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
    buildFeatures { compose = true }
}

// The permission guard test reads each variant's manifest as merged, so a library cannot add a permission unseen.
abstract class MergedManifest : CommandLineArgumentProvider {
    @get:Input
    abstract val variant: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val file: RegularFileProperty

    override fun asArguments() = listOf("-DmergedManifest.${variant.get()}=${file.get().asFile.absolutePath}")
}

androidComponents {
    onVariants { built ->
        val manifest = built.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        tasks.withType<Test>().configureEach {
            jvmArgumentProviders.add(
                objects.newInstance<MergedManifest>().apply {
                    variant.set(built.name)
                    file.set(manifest)
                },
            )
        }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:albums"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:deck"))
    implementation(project(":feature:review"))
    implementation(project(":core:decisions"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.factory.media)
    implementation(libs.factory.safety)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}
