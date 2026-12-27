const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_123";
const BOB = "bob_456";
const CHARLIE = "charlie_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

const past = (ms = 2000) => new Date(Date.now() - ms);

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE).get());
  await assertFails(unauth.collection("checkins").where("allowedViewerUids", "array-contains", ALICE).get());
  await assertFails(unauth.collection("conversations").where("memberUids", "array-contains", ALICE).get());
  await assertFails(unauth.collection("usernames").doc("alice").get());
});

test("User profiles: owner creates, updates, isolates private PII; no blanket list", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(aliceDb.collection("usernames").doc("alice_dev").set({
    uid: ALICE,
    username: "alice_dev",
    createdAt: past(),
  }));

  await assertFails(bobDb.collection("usernames").doc("alice_dev").set({
    uid: BOB,
    username: "alice_dev",
    createdAt: past(),
  }));

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set({
    uid: ALICE,
    username: "alice_dev",
    displayName: "Alice",
    bio: "Morning coffee",
    avatarColorHex: "#FF5A3C",
    privateAccount: false,
    createdAt: past(),
    updatedAt: past(),
  }));

  // Bob can get Alice's public profile, cannot list /users broadly, cannot modify Alice
  await assertSucceeds(bobDb.collection("users").doc(ALICE).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE).update({ bio: "Hacked", updatedAt: past(500) }));

  // Future timestamp rejected
  await assertFails(aliceDb.collection("users").doc(ALICE).update({
    bio: "Future",
    updatedAt: new Date(Date.now() + 60000),
  }));

  // Private PII doc strictly owner-only
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("private").doc("settings").set({
    uid: ALICE,
    email: "alice@example.com",
    randomCheckInsEnabled: true,
    randomPerDay: 3,
    fixedIntervalEnabled: false,
    intervalMinutes: 120,
    activeStartMinutes: 540,
    activeEndMinutes: 1260,
    quietHoursEnabled: true,
    quietStartMinutes: 1320,
    quietEndMinutes: 480,
    activeDays: [1, 2, 3, 4, 5],
    customTimesMinutes: [],
    notificationSound: "gentle",
    vibrationEnabled: true,
    defaultAudience: "mutuals",
    selectedFriendUids: [],
    darkModePreference: "system",
    createdAt: past(),
    updatedAt: past(),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE).collection("private").doc("settings").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("private").get());
});

test("Follows, blocks, and friend requests enforce relationship integrity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();

  // Alice follows Bob
  await assertSucceeds(aliceDb.collection("follows").doc(`${ALICE}_${BOB}`).set({
    followerId: ALICE,
    followedId: BOB,
    participants: [ALICE, BOB],
    createdAt: past(),
  }));
  // Charlie cannot read Alice->Bob follow
  await assertFails(charlieDb.collection("follows").doc(`${ALICE}_${BOB}`).get());
  // Bob queries his follows using participants array-contains
  await assertSucceeds(bobDb.collection("follows").where("participants", "array-contains", BOB).get());
  // Unfiltered list fails
  await assertFails(charlieDb.collection("follows").get());

  // Friend request lifecycle: pending -> accepted, terminal locked
  await assertSucceeds(aliceDb.collection("friend_requests").doc(`${ALICE}_${BOB}`).set({
    fromUid: ALICE,
    toUid: BOB,
    participants: [ALICE, BOB],
    status: "pending",
    createdAt: past(),
    updatedAt: past(),
  }));
  // Alice cannot self-accept
  await assertFails(aliceDb.collection("friend_requests").doc(`${ALICE}_${BOB}`).update({
    status: "accepted",
    updatedAt: past(500),
  }));
  // Bob accepts
  await assertSucceeds(bobDb.collection("friend_requests").doc(`${ALICE}_${BOB}`).update({
    status: "accepted",
    updatedAt: past(500),
  }));
  // Cannot revert terminal state
  await assertFails(bobDb.collection("friend_requests").doc(`${ALICE}_${BOB}`).update({
    status: "declined",
    updatedAt: past(100),
  }));

  // Block prevents new follows
  await assertSucceeds(bobDb.collection("blocks").doc(`${BOB}_${CHARLIE}`).set({
    blockerId: BOB,
    blockedId: CHARLIE,
    participants: [BOB, CHARLIE],
    createdAt: past(),
  }));
  await assertFails(charlieDb.collection("follows").doc(`${CHARLIE}_${BOB}`).set({
    followerId: CHARLIE,
    followedId: BOB,
    participants: [CHARLIE, BOB],
    createdAt: past(),
  }));
});

