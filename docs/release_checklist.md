# FloraWell Release Checklist (Android App Bundle & Play Integrity)

This checklist covers building a signed release Android App Bundle (`.aab`), Play App Signing setup, Firebase Play Integrity registration, and pre-submission verification.

---

## 1. Upload Keystore Setup (Zero Secrets in Git)

1. Generate a dedicated **upload** key outside the repository directory (never commit `*.jks`, `*.keystore`, or `keystore.properties` — all are excluded in `.gitignore`):

```bash
keytool -genkeypair -v \
  -keystore ~/florawell-upload.jks \
  -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

2. Create your local untracked `keystore.properties` from `keystore.properties.example`:

```bash
cp keystore.properties.example keystore.properties
```

Edit `keystore.properties` with the real path (`KEYSTORE_PATH` / `storeFile`) and passwords.

> **Important signing constraint in this workspace:**
> `app/build.gradle.kts` preserves the AI Studio `signingConfigs.release` contract, reading `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` from the environment with `keyAlias = "upload"`.
> If you move to a standalone repository or CI runner that reads `keystore.properties` directly in Kotlin DSL, load `keystore.properties` into `signingConfigs.release` instead of checking credentials into source control.

3. Export credentials from your local untracked `keystore.properties` before building:

```bash
set -a
source keystore.properties
set +a
```

---

## 2. Build & Verify the Release App Bundle (`bundleRelease`)

1. Run pre-release verification gates:

```bash
gradle :app:testDebugUnitTest
firebase emulators:exec --only firestore "node --test firestore.test.js"
```

2. Confirm release build configuration before packaging:
   - `BuildConfig.ENABLE_COMMUNITY` is `false` in `release` (verified in `app/build.gradle.kts`).
   - `isDebuggable = false`, `isMinifyEnabled = true`, `isShrinkResources = true`.
   - App Check uses `PlayIntegrityAppCheckProviderFactory` in non-debug builds (`FloraApplication.kt`).

3. Build the signed Android App Bundle:

```bash
gradle :app:bundleRelease
```

4. Output artifact location:
   - `app/build/outputs/bundle/release/app-release.aab`

5. Verify the AAB signature and inspect contents:

```bash
jarsigner -verify -verbose -certs app/build/outputs/bundle/release/app-release.aab
```

6. Run the **16 KB page-size alignment check** on the release APK/AAB native libraries (see `zipalign -c -P 16 -v 4` and ELF `PT_LOAD` `p_align >= 16384` verification).

---

## 3. Google Play App Signing & Play Integrity Registration

1. **Enroll in Play App Signing** in Google Play Console:
   - Upload `app/build/outputs/bundle/release/app-release.aab` to an internal testing track.
   - Let Google Play generate/manage the **App Signing Key** while your local `upload` key signs future bundle uploads.
2. **Copy the Play App Signing SHA-256 fingerprint**:
   - Go to **Google Play Console -> Test and release -> Setup -> App signing**.
   - Copy the **App signing key certificate SHA-256** (and optionally the upload key SHA-256 for internal/local testing).
3. **Register SHA-256 in Firebase Console**:
   - Open **Firebase Console -> Project Settings -> Your apps -> Android app (`com.aistudio.florawell.kxrmqz`)**.
   - Add the **Play App Signing SHA-256** fingerprint under *SHA certificate fingerprints*.
   - Download an updated `app/google-services.json` if Firebase requires refresh, or keep Firebase Project configuration synced.
4. **Enable Play Integrity in Firebase App Check**:
   - Go to **Firebase Console -> App Check -> Apps -> `com.aistudio.florawell.kxrmqz`**.
   - Select **Play Integrity**, confirm the linked Play Cloud Project / SHA-256 matches the Play App Signing key, and set reasonable token TTL.
   - Verify App Check enforcement only after internal-track Play Integrity tokens succeed on a real Play-installed device.

---

## 4. Backend & Moderation Readiness

1. Deploy production Firestore rules before opening any account/sync/community flows:

```bash
firebase deploy --only firestore:rules
```

2. Keep `ENABLE_COMMUNITY = false` in `release` until:
   - At least one human moderator has the `moderator: true` custom claim configured per `docs/moderation_runbook.md`.
   - Remote moderation triage and escalation SLA procedures are active.
3. Verify zero sensitive logs (`Log.d`/`Log.v` stripped in R8 via `proguard-rules.pro` and no PII/health payloads logged in code).
