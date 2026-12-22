# Architecture

## Shape
| Module | Content |
|---|---|
| `app` | Activity, navigation, Hilt wiring |
| `core:ui` | Brand colours and shapes over the factory theme |
| `feature:onboarding` | First-run pages |
| `feature:albums` | Albums screen |
| `feature:settings` | Theme and haptics |

From `android-libs` (built from source): `designsystem`, `prefs`, `disclosure` (before the photo permission). Planned: `safety` as the only removal path, and a new `media` library for albums, items, trash and delete.

## Decisions
- FocusFlow's `core:model`, `core:domain` and `core:data` are gone: they held only study-session data, and `prefs` covers the settings. A layer returns when a feature needs it.
- Hilt and Compose Navigation stay, as FocusFlow had them.
- `minSdk` 33 (owner, 2026-12-22): the media permissions exist from Android 13, and Android 12 would have needed `READ_EXTERNAL_STORAGE`.
- The app declares only `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` and `READ_MEDIA_VISUAL_USER_SELECTED` (the last tells partial access apart on Android 14+). A unit test fails on any other permission in the merged release manifest.
- Generic media code goes to `android-libs`; the deck and everything with the app's identity stays here.

## Tech stack
Versions are in `gradle/libs.versions.toml`. AGP and Kotlin must equal those of `android-libs` at the pinned commit.

## Building
Clone `android-libs`, then set its absolute path as `factoryLibs.path` in `~/.gradle/gradle.properties` or pass `-PfactoryLibs.path=<path>`. The pinned commit is `factoryLibs.commit` in `gradle.properties`.

```
./gradlew -PfactoryLibs.path=<android-libs> assembleDebug check
```

## Verification
`check` runs unit tests, Android Lint and ktlint. Device runs use the factory's `device-run` skill.
