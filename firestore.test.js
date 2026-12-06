const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const firebaseCompat = (() => {
  try {
    const fb = require("firebase/compat/app").default;
    require("firebase/compat/firestore");
    return fb;
  } catch {
    const fb = require("/usr/local/lib/node_modules/@firebase/rules-unit-testing/node_modules/firebase/compat/app").default;
    require("/usr/local/lib/node_modules/@firebase/rules-unit-testing/node_modules/firebase/compat/firestore");
    return fb;
  }
})();

function serverTimestampFrom() {
  return firebaseCompat.firestore.FieldValue.serverTimestamp();
}

function makeValidPostPayload(now, overrides = {}) {
  return {
    postToken: "tok_9f8a7b6c5d4e",
    postAlias: "Calm Willow #8F2A",
    avatarHueIndex: 2,
    topic: "CYCLE",
    title: "Magnesium timing during luteal phase",
    body: "Sharing what helped ease evening cramps and improve sleep quality.",
    supportCount: 0,
    replyCount: 0,
    reportCount: 0,
    hiddenByModeration: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

async function seedPost(aliceDb, postId = "post_abc123", postToken = "tok_9f8a7b6c5d4e") {
  const ts = serverTimestampFrom(aliceDb);
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("community_posts").doc(postId), makeValidPostPayload(ts, { postToken }));
  batch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc(postId),
    {
      targetId: postId,
      targetType: "POST",
      postToken,
      createdAt: ts,
    }
  );
  batch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: ts }
  );
  await batch.commit();
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across backups, community posts, and reports", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").get()
  );
  await assertFails(
    unauthDb.collection("community_posts").where("hiddenByModeration", "==", false).get()
  );
  await assertFails(
    unauthDb.collection("moderation_reports").where("reporterUid", "==", ALICE_UID).get()
  );
});

test("Cross-user access is denied across profile, encrypted_backups, authored refs, blocked_tokens, and reports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      schemaVersion: 1,
      kdfSaltBase64: "c2FsdF92YWx1ZV8xMjM=",
      kdfIterations: 310000,
      keyCheckCiphertext: "Y2lwaGVydGV4dF92ZXJpZmllcg==",
      keyCheckIv: "MTIzNDU2Nzg5MDEy",
      encryptedProfileBlob: "ZW5jcnlwdGVkX3Byb2ZpbGU=",
      encryptedProfileIv: "MTIzNDU2Nzg5MDEy",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      schemaVersion: 1,
      kdfSaltBase64: "c2FsdF92YWx1ZV8xMjM=",
      kdfIterations: 600000,
      keyCheckCiphertext: "Y2lwaGVydGV4dF92ZXJpZmllcg==",
      keyCheckIv: "MTIzNDU2Nzg5MDEy",
      encryptedProfileBlob: "ZW5jcnlwdGVkX3Byb2ZpbGU=",
      encryptedProfileIv: "MTIzNDU2Nzg5MDEy",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("rec_deadbeef01")
      .set({
        recordType: "HEALTH_LOG",
        ciphertext: "ZW5jcnlwdGVkX2hlYWx0aF9sb2c=",
        iv: "MTIzNDU2Nzg5MDEy",
        salt: "c2FsdF92YWx1ZQ==",
        kdfIterations: 100000,
        clientUpdatedAtMs: Date.now() - 1000,
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("blocked_tokens")
      .doc("tok_blocked1")
      .set({ postToken: "tok_blocked1", createdAt: now })
  );

  // Bob cannot read or write any of Alice's user-scoped documents
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("rec_evil")
      .set({ recordType: "HEALTH_LOG" })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("community_authored").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("blocked_tokens").get()
  );

  // Immutable createdAt on encrypted_backups
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("rec_deadbeef01")
      .update({
        createdAt: new Date(Date.now() - 100),
        updatedAt: new Date(Date.now() - 100),
      })
  );
});

