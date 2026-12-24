const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const EVE_UID = "eve_uid_003";
const ALICE_ID = "DG-ABCD-EFGH-JKMN-PQRS";
const BOB_ID = "DG-2345-6789-WXYZ-ABCD";
const CONV_ID = `${ALICE_UID}_${BOB_UID}`;

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function nowPast() {
  return new Date(Date.now() - 1000);
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("baatchit_ids").doc(ALICE_ID).get());
  await assertFails(db.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
});

test("User profiles are strictly isolated to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      baatChitId: ALICE_ID,
      displayName: "Alice",
      publicKeySpki: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest",
      keyFingerprint: "ABCD1234",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner can read and update displayName
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Updated",
      updatedAt: nowPast(),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hijack", updatedAt: nowPast() }));

  // Unexpected field / ghost field denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: nowPast(),
    })
  );
});

test("BaatChit ID directory allows exact lookup but blocks listing and hijacking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("baatchit_ids").doc(ALICE_ID).set({
      uid: ALICE_UID,
      baatChitId: ALICE_ID,
      displayName: "Alice",
      publicKeySpki: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest",
      keyFingerprint: "ABCD1234",
      updatedAt: nowPast(),
    })
  );

  // Exact lookup by signed-in peer succeeds
  await assertSucceeds(bobDb.collection("baatchit_ids").doc(ALICE_ID).get());
  // Listing entire directory is blocked (anti-scraping)
  await assertFails(bobDb.collection("baatchit_ids").get());
  // Hijacking another user's directory entry is blocked
  await assertFails(
    bobDb.collection("baatchit_ids").doc(ALICE_ID).update({
      displayName: "Spoofed",
      updatedAt: nowPast(),
    })
  );
});

test("Conversations enforce valid retention period (15/30/45/60) and member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = nowPast();

  // Valid 30-day retention conversation
  await assertSucceeds(
    aliceDb.collection("conversations").doc(CONV_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      retentionDays: 30,
      retentionUpdatedByUid: ALICE_UID,
      retentionUpdatedByName: "Alice",
      retentionUpdatedAt: ts,
      lastMessagePreview: "Conversation started",
      lastMessageType: "SYSTEM",
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can query conversations containing his UID and update retention to 15 days
  await assertSucceeds(
    bobDb.collection("conversations").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONV_ID).update({
      retentionDays: 15,
      retentionUpdatedByUid: BOB_UID,
      retentionUpdatedByName: "Bob",
      retentionUpdatedAt: nowPast(),
      updatedAt: nowPast(),
    })
  );

  // Invalid retention value (e.g. 7 days or 99 days) rejected
  await assertFails(
    bobDb.collection("conversations").doc(CONV_ID).update({
      retentionDays: 7,
      retentionUpdatedAt: nowPast(),
      updatedAt: nowPast(),
    })
  );

  // Eve (non-member) denied get, list, and update
  await assertFails(eveDb.collection("conversations").doc(CONV_ID).get());
  await assertFails(eveDb.collection("conversations").get());
  await assertFails(
    eveDb.collection("conversations").doc(CONV_ID).update({
      retentionDays: 60,
      updatedAt: nowPast(),
    })
  );
});

test("Messages enforce sender integrity, individual expiry timestamps, and member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = nowPast();
  const sentAtMs = Date.now() - 1000;
  const expiresAtMs = sentAtMs + 30 * 86400000;

  await assertSucceeds(
    aliceDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      recipientUid: BOB_UID,
      type: "TEXT",
      encryptedBody: "YWJjZGVm",
      bodyIv: "MTIzNDU2Nzg5MDEy",
      encrypted: true,
      retentionDays: 30,
      sentAtMs,
      expiresAtMs,
      status: "SENT",
      edited: false,
      deletedForAll: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Recipient Bob can list messages scoped by memberUids and mark READ
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONV_ID).collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1").update({
      status: "READ",
      updatedAt: nowPast(),
    })
  );

  // Bob cannot edit Alice's message content
  await assertFails(
    bobDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1").update({
      encryptedBody: "dGFtcGVyZWQ=",
      edited: true,
      updatedAt: nowPast(),
    })
  );

  // Eve cannot read or spoof a message
  await assertFails(
    eveDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    eveDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_2").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      recipientUid: BOB_UID,
      type: "TEXT",
      encryptedBody: "c3Bvb2Y=",
      bodyIv: "MTIzNDU2Nzg5MDEy",
      encrypted: true,
      retentionDays: 30,
      sentAtMs,
      expiresAtMs,
      status: "SENT",
      edited: false,
      deletedForAll: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can delete expired messages in his conversation
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1").delete()
  );
});

test("Profile customization, self-chat, INTERACTION messages, and multi-participant reactions are allowed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowPast();
  const sentAtMs = Date.now() - 1000;
  const expiresAtMs = sentAtMs + 60 * 86400000;

  // Profile customization fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      baatChitId: ALICE_ID,
      displayName: "Alice",
      publicKeySpki: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest",
      keyFingerprint: "ABCD1234",
      mood: "open_to_chat",
      ringStyle: "aurora",
      avatarPreset: "prism",
      bio: "Encrypted notes & chats",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Self-chat (single-member conversation)
  const selfConvId = `self_${ALICE_UID}`;
  await assertSucceeds(
    aliceDb.collection("conversations").doc(selfConvId).set({
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Notes to Self" },
      memberPublicKeys: { [ALICE_UID]: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest" },
      retentionDays: 60,
      retentionUpdatedByUid: ALICE_UID,
      retentionUpdatedByName: "Alice",
      retentionUpdatedAt: ts,
      lastMessagePreview: "Private notes ready",
      lastMessageType: "SYSTEM",
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Bob cannot read Alice's self-chat
  await assertFails(bobDb.collection("conversations").doc(selfConvId).get());

  // INTERACTION message + multi-participant reactions
  await assertSucceeds(
    aliceDb.collection("conversations").doc(CONV_ID).collection("messages").doc("int_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      recipientUid: BOB_UID,
      type: "INTERACTION",
      encryptedBody: "aGlnaF9maXZl",
      bodyIv: "MTIzNDU2Nzg5MDEy",
      encrypted: true,
      retentionDays: 60,
      sentAtMs,
      expiresAtMs,
      status: "SENT",
      reactions: { "🙌": [ALICE_UID] },
      edited: false,
      deletedForAll: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Bob can add his own emoji reaction
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONV_ID).collection("messages").doc("int_1").update({
      reactions: { "🙌": [ALICE_UID], "🔥": [BOB_UID] },
      updatedAt: nowPast(),
    })
  );
});

