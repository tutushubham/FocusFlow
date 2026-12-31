plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.tutushubham.keeportoss"
    defaultConfig {
        applicationId = "com.tutushubham.keeportoss"
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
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
