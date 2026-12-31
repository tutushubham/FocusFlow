# Release checklist

## Only the owner can do these
1. Create a Play developer account (25 USD once, identity verification). A personal account made after 2023-11-13 must run a closed test with at least 12 testers for 14 days in a row before it can apply for production.
2. Choose the name. "Keep or Toss" is a working title; search Play and trademarks before using it.
3. Give a contact email for the listing. The developer name on Play must match the one in the privacy policy (`tutushubham`), or the policy is changed to match.
4. Create the upload key and keep it and its password backed up outside the repository (card "upload key and signed app bundle"). Accept Play App Signing.
   One way, outside the repository; it asks for the password: `keytool -genkeypair -v -keystore keep-or-toss-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000`
5. Decide on ads before launch or later.
6. Decide whether the repository gets an open-source licence.

## Each release
- [ ] `versionCode` raised, `versionName` set, release notes written
- [ ] `ci/run.ps1` passed on the commit
- [ ] `./gradlew bundleRelease`, signed with the upload key
- [ ] The release build tried on a phone: access, deck, video, review, trash, restore
- [ ] Screenshots in `graphics/screenshots/` still match the app
- [ ] Privacy policy, console answers and [licences](../third-party-licenses.md) still true
- [ ] Pre-launch report in the console has no crashes

## Platform deadlines
Targets API 36, which Play requires of new apps and updates since 2026-08-31. API 37 is announced for August 2027 ([Android Developers Blog](https://developer.android.com/blog/posts/google-play-adaptive-quality-standards)); it also stops apps locking orientation or size on large screens, which this app does not do.

## Open phone checks
Swipe feel and sharpness with real camera photos, a large library, video with music playing, TalkBack, vibration, a right-to-left language, an SD card, and refusing the permission for good.