test("Check-ins and media items enforce allowedViewerUids ACL strictly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();

  await assertSucceeds(aliceDb.collection("media_items").doc("med_1").set({
    ownerId: ALICE,
    kind: "photo",
    mimeType: "image/jpeg",
    dataBase64: "dGVzdA==",
    allowedViewerUids: [ALICE, BOB],
    createdAt: past(),
  }));

  await assertSucceeds(aliceDb.collection("checkins").doc(`${ALICE}_p1`).set({
    authorId: ALICE,
    promptId: "p1",
    status: "responded",
    emoji: "☕",
    text: "Pour-over coffee",
    mediaId: "med_1",
    audienceType: "selected",
    allowedViewerUids: [ALICE, BOB],
    createdAt: past(),
    updatedAt: past(),
  }));

  // Bob can view, Charlie cannot
  await assertSucceeds(bobDb.collection("checkins").doc(`${ALICE}_p1`).get());
  await assertSucceeds(bobDb.collection("media_items").doc("med_1").get());
  await assertFails(charlieDb.collection("checkins").doc(`${ALICE}_p1`).get());
  await assertFails(charlieDb.collection("media_items").doc("med_1").get());

  // Scoped list matches Kotlin repository query
  await assertSucceeds(bobDb.collection("checkins").where("allowedViewerUids", "array-contains", BOB).get());
  await assertFails(charlieDb.collection("checkins").get());
  await assertFails(aliceDb.collection("media_items").get());

  // Reject ghost field / @DocumentId 'id'
  await assertFails(aliceDb.collection("checkins").doc(`${ALICE}_p2`).set({
    id: `${ALICE}_p2`,
    authorId: ALICE,
    promptId: "p2",
    status: "skipped",
    audienceType: "private",
    allowedViewerUids: [ALICE],
    createdAt: past(),
    updatedAt: past(),
  }));
});

test("Conversations & messages isolate non-members and enforce group admin rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();

  await assertSucceeds(aliceDb.collection("conversations").doc("grp_1").set({
    kind: "group",
    title: "Weekend Crew",
    memberUids: [ALICE, BOB],
    adminUids: [ALICE],
    createdBy: ALICE,
    readByUids: [ALICE],
    createdAt: past(),
    updatedAt: past(),
  }));

  // Charlie cannot read or message
  await assertFails(charlieDb.collection("conversations").doc("grp_1").get());
  await assertFails(charlieDb.collection("conversations").doc("grp_1").collection("messages").doc("m_bad").set({
    conversationId: "grp_1",
    senderId: CHARLIE,
    memberUids: [ALICE, BOB],
    kind: "text",
    text: "Intrude",
    readByUids: [CHARLIE],
    createdAt: past(),
  }));

  // Bob can send a message and update lastMessage summary
  await assertSucceeds(bobDb.collection("conversations").doc("grp_1").collection("messages").doc("m_1").set({
    conversationId: "grp_1",
    senderId: BOB,
    memberUids: [ALICE, BOB],
    kind: "text",
    text: "Heading out soon!",
    readByUids: [BOB],
    createdAt: past(),
  }));
  await assertSucceeds(bobDb.collection("conversations").doc("grp_1").update({
    lastMessageText: "Heading out soon!",
    lastMessageKind: "text",
    lastMessageSenderId: BOB,
    lastMessageAt: past(500),
    readByUids: [BOB],
    updatedAt: past(500),
  }));

  // Bob (non-admin) cannot add members; Alice (admin) can
  await assertFails(bobDb.collection("conversations").doc("grp_1").update({
    memberUids: [ALICE, BOB, CHARLIE],
    updatedAt: past(300),
  }));
  await assertSucceeds(aliceDb.collection("conversations").doc("grp_1").update({
    memberUids: [ALICE, BOB, CHARLIE],
    updatedAt: past(300),
  }));

  // Scoped message list works for Bob
  await assertSucceeds(
    bobDb.collection("conversations").doc("grp_1").collection("messages")
      .where("memberUids", "array-contains", BOB).get()
  );
});

test("Reports are write-once and readable only by reporter", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(aliceDb.collection("reports").doc("rep_1").set({
    reporterId: ALICE,
    reportedUid: BOB,
    reason: "Spam",
    details: "Repeated requests",
    status: "submitted",
    createdAt: past(),
  }));
  await assertFails(bobDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").doc("rep_1").update({ status: "resolved" }));
  await assertSucceeds(aliceDb.collection("reports").where("reporterId", "==", ALICE).get());
});
