# FloraWell Known Limitations

This document tracks open architectural, functional, and verification gaps that remain intentionally scoped out or deferred past the current release candidate.

---

## 1. Local Data-Model Normalization (`HealthLogEntity`)

- **`symptomsCsv` (Comma-Separated String):** Daily symptoms are stored as a single CSV string column (`symptomsCsv`) in `HealthLogEntity` rather than a normalized child table (`LogSymptomEntity` with foreign-key cascade). Symptom aggregation splits on `","` and trims entries; renamed labels or commas in future custom symptom strings would split cleanly only after migrating to a normalized join table or JSON array.
- **`contractionsJson` (Serialized JSON String):** Labor contractions are persisted inside `HealthLogEntity.contractionsJson` rather than a normalized `ContractionEntity` child table. While type-safe via `kotlinx.serialization`, individual contractions cannot be SQL-indexed or queried independently without decoding the full day's JSON array.
- **`medicationTaken` (Single Boolean Flag):** `HealthLogEntity` tracks medication adherence with a single boolean (`medicationTaken`) rather than a normalized list of named medications, doses, and timestamps. Users taking multiple daily supplements or prescriptions cannot record partial completion per item.

---

## 2. Cervical Fluid Tracking

- **Educational Reference Only:** While `WellnessLibrary.kt` discusses combining cervical fluid observations with LH tests and BBT, there is currently **no structured cervical fluid picker or column** (e.g., dry, sticky, creamy, egg-white, watery) in `HealthLogEntity`, `SymptomLoggerSheet`, or `CyclePredictionEngine`. Predictions currently rely on cycle start dates and BBT 3-over-6 coverline detection.

---

## 3. 24-Hour Clock Preference UI (`use24HourClock`)

- **Stored Preference Without Settings Toggle:** `UserPreferences.use24HourClock` and `Keys.USE_24H_CLOCK` exist in `UserPreferencesStore.kt`, but **no UI switch exists in `VaultSettingsScreen`** (or Onboarding) to toggle between 12-hour and 24-hour display, and reminder/contraction time labels default to fixed formatting rather than reading `use24HourClock` consistently.

---

## 4. Server-Side AI Quota & Cost Protection

- **Client-Side Enforcement Only:** `AiUsageQuotaPolicy` (`5 insights/day` and `60s` cooldown) is enforced locally in `UserPreferencesStore` (DataStore). Clearing app storage, reinstalling the app, or switching devices resets the local counter.
- **No Server-Side Token Bucket:** Because Gemini requests run directly from the client SDK via Firebase AI Logic (protected by App Check in release builds), there is no server-side Cloud Function / API Gateway enforcing per-UID or global daily spend quotas.

---

## 5. Community Moderation & Cloud Functions

- **Feature-Flagged Off in Release:** `BuildConfig.ENABLE_COMMUNITY` defaults to `false` in `release` (`app/build.gradle.kts`).
- **No Automated Cloud Functions Deployed Yet:** While `firestore.rules` rejects raw `authorUid`/`userId` fields on public posts/replies, rate-limits writes (`>= 30s`), and supports `moderator: true` custom-claim overrides, the following server-side automations remain open before enabling community in production:
  - Assigning `moderator: true` custom claims and standing up a triage console (documented as manual Admin SDK workflow in `docs/moderation_runbook.md`).
  - Issuing rotating per-post anonymous author tokens from a backend Cloud Function rather than client-generated tokens.
  - Automated NLP/LLM moderation escalation beyond deterministic keyword/PII regex screening.

---

## 6. International Crisis Helplines Pending Verification

- All 10 non-EU/non-US launch regions added to `EmergencyContactProvider` (`JP`, `KR`, `SG`, `IN`, `BR`, `MX`, `ZA`, `AE`, `IL`, `TW`) have verified medical emergency numbers (`119`, `995`, `112`, `192`, `911`, `10177`, `998`, `101`), while direct-dial `crisisNumber` fields remain `null` and are marked with `// TODO(verify-helpline)` pending local telecom/carrier verification of national mental health short codes.

---

## 7. Hardware & On-Device Verification Gaps (Requires Real Device / Play Console)

Because this environment does not provide a physical Android device, hardware Keystore, or live Play Store installation, the following items are verified statically or under JVM/Robolectric and still require manual verification on physical hardware before public rollout:

1. **SQLCipher Native Runtime & Room PRAGMA Keying** (`net.zetetic.database.sqlcipher`) on 16 KB page-size physical devices (Android 15/16+ ARM64).
2. **Hardware-Backed Android Keystore Wrapping** (StrongBox / TEE key generation and wipe behavior on unlock/biometric lock).
3. **BiometricPrompt Hardware Prompt & Auth Flow** on real fingerprint/face sensors.
4. **Play Integrity App Check Exchange** against Firebase after enrolling the Play App Signing SHA-256 in Firebase Console.
5. **Health Connect IPC** (`READ_SLEEP`, `READ_STEPS`, `READ_HEART_RATE`, `READ_BASAL_BODY_TEMPERATURE`) against real Health Connect data sources / wearables.
6. **Notification Lock-Screen Privacy, Quick-Log Broadcasts & Glance Widget Host Rendering** on an Android launcher/system UI.
7. **Live Device-Level PDF Export & `FLAG_SECURE` Screenshot Blocking** under Android SystemUI.