test("Community posts and replies reject authorUid and userId and isolate edits/deletes to author", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Reject authorUid on community_posts
  const authorUidBatch = aliceDb.batch();
  authorUidBatch.set(
    aliceDb.collection("community_posts").doc("post_with_uid"),
    makeValidPostPayload(now, { authorUid: ALICE_UID })
  );
  authorUidBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_with_uid"),
    { targetId: "post_with_uid", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
  );
  authorUidBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: now }
  );
  await assertFails(authorUidBatch.commit());

  // Reject userId on community_posts
  const userIdBatch = aliceDb.batch();
  userIdBatch.set(
    aliceDb.collection("community_posts").doc("post_with_userid"),
    makeValidPostPayload(now, { userId: ALICE_UID })
  );
  userIdBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_with_userid"),
    { targetId: "post_with_userid", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
  );
  userIdBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: now }
  );
  await assertFails(userIdBatch.commit());

  // Seed clean post by Alice
  await seedPost(aliceDb, "post_clean", "tok_9f8a7b6c5d4e");

  // Reject authorUid on reply creation
  const tsBob = serverTimestampFrom(bobDb);
  const badReplyBatch = bobDb.batch();
  badReplyBatch.set(
    bobDb.collection("community_posts").doc("post_clean").collection("replies").doc("rep_baduid"),
    {
      authorUid: BOB_UID,
      replyToken: "tok_bobreply123",
      replyAlias: "Gentle Sage #1024",
      body: "Helpful response",
      hiddenByModeration: false,
      createdAt: tsBob,
    }
  );
  badReplyBatch.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_authored").doc("rep_baduid"),
    { targetId: "rep_baduid", targetType: "REPLY", postId: "post_clean", postToken: "tok_bobreply123", createdAt: tsBob }
  );
  badReplyBatch.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: tsBob }
  );
  await assertFails(badReplyBatch.commit());

  // Non-author cannot edit body or delete post; author Alice can delete
  await assertFails(
    bobDb.collection("community_posts").doc("post_clean").update({
      body: "Tampered body text from non-author.",
      updatedAt: tsBob,
    })
  );
  await assertFails(bobDb.collection("community_posts").doc("post_clean").delete());
  await assertSucceeds(aliceDb.collection("community_posts").doc("post_clean").delete());
});

test("Length limits are strictly enforced across backups, posts, replies, and reports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Encrypted backup ciphertext shorter than 4 chars fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("rec_short")
      .set({
        recordType: "HEALTH_LOG",
        ciphertext: "abc",
        iv: "MTIzNDU2Nzg5MDEy",
        salt: "c2FsdF92YWx1ZQ==",
        kdfIterations: 100000,
        clientUpdatedAtMs: Date.now() - 1000,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Post title < 4 chars and > 140 chars fail
  for (const badTitle of ["Hi", "a".repeat(141)]) {
    const b = aliceDb.batch();
    b.set(aliceDb.collection("community_posts").doc("post_badlen"), makeValidPostPayload(now, { title: badTitle }));
    b.set(
      aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_badlen"),
      { targetId: "post_badlen", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
    );
    b.set(
      aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
      { lastPostAt: now }
    );
    await assertFails(b.commit());
  }

  // Post body < 10 chars and > 2000 chars fail
  for (const badBody of ["Too short", "b".repeat(2001)]) {
    const b = aliceDb.batch();
    b.set(aliceDb.collection("community_posts").doc("post_badbody"), makeValidPostPayload(now, { body: badBody }));
    b.set(
      aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_badbody"),
      { targetId: "post_badbody", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
    );
    b.set(
      aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
      { lastPostAt: now }
    );
    await assertFails(b.commit());
  }

  await seedPost(aliceDb, "post_len_host", "tok_9f8a7b6c5d4e");

  // Reply body < 2 chars and > 1000 chars fail
  for (const badReplyBody of ["x", "r".repeat(1001)]) {
    const ts = serverTimestampFrom(bobDb);
    const rb = bobDb.batch();
    rb.set(
      bobDb.collection("community_posts").doc("post_len_host").collection("replies").doc("rep_badlen"),
      {
        replyToken: "tok_bobreply123",
        replyAlias: "Gentle Sage #1024",
        body: badReplyBody,
        hiddenByModeration: false,
        createdAt: ts,
      }
    );
    rb.set(
      bobDb.collection("users").doc(BOB_UID).collection("community_authored").doc("rep_badlen"),
      { targetId: "rep_badlen", targetType: "REPLY", postId: "post_len_host", postToken: "tok_bobreply123", createdAt: ts }
    );
    rb.set(
      bobDb.collection("users").doc(BOB_UID).collection("community_meta").doc("rate_limit"),
      { lastPostAt: ts }
    );
    await assertFails(rb.commit());
  }

  // Moderation report details > 400 chars fail
  await assertFails(
    bobDb.collection("moderation_reports").doc("rep_long").set({
      reporterUid: BOB_UID,
      targetType: "POST",
      targetId: "post_len_host",
      reason: "MEDICAL_MISINFO",
      details: "d".repeat(401),
      createdAt: now,
    })
  );
});

test("Rate limits block rapid consecutive writes, missing rate_limit proofs, and rate_limit deletion", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Creating a post without atomic rate_limit doc fails
  const noRateBatch = aliceDb.batch();
  noRateBatch.set(aliceDb.collection("community_posts").doc("post_norate"), makeValidPostPayload(now));
  noRateBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_norate"),
    { targetId: "post_norate", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
  );
  await assertFails(noRateBatch.commit());

  // First post with atomic rate_limit succeeds
  await seedPost(aliceDb, "post_rate_1", "tok_rate_111111");

  // Updating rate_limit within 5 seconds (< 5s cooldown) fails
  const tsSecond = serverTimestampFrom(aliceDb);
  const tooFastBatch = aliceDb.batch();
  tooFastBatch.set(
    aliceDb.collection("community_posts").doc("post_rate_2"),
    makeValidPostPayload(tsSecond, { postToken: "tok_rate_222222" })
  );
  tooFastBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_rate_2"),
    { targetId: "post_rate_2", targetType: "POST", postToken: "tok_rate_222222", createdAt: tsSecond }
  );
  tooFastBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: tsSecond }
  );
  await assertFails(tooFastBatch.commit());

  // Deleting rate_limit to evade cooldown fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit").delete()
  );
});

