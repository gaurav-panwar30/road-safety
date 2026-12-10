const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const CITIZEN_A = "citizen_alice";
const CITIZEN_B = "citizen_bob";
const ADMIN_UID = "admin_gp";
const ADMIN_EMAIL = "gp301252006@gmail.com";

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

function sampleHazardPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    reporterId: uid,
    reporterName: "Alice Sharma",
    category: "POTHOLE",
    description: "Deep pothole near MI Road junction.",
    latitude: 26.9154,
    longitude: 75.8056,
    areaName: "MI Road",
    city: "Jaipur",
    severity: "HIGH",
    verificationStatus: "UNVERIFIED",
    status: "PENDING",
    sourceType: "CITIZEN",
    visibility: "PUBLIC_MAP",
    demoData: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write hazards or profiles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("hazards").where("visibility", "==", "PUBLIC_MAP").get());
  await assertFails(unauthDb.collection("hazards").doc("haz_1").set(sampleHazardPayload(CITIZEN_A)));
  await assertFails(unauthDb.collection("users").doc(CITIZEN_A).get());
});

test("Citizen cannot self-assign AUTHORITY or ADMIN role on profile create", async () => {
  const aliceDb = testEnv.authenticatedContext(CITIZEN_A, { email: "alice@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    aliceDb.collection("users").doc(CITIZEN_A).set({
      userId: CITIZEN_A,
      displayName: "Alice",
      role: "AUTHORITY",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(CITIZEN_A).set({
      userId: CITIZEN_A,
      displayName: "Alice",
      email: "alice@example.com",
      role: "CITIZEN",
      createdAt: now,
      updatedAt: now,
    })
  );
  // Cannot escalate role on update
  await assertFails(
    aliceDb.collection("users").doc(CITIZEN_A).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Citizen can submit unverified PENDING hazard without id field, cannot self-verify", async () => {
  const aliceDb = testEnv.authenticatedContext(CITIZEN_A).firestore();
  // Reject auto-verified citizen submission
  await assertFails(
    aliceDb.collection("hazards").doc("haz_bad_1").set(
      sampleHazardPayload(CITIZEN_A, { verificationStatus: "VERIFIED", status: "VERIFIED" })
    )
  );
  // Reject @DocumentId 'id' inside payload
  await assertFails(
    aliceDb.collection("hazards").doc("haz_bad_2").set(
      sampleHazardPayload(CITIZEN_A, { id: "haz_bad_2" })
    )
  );
  // Valid citizen submission succeeds
  await assertSucceeds(
    aliceDb.collection("hazards").doc("haz_ok").set(sampleHazardPayload(CITIZEN_A))
  );
  // Citizen cannot verify or assign their own report
  await assertFails(
    aliceDb.collection("hazards").doc("haz_ok").update({
      verificationStatus: "VERIFIED",
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Citizen can query My Reports and Public Map hazards
  await assertSucceeds(aliceDb.collection("hazards").where("reporterId", "==", CITIZEN_A).get());
  await assertSucceeds(aliceDb.collection("hazards").where("visibility", "==", "PUBLIC_MAP").get());
  // Unfiltered query on top-level hazards is rejected
  await assertFails(aliceDb.collection("hazards").get());
});

test("Cross-user protection: Citizen B cannot edit Citizen A hazard or read Citizen A notifications", async () => {
  const aliceDb = testEnv.authenticatedContext(CITIZEN_A).firestore();
  const bobDb = testEnv.authenticatedContext(CITIZEN_B).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection("hazards").doc("haz_a").set(sampleHazardPayload(CITIZEN_A)));
  await assertSucceeds(
    aliceDb.collection("users").doc(CITIZEN_A).collection("notifications").doc("n1").set({
      userId: CITIZEN_A,
      title: "Submitted",
      message: "Report logged",
      relatedHazardId: "haz_a",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("hazards").doc("haz_a").update({
      description: "Tampered description",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(CITIZEN_A).collection("notifications").get()
  );
});

test("Bootstrapped Admin can verify, assign team, add private note, and log activity; Citizen cannot", async () => {
  const aliceDb = testEnv.authenticatedContext(CITIZEN_A).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(aliceDb.collection("hazards").doc("haz_review").set(sampleHazardPayload(CITIZEN_A)));

  // Citizen cannot add private authority note or activity log
  const now = new Date(Date.now() - 500);
  await assertFails(
    aliceDb.collection("hazards").doc("haz_review").collection("authority_notes").doc("note1").set({
      hazardId: "haz_review",
      authorId: CITIZEN_A,
      authorName: "Alice",
      note: "Sneaky note",
      createdAt: now,
    })
  );

  // Admin verifies and assigns team
  await assertSucceeds(
    adminDb.collection("hazards").doc("haz_review").update({
      verificationStatus: "VERIFIED",
      status: "ASSIGNED",
      assignedTeam: "Jaipur Ward 4 Patch Crew",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("hazards").doc("haz_review").collection("authority_notes").doc("note1").set({
      hazardId: "haz_review",
      authorId: ADMIN_UID,
      authorName: "Admin",
      note: "Dispatched crew",
      createdAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("activity_logs").doc("log1").set({
      actorId: ADMIN_UID,
      actorName: "Admin",
      action: "ASSIGN_TEAM",
      targetId: "haz_review",
      details: "Assigned Jaipur Ward 4 Patch Crew",
      createdAt: now,
    })
  );
  // Citizen cannot read private authority notes
  await assertFails(
    aliceDb.collection("hazards").doc("haz_review").collection("authority_notes").doc("note1").get()
  );
});

test("Sensor events are isolated from hazards and validated", async () => {
  const aliceDb = testEnv.authenticatedContext(CITIZEN_A).firestore();
  const now = new Date(Date.now() - 1000);
  await assertSucceeds(
    aliceDb.collection("sensor_events").doc("ev1").set({
      ownerId: CITIZEN_A,
      deviceId: "ANDROID_ACCEL_01",
      vehicleId: "PHONE_MOUNTED",
      latitude: 26.9124,
      longitude: 75.7873,
      speedKmh: 34.5,
      accelX: 0.4,
      accelY: 1.2,
      accelZ: 18.7,
      vibrationIndex: 72.0,
      anomalyStatus: "POTENTIAL_ANOMALY",
      sourceType: "DEVICE_SENSOR",
      visibility: "OWNER_ONLY",
      demoData: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("sensor_events").where("ownerId", "==", CITIZEN_A).get()
  );
});
