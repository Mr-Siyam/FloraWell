# FloraWell Community Moderation & Governance Runbook

## 1. Release Gating (`ENABLE_COMMUNITY`)

- `app/build.gradle.kts` sets `buildConfigField("boolean", "ENABLE_COMMUNITY", "true")` in `defaultConfig` (for `debug`/QA builds) and explicitly overrides it to **`"false"`** inside `buildTypes.release`.
- `AiModelConfigProvider.isCommunityEnabled()` (`app/src/main/java/com/example/data/remote/WellnessAiRepository.kt`) short-circuits to `false` whenever `BuildConfig.ENABLE_COMMUNITY` is `false`.
- Community remains disabled in production release builds until dedicated human moderation staffing is active, at which point it is gated by both a signed release enabling the build flag and the Firebase Remote Config flag `feature_community_enabled`.

---

## 2. Granting & Revoking the `moderator` Custom Claim

Firestore security rules (`firestore.rules`) grant moderation queue access exclusively to Firebase Auth accounts carrying the custom claim `moderator == true`:

```text
function isModerator() {
  return isSignedIn() && request.auth.token.moderator == true;
}
```

### Prerequisite
1. Create or identify a dedicated moderator Google Workspace account UID in **Firebase Console → Authentication → Users** (never reuse personal test accounts or end-user accounts).
2. Download a scoped **Firebase Admin SDK** service account key only in a secure operator environment (never commit JSON keys into the repository or bundle them into the Android app).

### Grant `moderator: true` (Node.js Admin SDK)

```javascript
// scripts/set-moderator-claim.mjs (run in secure operator environment only)
import { initializeApp, cert } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import fs from "node:fs";

const serviceAccount = JSON.parse(fs.readFileSync(process.env.GOOGLE_APPLICATION_CREDENTIALS, "utf8"));
initializeApp({ credential: cert(serviceAccount) });

const targetUid = process.argv[2];
const grant = process.argv[3] !== "false";

if (!targetUid) {
  console.error("Usage: node set-moderator-claim.mjs <FIREBASE_UID> [true|false]");
  process.exit(1);
}

await getAuth().setCustomUserClaims(targetUid, grant ? { moderator: true } : {});
// Force immediate token refresh on next authenticated session:
await getAuth().revokeRefreshTokens(targetUid);
console.log(`Updated moderator=${grant} and revoked old refresh tokens for ${targetUid}`);
```

### Verify & Refresh Token on Client
- The moderator must sign out and sign back in (or call `FirebaseAuth.getInstance().currentUser.getIdToken(true)`) so the new JWT contains `"moderator": true`.
- Verify claims via Admin SDK:
  ```javascript
  const user = await getAuth().getUser(targetUid);
  console.log(user.customClaims); // { moderator: true }
  ```

### Revoking Moderator Access
Run `node set-moderator-claim.mjs <FIREBASE_UID> false` (which clears `customClaims` and revokes refresh tokens immediately).

---

## 3. Automated Protections in Place

1. **Client Pre-Publish Safety Screening (`DeterministicRedFlagEngine.scanCommunityText`)**:
   - Blocks posts/replies matching self-harm/crisis terms, displays localized crisis helpline prompt with `ACTION_DIAL` (and never displays US-only 988 outside US).
   - Rejects email addresses and phone numbers (`PII`) and banned harassment/medical-danger terms.
2. **Per-Post Unlinkable Pseudonymity**:
   - `community_posts` and `replies` contain only a freshly generated single-use `postToken` / `replyToken` and botanical alias (`Calm Willow #A4F2`). No `authorUid` or `userId` is ever permitted on public documents (`firestore.rules` explicitly rejects `authorUid` / `userId`).
   - Ownership is tracked privately in `/users/{uid}/community_authored/{targetId}`.
3. **Community Rate Limiting & Length Validation**:
   - Enforced in `firestore.rules` (`5` seconds cooldown between creates via `users/{uid}/community_meta/rate_limit`, post title `4..140` chars, body `10..2000` chars, reply `2..1000` chars).
4. **Threshold Auto-Hide (`reportCount >= 3`)**:
   - Reporting a post atomically writes `/moderation_reports/{reportId}`, `/community_posts/{postId}/reports/{uid}` (1 report per UID), increments `reportCount`, and sets `hiddenByModeration = true` when `reportCount >= 3`.
   - The reporting user also immediately blocks `postToken` locally in `/users/{uid}/blocked_tokens/{tokenId}`.

---

## 4. Reviewing `moderation_reports` & Triage SLA

### Report Schema (`/moderation_reports/{reportId}`)
| Field | Values / Format | Description |
| :--- | :--- | :--- |
| `targetType` | `"POST"` or `"REPLY"` | Content type reported |
| `targetId` | Document ID (`post_...` / `rep_...`) | ID of the reported post or reply |
| `reason` | `"SELF_HARM"`, `"MEDICAL_MISINFO"`, `"PII"`, `"HARASSMENT"`, `"SPAM"` | Category selected by reporter |
| `details` | String (`<= 400` chars) | Optional context submitted by reporter |
| `reporterUid` | Auth UID | Protected: readable only by moderators and the reporter |
| `createdAt` | Server timestamp | Time filed |

### Triage Queue & SLAs

| Priority | Reason Code | Review SLA | Required Action |
| :--- | :--- | :--- | :--- |
| **P0 (Critical)** | `SELF_HARM` | **< 1 hour** | Verify if already hidden; confirm `hiddenByModeration = true` immediately so distressing content does not remain visible. Do not attempt to identify or contact the user from health data (health vaults are end-to-end encrypted). |
| **P1 (High)** | `MEDICAL_MISINFO`, `PII` | **< 4 hours** | Hide or delete any post offering dangerous medical advice (e.g., unsafe remedies, discouraging urgent obstetric care) or containing phone numbers, emails, addresses, or photos/links revealing identity. |
| **P2 (Standard)** | `HARASSMENT`, `SPAM` | **< 24 hours** | Delete abusive, bullying, or commercial/spam threads; restore false-positive reports cleanly. |

### Review & Resolution Workflow (Moderator Operator Console / Admin SDK)

1. **Fetch Open Reports**:
   Query `/moderation_reports` ordered by `createdAt desc` (allowed only when signed in with `moderator == true`, or via Firebase Admin SDK).
2. **Inspect Target Content**:
   Read `/community_posts/{targetId}` (or reply path) by Admin SDK (note: public client queries filter `hiddenByModeration == false`; Admin SDK reads hidden documents directly).
3. **Decide Disposition**:
   - **Confirmed Violation**:
     - If urgent/harmful: delete `/community_posts/{targetId}` (and subcollections `replies`, `supports`, `reports`) via Admin SDK recursive delete, or ensure `hiddenByModeration: true`.
     - Note the `targetId` and disposition in your internal audit log (store only `reportId`, `targetId`, `reason`, timestamp, and action taken — never export `reporterUid` to third parties).
   - **False Positive / Safe Content**:
     - If auto-hidden at `reportCount >= 3` by coordinated or mistaken reports, update `/community_posts/{targetId}` via Admin SDK: set `hiddenByModeration: false` (and adjust `reportCount` if resetting abrigaded flag) after verifying content complies with Community Guidelines.
4. **Emergency Kill Switch**:
   - If spam or harmful content spikes unexpectedly, toggle Remote Config `feature_community_enabled = false` immediately (takes effect on clients without requiring an app update; release builds already hard-disable Community via `BuildConfig.ENABLE_COMMUNITY = false` until explicitly ready).