test("Counter tampering and replay attacks are rejected for supportCount, reportCount, and replyCount", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Initializing a post with non-zero counters or hiddenByModeration=true fails
  const spoofCreateBatch = aliceDb.batch();
  spoofCreateBatch.set(
    aliceDb.collection("community_posts").doc("post_spoof_init"),
    makeValidPostPayload(now, { supportCount: 99 })
  );
  spoofCreateBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_spoof_init"),
    { targetId: "post_spoof_init", targetType: "POST", postToken: "tok_9f8a7b6c5d4e", createdAt: now }
  );
  spoofCreateBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: now }
  );
  await assertFails(spoofCreateBatch.commit());

  await seedPost(aliceDb, "post_counters", "tok_counters_1234");

  // Support +2 jump denied even with supports/{uid} doc
  const jumpSupportBatch = bobDb.batch();
  jumpSupportBatch.set(
    bobDb.collection("community_posts").doc("post_counters").collection("supports").doc(BOB_UID),
    { createdAt: now }
  );
  jumpSupportBatch.update(bobDb.collection("community_posts").doc("post_counters"), {
    supportCount: 2,
    updatedAt: now,
  });
  await assertFails(jumpSupportBatch.commit());

  // Valid single support (+1 with supports/{bobUid}) succeeds; replay fails
  const bobSupport = bobDb.batch();
  bobSupport.set(
    bobDb.collection("community_posts").doc("post_counters").collection("supports").doc(BOB_UID),
    { createdAt: now }
  );
  bobSupport.update(bobDb.collection("community_posts").doc("post_counters"), {
    supportCount: 1,
    updatedAt: now,
  });
  await assertSucceeds(bobSupport.commit());
  await assertFails(
    bobDb.collection("community_posts").doc("post_counters").update({
      supportCount: 2,
      updatedAt: now,
    })
  );

  // Report replay / unilateral censor (jump to 3) fails
  const bobReport = bobDb.batch();
  bobReport.set(
    bobDb.collection("community_posts").doc("post_counters").collection("reports").doc(BOB_UID),
    { createdAt: now }
  );
  bobReport.update(bobDb.collection("community_posts").doc("post_counters"), {
    reportCount: 1,
    updatedAt: now,
  });
  await assertSucceeds(bobReport.commit());

  await assertFails(
    bobDb.collection("community_posts").doc("post_counters").update({
      reportCount: 3,
      hiddenByModeration: true,
      updatedAt: now,
    })
  );

  // Standalone replyCount increment without atomic rate_limit + serverTimestamp fails
  await assertFails(
    charlieDb.collection("community_posts").doc("post_counters").update({
      replyCount: 1,
      updatedAt: now,
    })
  );

  // Legitimate atomic reply batch increments replyCount cleanly
  const tsCharlie = serverTimestampFrom(charlieDb);
  const validReplyBatch = charlieDb.batch();
  validReplyBatch.set(
    charlieDb.collection("community_posts").doc("post_counters").collection("replies").doc("rep_charlie1"),
    {
      replyToken: "tok_charlierep1",
      replyAlias: "Kind Lotus #4190",
      body: "Sending warmth and hydration reminders!",
      hiddenByModeration: false,
      createdAt: tsCharlie,
    }
  );
  validReplyBatch.set(
    charlieDb.collection("users").doc(CHARLIE_UID).collection("community_authored").doc("rep_charlie1"),
    { targetId: "rep_charlie1", targetType: "REPLY", postId: "post_counters", postToken: "tok_charlierep1", createdAt: tsCharlie }
  );
  validReplyBatch.set(
    charlieDb.collection("users").doc(CHARLIE_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: tsCharlie }
  );
  validReplyBatch.update(charlieDb.collection("community_posts").doc("post_counters"), {
    replyCount: 1,
    updatedAt: tsCharlie,
  });
  await assertSucceeds(validReplyBatch.commit());
});

