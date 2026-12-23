const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_teacher_1";
const BOB_UID = "bob_teacher_2";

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

test("Unauthenticated user cannot read or write students or attendance", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("students").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("students")
      .doc("s1")
      .set({
        userId: ALICE_UID,
        name: "Unauthorized",
        roll: "101",
        classSection: "10-A",
        parentPhone: "+91 98765 00000",
        avatarColorIndex: 0,
        attendanceRate: 100,
        presentDays: 1,
        totalDays: 1,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, update, list, and delete student matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const studentsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("students");

  await assertSucceeds(
    studentsRef.doc("stu_101").set({
      userId: ALICE_UID,
      name: "Aarav Sharma",
      roll: "101",
      classSection: "10-A",
      parentPhone: "+91 98765 43210",
      avatarColorIndex: 0,
      attendanceRate: 96,
      presentDays: 24,
      totalDays: 25,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(studentsRef.get());

  await assertSucceeds(
    studentsRef.doc("stu_101").update({
      name: "Aarav S. Sharma",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / @DocumentId id key
  await assertFails(
    studentsRef.doc("stu_102").set({
      id: "stu_102",
      userId: ALICE_UID,
      name: "Ghost Id",
      roll: "102",
      classSection: "10-A",
      parentPhone: "",
      avatarColorIndex: 1,
      attendanceRate: 100,
      presentDays: 0,
      totalDays: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    studentsRef.doc("stu_101").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    studentsRef.doc("stu_103").set({
      userId: ALICE_UID,
      name: "Future Boy",
      roll: "103",
      classSection: "10-A",
      parentPhone: "",
      avatarColorIndex: 2,
      attendanceRate: 100,
      presentDays: 0,
      totalDays: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user access is denied across all subcollections", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("students")
      .doc("bob_stu")
      .set({
        userId: BOB_UID,
        name: "Bob Student",
        roll: "201",
        classSection: "10-B",
        parentPhone: "+91 90000 00000",
        avatarColorIndex: 3,
        attendanceRate: 90,
        presentDays: 9,
        totalDays: 10,
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("students")
      .doc("bob_stu")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("students")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("students")
      .doc("bob_stu")
      .update({ name: "Hijacked", updatedAt: new Date(Date.now() - 1000) })
  );
});

test("Attendance record create and audit-increment update succeed; date immutable", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const recRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("attendance_records")
    .doc("10-A_2026-12-23");

  await assertSucceeds(
    recRef.set({
      userId: ALICE_UID,
      date: "2026-12-23",
      classSection: "10-A",
      statuses: { stu_101: "PRESENT", stu_102: "ABSENT" },
      presentCount: 1,
      absentCount: 1,
      lateCount: 0,
      leaveCount: 0,
      totalCount: 2,
      revisionCount: 1,
      locked: true,
      lastEditedBy: "Priya Nair",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    recRef.update({
      statuses: { stu_101: "PRESENT", stu_102: "LATE" },
      absentCount: 0,
      lateCount: 1,
      revisionCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    recRef.update({
      date: "2026-12-24",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Audit log allows owner create and readFlag toggle only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("audit_logs")
    .doc("log_1");

  await assertSucceeds(
    logRef.set({
      userId: ALICE_UID,
      category: "ATTENDANCE",
      title: "Grade 10-A Attendance Saved",
      description: "5 present, 1 absent • 08:45 AM",
      classSection: "10-A",
      readFlag: false,
      createdAt: new Date(Date.now() - 5000),
    })
  );

  await assertSucceeds(logRef.update({ readFlag: true }));
  await assertFails(logRef.update({ title: "Tampered" }));
});
