# Third-party licences

The released app contains these open-source libraries, under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) except where noted. The licence texts are also in the app, under About.

| Libraries | Owner |
|---|---|
| AndroidX (activity, core, lifecycle, navigation, DataStore, window and others), Jetpack Compose, Material 3 | The Android Open Source Project |
| Kotlin standard library, kotlinx.coroutines | JetBrains and contributors |
| Dagger and Hilt | The Dagger Authors |
| Guava annotations and `listenablefuture`, FindBugs `jsr305` annotations | Google and contributors |
| Okio | Square |
| Protocol Buffers, as repackaged by AndroidX DataStore ([BSD 3-Clause](https://github.com/protocolbuffers/protobuf/blob/main/LICENSE)) | Google |
| JSpecify annotations, `javax.inject`, `jakarta.inject` | Their authors |

The list follows `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`; check it when a dependency is added.

## This repository
There is no licence file, so all rights to the app's own code are reserved by the author.
