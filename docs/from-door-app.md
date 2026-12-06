# Copy the setup from Yidy's KSH Door app

The KSH Door app (`~/kshterm/apps/android/door/`, **read-only for you**) is already a native Kotlin + Compose app on
Google Play. Reuse its setup instead of inventing new ones.

- **JDK**: `JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew ...`.
- **Gradle / AGP**: copy its versions from `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts` and
  `gradle/wrapper/gradle-wrapper.properties` (Gradle 9.9.3, compileSdk 37.2, targetSdk 36, Java 17 target).
  Those versions are known to build on this machine.
- **Package name**: use `dev.yidy.mikva` (the door app is `dev.yidy.kshdoor`).
- **Signing**: Play App Signing with a separate **upload key** for this app. Do NOT reuse the door app's key.
  - Make one: `keytool -genkeypair -keystore keys/upload.jks -alias upload ...`.
  - `keys/*.jks` and `.env` are git-ignored.
  - The password goes in `~/Git/MikvaAndroid/.env` as `MIKVA_UPLOAD_STORE_PASS`.
  - Wire it the way the door app's `app/build.gradle.kts` does: the `upload` signing config is used only with
    `-Pplay`; plain builds stay on the debug key.
  - Add to STATUS.md: "copy keys/upload.jks and the password to the offsite backup and Proton Pass".
- **Play Console**: Yidy's developer account already exists (the same one as KSH Door).
  - The door app publishes to internal testing with `tools/play.py`, which drives a signed-in Play Console tab
    over CDP (Brave on :9222).
  - Copy the tool and change TRACK to the new app's URL once Yidy has created the app in the Console. Creating
    the app entry is Yidy's step: list it in STATUS.md.
  - Build: `-Pplay bundleRelease`. Bump versionCode and versionName for every upload.
- **Store assets**: the door app's `store/` has a 512 icon, a 1024x500 feature graphic and screenshots. Make the
  same set for Mikva.
- **Firebase / google-services**: not needed. Mikva has no push.

Ship order: internal testing first (Yidy's own phone, `full` and `kosher`), then closed testing with a few
kosher-phone users.
