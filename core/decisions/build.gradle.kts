plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ktlint)
}

android { namespace = "com.tutushubham.keeportoss.core.decisions" }

dependencies {
    api(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
