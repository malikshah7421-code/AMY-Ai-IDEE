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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validMessagePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    role: "USER",
    text: "Hey AM, check my battery",
    actionLabel: "Battery 84%",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMemoryPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    tab: "FACT",
    category: "Personal",
    title: "Car plate",
    content: "My car plate is ABC-123",
    pinned: false,
    completed: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validRoutinePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    name: "Morning Routine",
    triggerPhrase: "Good morning AM",
    stepsSummary: "Check battery, today schedule, and news brief",
    commandType: "MORNING_ROUTINE",
    targetValue: "morning",
    enabled: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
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

test("Unauthenticated users cannot read or write any AM AI collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/messages`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/memories`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/routines`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/memories`).doc("m1").set(validMemoryPayload(ALICE_UID))
  );
});

test("Owner can CRUD messages, memories, and routines", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  const msgRef = aliceDb.collection(`users/${ALICE_UID}/messages`).doc("msg_1");
  await assertSucceeds(msgRef.set(validMessagePayload(ALICE_UID)));
  await assertSucceeds(msgRef.update({ text: "Updated prompt", updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/messages`).get());
  await assertSucceeds(msgRef.delete());

  const memRef = aliceDb.collection(`users/${ALICE_UID}/memories`).doc("mem_1");
  await assertSucceeds(memRef.set(validMemoryPayload(ALICE_UID)));
  await assertSucceeds(memRef.update({ pinned: true, updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/memories`).get());
  await assertSucceeds(memRef.delete());

  const rtnRef = aliceDb.collection(`users/${ALICE_UID}/routines`).doc("rtn_1");
  await assertSucceeds(rtnRef.set(validRoutinePayload(ALICE_UID)));
  await assertSucceeds(rtnRef.update({ enabled: false, updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/routines`).get());
  await assertSucceeds(rtnRef.delete());
});

test("Rejects immutable field tampering, invalid enums, shadow fields, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const msgRef = aliceDb.collection(`users/${ALICE_UID}/messages`).doc("msg_1");
  await assertSucceeds(msgRef.set(validMessagePayload(ALICE_UID)));

  // Immutable role tamper
  await assertFails(msgRef.update({ role: "ASSISTANT", updatedAt: new Date(Date.now() - 200) }));
  // Immutable createdAt tamper
  await assertFails(msgRef.update({ createdAt: new Date(Date.now() - 200), updatedAt: new Date(Date.now() - 200) }));
  // Shadow @DocumentId field 'id'
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/memories`).doc("m2").set(validMemoryPayload(ALICE_UID, { id: "m2" }))
  );
  // Invalid tab enum
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/memories`).doc("m3").set(validMemoryPayload(ALICE_UID, { tab: "SECRET" }))
  );
  // Invalid commandType enum
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/routines`).doc("r2").set(
      validRoutinePayload(ALICE_UID, { commandType: "ROOT_SHELL" })
    )
  );
  // Future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/messages`).doc("m4").set(
      validMessagePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );
});

test("Cross-user access is strictly denied across all collections", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection(`users/${BOB_UID}/memories`).doc("bob_m").set(validMemoryPayload(BOB_UID));
    await ctx.firestore().collection(`users/${BOB_UID}/messages`).doc("bob_msg").set(validMessagePayload(BOB_UID));
    await ctx.firestore().collection(`users/${BOB_UID}/routines`).doc("bob_r").set(validRoutinePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/memories`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/memories`).doc("bob_m").update({
    pinned: true,
    updatedAt: new Date(Date.now() - 200),
  }));
  await assertFails(aliceDb.collection(`users/${BOB_UID}/messages`).doc("bob_msg").delete());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/routines`).get());
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/memories`).doc("spoof").set(validMemoryPayload(BOB_UID))
  );
});