test("Moderation reports are scoped to reporterUid or moderators", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const modDb = testEnv.authenticatedContext("mod_1", { moderator: true }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("moderation_reports").doc("rep_1").set({
      reporterUid: ALICE_UID,
      targetType: "POST",
      targetId: "post_abc123",
      reason: "MEDICAL_MISINFO",
      details: "Unsafe dosage advice.",
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("moderation_reports").where("reporterUid", "==", ALICE_UID).get()
  );
  await assertSucceeds(modDb.collection("moderation_reports").doc("rep_1").get());
  await assertFails(bobDb.collection("moderation_reports").doc("rep_1").get());
  await assertFails(bobDb.collection("moderation_reports").get());
});

test("supports/{uid} and reports/{uid} allow get only by owner or moderator and list only by moderator", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const modDb = testEnv.authenticatedContext("mod_admin", { moderator: true }).firestore();
  const now = new Date(Date.now() - 1000);

  await seedPost(aliceDb, "post_vis", "tok_visibility01");

  const bobSupport = bobDb.batch();
  bobSupport.set(
    bobDb.collection("community_posts").doc("post_vis").collection("supports").doc(BOB_UID),
    { createdAt: now }
  );
  bobSupport.update(bobDb.collection("community_posts").doc("post_vis"), {
    supportCount: 1,
    updatedAt: now,
  });
  await assertSucceeds(bobSupport.commit());

  const bobReport = bobDb.batch();
  bobReport.set(
    bobDb.collection("community_posts").doc("post_vis").collection("reports").doc(BOB_UID),
    { createdAt: now }
  );
  bobReport.update(bobDb.collection("community_posts").doc("post_vis"), {
    reportCount: 1,
    updatedAt: now,
  });
  await assertSucceeds(bobReport.commit());

  // Owner can get own support/report marker, but cannot list all voters/reporters
  await assertSucceeds(
    bobDb.collection("community_posts").doc("post_vis").collection("supports").doc(BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("community_posts").doc("post_vis").collection("reports").doc(BOB_UID).get()
  );
  await assertFails(
    bobDb.collection("community_posts").doc("post_vis").collection("supports").get()
  );
  await assertFails(
    bobDb.collection("community_posts").doc("post_vis").collection("reports").get()
  );

  // Other signed-in users (post author Alice or Charlie) cannot get or list Bob's support/report docs
  await assertFails(
    aliceDb.collection("community_posts").doc("post_vis").collection("supports").doc(BOB_UID).get()
  );
  await assertFails(
    charlieDb.collection("community_posts").doc("post_vis").collection("reports").doc(BOB_UID).get()
  );
  await assertFails(
    aliceDb.collection("community_posts").doc("post_vis").collection("supports").get()
  );

  // Moderators with custom claim { moderator: true } can get and list both collections
  await assertSucceeds(
    modDb.collection("community_posts").doc("post_vis").collection("supports").doc(BOB_UID).get()
  );
  await assertSucceeds(
    modDb.collection("community_posts").doc("post_vis").collection("supports").get()
  );
  await assertSucceeds(
    modDb.collection("community_posts").doc("post_vis").collection("reports").get()
  );
});

test("Exact Kotlin enums for backups, community topics, report reasons, and reply deletion with postId succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // 1. All encrypted_backups recordType enums used by ZeroKnowledgeSyncRepository
  const backupTypes = ["HEALTH_LOG", "CYCLE_RECORD", "WEARABLE_METRIC", "APPOINTMENT"];
  for (const [idx, recType] of backupTypes.entries()) {
    await assertSucceeds(
      aliceDb
        .collection("users")
        .doc(ALICE_UID)
        .collection("encrypted_backups")
        .doc(`rec_enum_${idx}`)
        .set({
          recordType: recType,
          ciphertext: "ZW5jcnlwdGVkX3BheWxvYWQ=",
          iv: "MTIzNDU2Nzg5MDEy",
          salt: "c2FsdF92YWx1ZV8xMjM=",
          kdfIterations: 310000,
          clientUpdatedAtMs: Date.now() - 1000,
          createdAt: now,
          updatedAt: now,
        })
    );
  }

  // 2. All CommunityTopic enums sent by CommunityRepository
  const topicEnums = ["CYCLE", "PREGNANCY", "NUTRITION", "WELLNESS", "POSTPARTUM"];
  await testEnv.withSecurityRulesDisabled(async () => {}); // ensure fresh rate_limit window across distinct UIDs
  for (const [idx, topic] of topicEnums.entries()) {
    const uid = `enum_user_${idx}`;
    const db = testEnv.authenticatedContext(uid).firestore();
    const ts = serverTimestampFrom(db);
    const postId = `post_topic_${idx}`;
    const postToken = `tok_enum_${idx}_12345`;
    const b = db.batch();
    b.set(db.collection("community_posts").doc(postId), makeValidPostPayload(ts, { topic, postToken }));
    b.set(
      db.collection("users").doc(uid).collection("community_authored").doc(postId),
      { targetId: postId, targetType: "POST", postToken, createdAt: ts }
    );
    b.set(db.collection("users").doc(uid).collection("community_meta").doc("rate_limit"), { lastPostAt: ts });
    await assertSucceeds(b.commit());
  }

  // 3. All ModerationReport reason enums sent by CommunityScreen
  const reasonEnums = ["MEDICAL_MISINFO", "HARASSMENT", "PII", "SPAM", "SELF_HARM"];
  for (const [idx, reason] of reasonEnums.entries()) {
    await assertSucceeds(
      bobDb.collection("moderation_reports").doc(`mod_enum_${idx}`).set({
        reporterUid: BOB_UID,
        targetType: "POST",
        targetId: "post_topic_0",
        reason,
        details: "",
        createdAt: now,
      })
    );
  }

  // 4. Reply without postId fails; reply with postId succeeds and supports account-deletion cleanup
  const tsBob = serverTimestampFrom(bobDb);
  const missingPostIdBatch = bobDb.batch();
  missingPostIdBatch.set(
    bobDb.collection("community_posts").doc("post_topic_0").collection("replies").doc("rep_nopostid"),
    {
      replyToken: "tok_nopostid1",
      replyAlias: "Calm Lotus #1111",
      body: "Missing postId should fail.",
      hiddenByModeration: false,
      createdAt: tsBob,
    }
  );
  missingPostIdBatch.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_authored").doc("rep_nopostid"),
    { targetId: "rep_nopostid", targetType: "REPLY", postToken: "tok_nopostid1", createdAt: tsBob }
  );
  missingPostIdBatch.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: tsBob }
  );
  await assertFails(missingPostIdBatch.commit());

  const validReply = bobDb.batch();
  validReply.set(
    bobDb.collection("community_posts").doc("post_topic_0").collection("replies").doc("rep_cleanup1"),
    {
      replyToken: "tok_cleanup_01",
      replyAlias: "Gentle Moss #2201",
      body: "Rest and hydration help.",
      hiddenByModeration: false,
      createdAt: tsBob,
    }
  );
  validReply.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_authored").doc("rep_cleanup1"),
    {
      targetId: "rep_cleanup1",
      targetType: "REPLY",
      postId: "post_topic_0",
      postToken: "tok_cleanup_01",
      createdAt: tsBob,
    }
  );
  validReply.set(
    bobDb.collection("users").doc(BOB_UID).collection("community_meta").doc("rate_limit"),
    { lastPostAt: tsBob }
  );
  validReply.update(bobDb.collection("community_posts").doc("post_topic_0"), {
    replyCount: 1,
    updatedAt: tsBob,
  });
  await assertSucceeds(validReply.commit());

  // Simulate deleteAllCloudUserData cleanup: delete public reply using postId, then delete private ref
  const cleanupBatch = bobDb.batch();
  cleanupBatch.delete(
    bobDb.collection("community_posts").doc("post_topic_0").collection("replies").doc("rep_cleanup1")
  );
  cleanupBatch.delete(
    bobDb.collection("users").doc(BOB_UID).collection("community_authored").doc("rep_cleanup1")
  );
  await assertSucceeds(cleanupBatch.commit());
});
