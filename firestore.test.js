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

function validDriverPayload(uid, code = "manoj", name = "Manoj", vehicleType = "auto") {
  const ts = new Date(Date.now() - 2000);
  return {
    userId: uid,
    driverCode: code,
    name,
    vehicleType,
    phoneNote: "GJ-01 Auto",
    latitude: 23.0365,
    longitude: 72.5611,
    speedKmh: 0,
    batteryPct: 100,
    trackingActive: false,
    activeDeliveryStatus: "idle",
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user cannot read or write drivers or deliveries", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE_UID}/drivers`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/deliveries`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/drivers/manoj`).set(validDriverPayload(ALICE_UID)));
});

test("Owner can seed Manoj & Aaryan, ping GPS, assign delivery, and mark delivered", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const manojRef = aliceDb.doc(`users/${ALICE_UID}/drivers/manoj`);

  await assertSucceeds(manojRef.set(validDriverPayload(ALICE_UID, "manoj", "Manoj", "auto")));
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/drivers/aaryan`).set(
      validDriverPayload(ALICE_UID, "aaryan", "Aaryan", "two_wheeler")
    )
  );

  // List query matching Kotlin observeDrivers()
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/drivers`).get());

  // GPS location ping update
  const now = new Date(Date.now() - 1000);
  await assertSucceeds(
    manojRef.update({
      latitude: 23.0396,
      longitude: 72.566,
      speedKmh: 26.8,
      batteryPct: 84,
      trackingActive: true,
      lastPingAt: now,
      updatedAt: now,
    })
  );

  // Assign delivery batch: create delivery + update driver denormalized fields
  const delRef = aliceDb.doc(`users/${ALICE_UID}/deliveries/del_1`);
  await assertSucceeds(
    delRef.set({
      userId: ALICE_UID,
      driverId: "manoj",
      driverName: "Manoj",
      partyName: "Shree Ganesh Traders",
      area: "Navrangpura",
      challanNo: "CH-1042",
      status: "pending",
      assignedAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    manojRef.update({
      activeDeliveryId: "del_1",
      activePartyName: "Shree Ganesh Traders",
      activeArea: "Navrangpura",
      activeChallanNo: "CH-1042",
      activeDeliveryStatus: "pending",
      updatedAt: now,
    })
  );

  // Mark delivered transition (pending -> delivered)
  const doneTs = new Date(Date.now() - 500);
  await assertSucceeds(
    delRef.update({
      status: "delivered",
      deliveredAt: doneTs,
      updatedAt: doneTs,
    })
  );
  await assertSucceeds(
    manojRef.update({
      activeDeliveryStatus: "delivered",
      updatedAt: doneTs,
    })
  );

  // Terminal state lock: delivered delivery cannot be mutated again
  await assertFails(
    delRef.update({
      status: "delivered",
      deliveredAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's fleet", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${ALICE_UID}/drivers/manoj`).set(validDriverPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/drivers/manoj`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/drivers`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/drivers/manoj`).update({ batteryPct: 1, updatedAt: new Date(Date.now() - 500) }));
});

test("Validation blocks @DocumentId 'id' field, ghost fields, bad coordinates, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const base = validDriverPayload(ALICE_UID, "suresh", "Suresh", "van");

  // Reject extra 'id' field
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/drivers/suresh`).set({ ...base, id: "suresh" }));
  // Reject ghost field
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/drivers/suresh2`).set({ ...base, isAdmin: true }));
  // Reject invalid latitude
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/drivers/suresh3`).set({ ...base, latitude: 120.0 }));
  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/drivers/suresh4`).set({
      ...base,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  // Reject orphan delivery pointing to missing driver
  const ts = new Date(Date.now() - 1000);
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/deliveries/orphan_1`).set({
      userId: ALICE_UID,
      driverId: "does_not_exist",
      driverName: "Ghost",
      partyName: "Test",
      area: "CG Road",
      challanNo: "CH-1",
      status: "pending",
      assignedAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});
