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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("User backup profile and encrypted_backups enforce strict owner isolation and immutable createdAt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      schemaVersion: 1,
      kdfSaltBase64: "c2FsdF92YWx1ZV8xMjM=",
      kdfIterations: 100000,
      keyCheckCiphertext: "Y2lwaGVydGV4dF92ZXJpZmllcg==",
      keyCheckIv: "MTIzNDU2Nzg5MDEy",
      encryptedProfileBlob: "ZW5jcnlwdGVkX3Byb2ZpbGU=",
      encryptedProfileIv: "MTIzNDU2Nzg5MDEy",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").get()
  );

  // Valid encrypted backup record (omitting deletedAtMs)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("log_2026_12_03")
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

  // Partial update with tombstone deletedAtMs succeeds; mutating createdAt fails
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("log_2026_12_03")
      .update({
        ciphertext: "dG9tYnN0b25lX3BheWxvYWQ=",
        clientUpdatedAtMs: Date.now(),
        deletedAtMs: Date.now(),
        updatedAt: new Date(Date.now() - 500),
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("encrypted_backups")
      .doc("log_2026_12_03")
      .update({
        createdAt: new Date(Date.now() - 100),
        updatedAt: new Date(Date.now() - 100),
      })
  );
});

test("Community posts forbid authorUid, require atomic private authorship proof, and isolate delete to true author", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const postId = "post_abc123";
  const postToken = "tok_9f8a7b6c5d4e";

  // Direct create without atomic community_authored + rate_limit fails
  await assertFails(
    aliceDb.collection("community_posts").doc(postId).set({
      postToken,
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
    })
  );

  // Atomic WriteBatch including private ownership + rate_limit succeeds
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("community_posts").doc(postId), {
    postToken,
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
  });
  batch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc(postId),
    {
      targetId: postId,
      targetType: "POST",
      postToken,
      createdAt: now,
    }
  );
  batch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_meta").doc("rate_limit"),
    {
      lastPostAt: now,
    }
  );
  await assertSucceeds(batch.commit());

  // Reject any post attempting to embed authorUid or ghost field
  const badBatch = aliceDb.batch();
  badBatch.set(aliceDb.collection("community_posts").doc("post_bad"), {
    authorUid: ALICE_UID,
    postToken: "tok_bad12345",
    postAlias: "Calm Willow #1111",
    avatarHueIndex: 1,
    topic: "CYCLE",
    title: "Should fail",
    body: "Public document must never contain authorUid.",
    supportCount: 0,
    replyCount: 0,
    reportCount: 0,
    hiddenByModeration: false,
    createdAt: now,
    updatedAt: now,
  });
  badBatch.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("community_authored").doc("post_bad"),
    {
      targetId: "post_bad",
      targetType: "POST",
      postToken: "tok_bad12345",
      createdAt: now,
    }
  );
  await assertFails(badBatch.commit());

  // Filtered community list succeeds; unfiltered list fails
  await assertSucceeds(
    bobDb.collection("community_posts").where("hiddenByModeration", "==", false).get()
  );
  await assertFails(bobDb.collection("community_posts").get());

  // Bob can support Alice's post (+1) but cannot edit body or delete Alice's post
  await assertSucceeds(
    bobDb.collection("community_posts").doc(postId).update({
      supportCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("community_posts").doc(postId).update({
      body: "Tampered body text from non-author.",
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(bobDb.collection("community_posts").doc(postId).delete());

  // Alice (verified via private community_authored doc) can delete her own post
  await assertSucceeds(aliceDb.collection("community_posts").doc(postId).delete());
});

test("Moderation reports are scoped to reporterUid", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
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
  await assertFails(bobDb.collection("moderation_reports").doc("rep_1").get());
  await assertFails(bobDb.collection("moderation_reports").get());
});
