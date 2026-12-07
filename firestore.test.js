const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

function makeValidProfilePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "Inho Bahia",
    email: `${uid}@example.com`,
    photoUrl: "https://example.com/avatar.jpg",
    accountType: "google",
    driveConnected: false,
    libraryFolderCreated: true,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function makeValidMediaPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "clipe_bahia.mp4",
    mediaType: "video",
    mimeType: "video/mp4",
    durationSec: 12.5,
    sizeBytes: 2048576,
    width: 720,
    height: 1280,
    fps: 30,
    favorite: false,
    trashed: false,
    projectIds: ["proj_1"],
    primaryProjectId: "proj_1",
    primaryProjectName: "Meu Projeto",
    storagePath: `usuarios/${uid}/videos/vid_1.mp4`,
    driveFileId: "drive_abc_123",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function makeValidProjectPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "Projeto Reels Bahia",
    aspectRatio: "9:16",
    durationSec: 15.0,
    trashed: false,
    projectJson: "{\"id\":\"proj_1\",\"clips\":[]}",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write profiles, media_items, or projects", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(makeValidProfilePayload(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("media_items").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("media_items").doc("vid_1")
      .set(makeValidMediaPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1")
      .set(makeValidProjectPayload(ALICE_UID))
  );
});

test("Owner can create, get, update, and delete own UserProfile, but cannot list users collection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(makeValidProfilePayload(ALICE_UID)));
  await assertSucceeds(profileRef.get());
  await assertFails(aliceDb.collection("users").get());

  await assertSucceeds(
    profileRef.update({
      driveConnected: true,
      termsVersion: "1.0.0",
      termsAcceptedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future termsAcceptedAt
  await assertFails(
    profileRef.update({
      termsAcceptedAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt or userId change
  await assertFails(
    profileRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(profileRef.delete());
});

test("Owner can create, list, partial update, and delete media_items", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("media_items").doc("vid_1");

  await assertSucceeds(ref.set(makeValidMediaPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("media_items").get());

  // Partial update: favorite, storageDownloadUrl & updatedAt
  await assertSucceeds(
    ref.update({
      favorite: true,
      storageDownloadUrl: "https://firebasestorage.googleapis.com/v0/b/test/o/vid_1.mp4",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable userId modification
  await assertFails(
    ref.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on update
  await assertFails(
    ref.update({
      favorite: false,
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId "id" key inside payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("media_items").doc("vid_2")
      .set(makeValidMediaPayload(ALICE_UID, { id: "vid_2" }))
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("media_items").doc("vid_3")
      .set(makeValidMediaPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  await assertSucceeds(ref.delete());
});

test("Owner can create, list, partial update, and delete projects", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");

  await assertSucceeds(ref.set(makeValidProjectPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("projects").get());

  await assertSucceeds(
    ref.update({
      trashed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    ref.update({
      aspectRatio: "4:3",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Cross-user access to profiles, media_items, and projects is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).set(makeValidProfilePayload(BOB_UID));
    await ctx.firestore().collection("users").doc(BOB_UID).collection("media_items").doc("bob_vid")
      .set(makeValidMediaPayload(BOB_UID));
    await ctx.firestore().collection("users").doc(BOB_UID).collection("projects").doc("bob_proj")
      .set(makeValidProjectPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({ name: "Hacker", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).delete());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("media_items").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("media_items").doc("bob_vid").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("media_items").doc("bob_vid").update({
      favorite: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("media_items").doc("bob_vid").delete());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj").get());
});
