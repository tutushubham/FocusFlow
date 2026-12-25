plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
}

android { namespace = "com.tutushubham.keeportoss.core.ui" }

dependencies {
    api(libs.factory.designsystem)
    api(libs.factory.prefs)
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.material3)
}
