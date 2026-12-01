const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const assert = require("node:assert/strict");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_explorer_1";
const BOB_UID = "bob_explorer_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUserPayload(uid, now = new Date(Date.now() - 2000)) {
  return {
    uid,
    displayName: "Aarav Sharma",
    phoneNumber: "+919876543210",
    preferredLanguage: "BOTH",
    ageVerified: true,
    role: "EXPLORER",
    totalPoints: 0,
    level: 1,
    huntsCompleted: 0,
    spotsVerified: 0,
    dailyStreak: 0,
    lastDailyDate: "",
    createdAt: now,
    updatedAt: now,
  };
}

function validLeaderboardPayload(uid, now = new Date(Date.now() - 2000)) {
  return {
    uid,
    displayName: "Aarav Sharma",
    totalPoints: 250,
    level: 2,
    huntsCompleted: 1,
    spotsVerified: 4,
    badgeTitle: "Mohalla Scout",
    updatedAt: now,
  };
}

function validSpot(orderIndex) {
  return {
    orderIndex,
    name: "Prachin Hanuman Mandir",
    category: "TEMPLE",
    latitude: 28.6139,
    longitude: 77.2090,
    riddleEn: "Where brass bells ring at dawn...",
    riddleHi: "जहाँ सुबह पीतल की घंटियाँ बजती हैं...",
    hintEn: "Look near the banyan corner.",
    hintHi: "बरगद के कोने के पास देखें।",
    safetyNote: "Use inner lane footpath, avoid main highway.",
    visualCue: "Red vermilion temple gate and brass bell",
    points: 150,
    spotCompleted: false,
    hintUnlocked: false,
    verifiedByUid: "",
    aiFeedback: "",
  };
}

function validHuntPayload(creatorUid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    creatorUid,
    memberUids: [creatorUid],
    title: "Old Market Heritage Loop",
    mode: "SOLO",
    localityName: "Chandni Chowk, Delhi",
    joinCode: "",
    openToJoin: false,
    status: "ACTIVE",
    totalDistanceKm: 2.8,
    startLat: 28.6506,
    startLng: 77.2303,
    spotCount: 4,
    completedSpots: 0,
    totalPointsEarned: 0,
    dailyDate: "",
    schoolSubject: "",
    spots: [validSpot(1), validSpot(2), validSpot(3), validSpot(4)],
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

test("Unauthenticated user cannot read or write users, leaderboard, or hunts", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("leaderboard").get());
  await assertFails(unauthDb.collection("hunts").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );
});

test("Users collection: owner isolation, PII protection, and shadow update rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID))
  );

  // Bob cannot read Alice's private profile containing phoneNumber
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Alice can edit her profile (language)...
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "HI",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // ...but never set her own points without a ledger line.
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalPoints: 150,
      spotsVerified: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow update with ghost field or future timestamp must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalPoints: 200,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Leaderboard collection: public signed-in read, owner-only write", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // The public row must equal the profile's points.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID));
  });
  await assertFails(
    aliceDb
      .collection("leaderboard")
      .doc(ALICE_UID)
      .set(validLeaderboardPayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb
      .collection("leaderboard")
      .doc(ALICE_UID)
      .set({ ...validLeaderboardPayload(ALICE_UID), totalPoints: 0, district: "Mathura", state: "Uttar Pradesh" })
  );

  // A public name never carries a phone number or an email.
  await assertFails(
    aliceDb.collection("leaderboard").doc(ALICE_UID)
      .set({ ...validLeaderboardPayload(ALICE_UID), totalPoints: 0, displayName: "Alice 9876543210" })
  );
  await assertFails(
    aliceDb.collection("leaderboard").doc(ALICE_UID)
      .set({ ...validLeaderboardPayload(ALICE_UID), totalPoints: 0, displayName: "alice@mail.com" })
  );
  await assertSucceeds(
    aliceDb.collection("leaderboard").doc(ALICE_UID)
      .set({ ...validLeaderboardPayload(ALICE_UID), totalPoints: 0, displayName: "Alice 4" })
  );

  // Bob can read leaderboard
  await assertSucceeds(bobDb.collection("leaderboard").get());

  // Bob cannot overwrite Alice's leaderboard entry
  await assertFails(
    bobDb
      .collection("leaderboard")
      .doc(ALICE_UID)
      .update({ totalPoints: 9999, updatedAt: new Date(Date.now() - 500) })
  );
});

test("Hunts collection: SOLO isolation, TEAM join code flow, and COMPLETED locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Alice creates a SOLO hunt (NO id field in payload)
  await assertSucceeds(
    aliceDb.collection("hunts").doc("solo_1").set(validHuntPayload(ALICE_UID))
  );

  // Extra @DocumentId `id` key in payload must fail
  await assertFails(
    aliceDb
      .collection("hunts")
      .doc("solo_bad")
      .set({ id: "solo_bad", ...validHuntPayload(ALICE_UID) })
  );

  // Bob cannot read Alice's SOLO hunt or run an unfiltered list query
  await assertFails(bobDb.collection("hunts").doc("solo_1").get());
  await assertFails(bobDb.collection("hunts").get());

  // Alice can query her own hunts via array-contains memberUids
  await assertSucceeds(
    aliceDb
      .collection("hunts")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Alice creates a TEAM hunt open to join
  await assertSucceeds(
    aliceDb.collection("hunts").doc("team_1").set(
      validHuntPayload(ALICE_UID, {
        mode: "TEAM",
        joinCode: "GULLY7",
        openToJoin: true,
      })
    )
  );

  // Bob queries open hunt by joinCode
  await assertSucceeds(
    bobDb
      .collection("hunts")
      .where("openToJoin", "==", true)
      .where("joinCode", "==", "GULLY7")
      .get()
  );

  // Bob joins team_1 cleanly
  await assertSucceeds(
    bobDb.collection("hunts").doc("team_1").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob completes the hunt
  await assertSucceeds(
    bobDb.collection("hunts").doc("team_1").update({
      completedSpots: 4,
      totalPointsEarned: 600,
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Terminal state lock: no further updates allowed after COMPLETED
  await assertFails(
    aliceDb.collection("hunts").doc("team_1").update({
      totalPointsEarned: 999,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});


// ---- Points ledger, feed, crews (synthetic data only) ----------------------------------

const { serverTimestamp, increment } = require("firebase/firestore");

async function seedUser(uid, totalPoints = 0) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set({ ...validUserPayload(uid), totalPoints });
  });
}

function awardBatch(db, uid, id, entry, extra = {}) {
  const batch = db.batch();
  batch.set(db.collection("users").doc(uid).collection("ledger").doc(id), {
    ref: "", stopIndex: -1, dateKey: "", ...entry, createdAt: serverTimestamp(),
  });
  batch.update(db.collection("users").doc(uid), {
    totalPoints: increment(entry.points),
    lastLedgerId: id,
    updatedAt: serverTimestamp(),
    ...extra,
  });
  return batch.commit();
}

test("Ledger: an award is paid exactly once and only for its real value", async () => {
  await seedUser(ALICE_UID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(awardBatch(aliceDb, ALICE_UID, "welcome", { kind: "WELCOME", points: 20 }));
  // Replay (offline retry / double tap) is refused.
  await assertFails(awardBatch(aliceDb, ALICE_UID, "welcome", { kind: "WELCOME", points: 20 }));
  // Inflated value is refused.
  await assertFails(awardBatch(aliceDb, ALICE_UID, "quiz_safety", { kind: "QUIZ", points: 500, ref: "safety" }));
  await assertSucceeds(awardBatch(aliceDb, ALICE_UID, "quiz_safety", { kind: "QUIZ", points: 20, ref: "safety" }));
  // A ledger line alone (without the totals) is refused, and lines can't be edited.
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("ledger").doc("x").set({
      kind: "WELCOME", points: 20, ref: "", stopIndex: -1, dateKey: "", createdAt: serverTimestamp(),
    })
  );
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("ledger").doc("welcome").update({ points: 999 }));

  let total;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    total = (await ctx.firestore().collection("users").doc(ALICE_UID).get()).data().totalPoints;
  });
  assert.equal(total, 40);
});

test("Ledger: every team member earns a checked-in stop once; others can't", async () => {
  await seedUser(ALICE_UID);
  await seedUser(BOB_UID);
  const spots = [
    { ...validSpot(1), points: 100, spotCompleted: true, verifiedByUid: ALICE_UID, teamUids: [ALICE_UID, BOB_UID] },
    { ...validSpot(2), points: 100, spotCompleted: false },
    validSpot(3),
    validSpot(4),
  ];
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hunts").doc("team_h").set(
      validHuntPayload(ALICE_UID, { mode: "TEAM", memberUids: [ALICE_UID, BOB_UID], spots })
    );
  });
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_3").firestore();
  await seedUser("charlie_3");

  await assertSucceeds(
    awardBatch(bobDb, BOB_UID, "stop_team_h_0", { kind: "STOP", points: 100, ref: "team_h", stopIndex: 0 }, { spotsVerified: increment(1) })
  );
  await assertFails(
    awardBatch(bobDb, BOB_UID, "stop_team_h_0", { kind: "STOP", points: 100, ref: "team_h", stopIndex: 0 })
  );
  // Stop not checked in yet.
  await assertFails(
    awardBatch(bobDb, BOB_UID, "stop_team_h_1", { kind: "STOP", points: 100, ref: "team_h", stopIndex: 1 })
  );
  // Not on the team.
  await assertFails(
    awardBatch(charlieDb, "charlie_3", "stop_team_h_0", { kind: "STOP", points: 100, ref: "team_h", stopIndex: 0 })
  );
  // Wrong points.
  await assertFails(
    awardBatch(testEnv.authenticatedContext(ALICE_UID).firestore(), ALICE_UID, "stop_team_h_0", { kind: "STOP", points: 150, ref: "team_h", stopIndex: 0 })
  );
});

function postBatch(db, uid, postId, { scored, dateKey = "2026-11-19" } = {}) {
  const batch = db.batch();
  const post = db.collection("posts").doc(postId);
  const ledgerId = scored ? `post_${dateKey}_1` : "";
  batch.set(post, {
    authorUid: uid, authorName: "Test Player", caption: "Bargad", category: "TREE",
    district: "Mathura", state: "Uttar Pradesh", status: "ACTIVE", likeCount: 0, reportCount: 0,
    scoredLedgerId: ledgerId, createdAt: serverTimestamp(),
  });
  batch.set(post.collection("image").doc("data"), { jpegB64: "AAAA" });
  if (scored) {
    batch.set(db.collection("users").doc(uid).collection("ledger").doc(ledgerId), {
      kind: "POST", points: 10, ref: postId, stopIndex: -1, dateKey, createdAt: serverTimestamp(),
    });
    batch.update(db.collection("users").doc(uid), { totalPoints: increment(10), lastLedgerId: ledgerId, updatedAt: serverTimestamp() });
  }
  return batch.commit();
}

test("Feed: post with points, likes, reports hide, removal reverses points", async () => {
  await seedUser(ALICE_UID);
  await seedUser(BOB_UID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(postBatch(aliceDb, ALICE_UID, "p1", { scored: true }));
  // Can't post as someone else, nor claim the same day-slot twice.
  await assertFails(postBatch(bobDb, ALICE_UID, "p2", {}));
  await assertFails(postBatch(aliceDb, ALICE_UID, "p3", { scored: true }));
  await assertSucceeds(postBatch(aliceDb, ALICE_UID, "p4", {}));

  // Bob sees the image of an active post; likes once.
  await assertSucceeds(bobDb.collection("posts").doc("p1").collection("image").doc("data").get());
  const like = () => {
    const b = bobDb.batch();
    b.set(bobDb.collection("posts").doc("p1").collection("likes").doc(BOB_UID), { createdAt: serverTimestamp() });
    b.update(bobDb.collection("posts").doc("p1"), { likeCount: increment(1) });
    return b.commit();
  };
  await assertSucceeds(like());
  await assertFails(like());
  // Alice can't like her own post.
  const selfLike = aliceDb.batch();
  selfLike.set(aliceDb.collection("posts").doc("p1").collection("likes").doc(ALICE_UID), { createdAt: serverTimestamp() });
  selfLike.update(aliceDb.collection("posts").doc("p1"), { likeCount: increment(1) });
  await assertFails(selfLike.commit());

  // Three different reporters hide it.
  for (const [i, uid] of [BOB_UID, "r2", "r3"].entries()) {
    const db = testEnv.authenticatedContext(uid).firestore();
    const b = db.batch();
    b.set(db.collection("posts").doc("p1").collection("reports").doc(uid), { reason: "SPAM", createdAt: serverTimestamp() });
    b.update(db.collection("posts").doc("p1"), { reportCount: i + 1, status: i + 1 >= 3 ? "HIDDEN" : "ACTIVE" });
    await assertSucceeds(b.commit());
  }
  await assertFails(bobDb.collection("posts").doc("p1").collection("image").doc("data").get());
  await assertFails(bobDb.collection("posts").where("status", "==", "HIDDEN").get());
  await assertSucceeds(bobDb.collection("posts").where("status", "==", "ACTIVE").get());

  // Only admins moderate.
  await assertFails(bobDb.collection("posts").doc("p1").update({ status: "REMOVED" }));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc("admin_1").set({ note: "test" });
  });
  const adminDb = testEnv.authenticatedContext("admin_1").firestore();
  await assertSucceeds(adminDb.collection("posts").doc("p1").update({ status: "REMOVED" }));

  // Alice can't delete a scored post without giving the points back...
  await assertFails(aliceDb.collection("posts").doc("p1").delete());
  // ...and the reversal is exactly -10, once.
  await assertFails(awardBatch(aliceDb, ALICE_UID, "rev_p1", { kind: "POST_REVERSAL", points: -1, ref: "p1" }));
  await assertSucceeds(awardBatch(aliceDb, ALICE_UID, "rev_p1", { kind: "POST_REVERSAL", points: -10, ref: "p1" }));
  await assertFails(awardBatch(aliceDb, ALICE_UID, "rev_p1", { kind: "POST_REVERSAL", points: -10, ref: "p1" }));
  await assertSucceeds(aliceDb.collection("posts").doc("p1").delete());
});

test("Crews: create, join with consent, leave, leader ends", async () => {
  await seedUser(ALICE_UID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const { arrayUnion, arrayRemove, deleteField } = require("firebase/firestore");

  await assertSucceeds(aliceDb.collection("crews").doc("c1").set({
    name: "Gali No. 4", leaderUid: ALICE_UID, memberUids: [ALICE_UID], memberNames: { [ALICE_UID]: "A" },
    joinCode: "ABC234", createdAt: serverTimestamp(),
  }));
  // Can't create a crew with someone else inside.
  await assertFails(aliceDb.collection("crews").doc("c2").set({
    name: "Gali", leaderUid: ALICE_UID, memberUids: [ALICE_UID, BOB_UID], memberNames: { [ALICE_UID]: "A" },
    joinCode: "ABC235", createdAt: serverTimestamp(),
  }));
  // Alice can't add Bob; Bob joins himself.
  await assertFails(aliceDb.collection("crews").doc("c1").update({ memberUids: arrayUnion(BOB_UID), [`memberNames.${BOB_UID}`]: "B" }));
  await assertSucceeds(bobDb.collection("crews").doc("c1").update({ memberUids: arrayUnion(BOB_UID), [`memberNames.${BOB_UID}`]: "B" }));
  // Bob can't take over or remove Alice.
  await assertFails(bobDb.collection("crews").doc("c1").update({ leaderUid: BOB_UID }));
  await assertFails(bobDb.collection("crews").doc("c1").delete());
  await assertSucceeds(bobDb.collection("crews").doc("c1").update({ memberUids: arrayRemove(BOB_UID), [`memberNames.${BOB_UID}`]: deleteField() }));
  await assertSucceeds(aliceDb.collection("crews").doc("c1").delete());
});

test("Ledger: completion bonus and civic answers, once each", async () => {
  await seedUser(ALICE_UID);
  const done = [1, 2, 3, 4].map((n) => ({ ...validSpot(n), points: 100, spotCompleted: true, teamUids: [ALICE_UID] }));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hunts").doc("h_done").set(
      validHuntPayload(ALICE_UID, { status: "COMPLETED", completedSpots: 4, spots: done })
    );
    await ctx.firestore().collection("hunts").doc("h_open").set(validHuntPayload(ALICE_UID));
  });
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(awardBatch(db, ALICE_UID, "done_h_open", { kind: "HUNT_DONE", points: 100, ref: "h_open" }));
  await assertSucceeds(awardBatch(db, ALICE_UID, "done_h_done", { kind: "HUNT_DONE", points: 100, ref: "h_done" }, { huntsCompleted: increment(1) }));
  await assertFails(awardBatch(db, ALICE_UID, "done_h_done", { kind: "HUNT_DONE", points: 100, ref: "h_done" }));

  const civic = (idx) => {
    const b = db.batch();
    b.set(db.collection("civicReports").doc(`h_done_${idx}_${ALICE_UID}`), {
      uid: ALICE_UID, huntId: "h_done", stopIndex: idx, placeId: "osm:node/1", check: "HAND_PUMP_WORKS",
      ok: false, toldSomeone: true, createdAt: serverTimestamp(),
    });
    b.set(db.collection("users").doc(ALICE_UID).collection("ledger").doc(`civic_h_done_${idx}`), {
      kind: "CIVIC", points: 10, ref: "h_done", stopIndex: idx, dateKey: "", createdAt: serverTimestamp(),
    });
    b.update(db.collection("users").doc(ALICE_UID), { totalPoints: increment(10), lastLedgerId: `civic_h_done_${idx}`, updatedAt: serverTimestamp() });
    return b.commit();
  };
  await assertSucceeds(civic(0));
  await assertFails(civic(0));
  // Players can't read civic answers.
  await assertFails(db.collection("civicReports").doc(`h_done_0_${ALICE_UID}`).get());
});

test("Feed: only admins post as the GullyHunt team, and team posts earn nothing", async () => {
  await seedUser(ALICE_UID);
  await seedUser("admin_2");
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc("admin_2").set({ note: "test" });
  });
  const teamPost = (db, uid, id, extra = {}) => {
    const b = db.batch();
    const post = db.collection("posts").doc(id);
    b.set(post, {
      authorUid: uid, authorName: "GullyHunt Team", caption: "Bargad", category: "OTHER",
      district: "Mathura", state: "Uttar Pradesh", status: "ACTIVE", likeCount: 0, reportCount: 0,
      scoredLedgerId: "", official: true, createdAt: serverTimestamp(), ...extra,
    });
    b.set(post.collection("image").doc("data"), { jpegB64: "AAAA" });
    return b.commit();
  };
  await assertFails(teamPost(testEnv.authenticatedContext(ALICE_UID).firestore(), ALICE_UID, "t1"));
  await assertSucceeds(teamPost(testEnv.authenticatedContext("admin_2").firestore(), "admin_2", "t2"));
  await assertFails(teamPost(testEnv.authenticatedContext("admin_2").firestore(), "admin_2", "t3", { scoredLedgerId: "post_2026-11-20_1" }));
});

test("Home mode: indoor hunts without location, capped rounds pay nothing, home posts need consent", async () => {
  await seedUser(ALICE_UID);
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const homeSpots = [1, 2, 3, 4].map((n) => ({ ...validSpot(n), points: 25, kind: "CHALLENGE", latitude: 0, longitude: 0 }));
  // An indoor round has no distance and no location.
  await assertSucceeds(db.collection("hunts").doc("home_1").set(
    validHuntPayload(ALICE_UID, { mode: "HOME", totalDistanceKm: 0, startLat: 0, startLng: 0, spots: homeSpots, scored: true })
  ));
  await assertFails(db.collection("hunts").doc("solo_0km").set(validHuntPayload(ALICE_UID, { totalDistanceKm: 0 })));

  const done = homeSpots.map((s) => ({ ...s, spotCompleted: true, teamUids: [ALICE_UID] }));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hunts").doc("home_done").set(
      validHuntPayload(ALICE_UID, { mode: "HOME", totalDistanceKm: 0, status: "COMPLETED", completedSpots: 4, spots: done, scored: true })
    );
    await ctx.firestore().collection("hunts").doc("home_fun").set(
      validHuntPayload(ALICE_UID, { mode: "HOME", totalDistanceKm: 0, status: "COMPLETED", completedSpots: 4, spots: done, scored: false })
    );
  });
  await assertSucceeds(awardBatch(db, ALICE_UID, "stop_home_done_0", { kind: "STOP", points: 25, ref: "home_done", stopIndex: 0 }));
  await assertFails(awardBatch(db, ALICE_UID, "done_home_done", { kind: "HUNT_DONE", points: 100, ref: "home_done" }));
  await assertSucceeds(awardBatch(db, ALICE_UID, "done_home_done", { kind: "HUNT_DONE", points: 30, ref: "home_done" }));
  // Past the daily cap: nothing is paid.
  await assertFails(awardBatch(db, ALICE_UID, "stop_home_fun_0", { kind: "STOP", points: 25, ref: "home_fun", stopIndex: 0 }));

  const homePost = (id, extra) => {
    const b = db.batch();
    const post = db.collection("posts").doc(id);
    b.set(post, {
      authorUid: ALICE_UID, authorName: "Test Player", caption: "", category: "CHALLENGE",
      district: "Mathura", state: "Uttar Pradesh", status: "ACTIVE", likeCount: 0, reportCount: 0,
      scoredLedgerId: "", official: false, createdAt: serverTimestamp(), ...extra,
    });
    b.set(post.collection("image").doc("data"), { jpegB64: "AAAA" });
    return b.commit();
  };
  await assertFails(homePost("hp1", { home: true }));
  await assertSucceeds(homePost("hp2", { home: true, consentAt: serverTimestamp() }));
});

test("Friend hunts: the friend earns the stops, the creator never does", async () => {
  await seedUser(ALICE_UID);
  await seedUser(BOB_UID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("hunts").doc("f_new").set(
    validHuntPayload(ALICE_UID, { mode: "FRIEND", joinCode: "FRND23", openToJoin: true, fromName: "Alice" })
  ));
  const spots = [
    { ...validSpot(1), points: 100, spotCompleted: true, verifiedByUid: BOB_UID, teamUids: [ALICE_UID, BOB_UID] },
    validSpot(2), validSpot(3), validSpot(4),
  ];
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hunts").doc("f1").set(
      validHuntPayload(ALICE_UID, { mode: "FRIEND", memberUids: [ALICE_UID, BOB_UID], spots, fromName: "Alice" })
    );
  });
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(awardBatch(bobDb, BOB_UID, "stop_f1_0", { kind: "STOP", points: 100, ref: "f1", stopIndex: 0 }));
  // Even if the creator's id slipped into teamUids, the creator can't claim.
  await assertFails(awardBatch(aliceDb, ALICE_UID, "stop_f1_0", { kind: "STOP", points: 100, ref: "f1", stopIndex: 0 }));
});

// ---- Empire ----------------------------------------------------------------------------------
function empireDay() {
  const t = new Date(Date.now() - 30 * 60 * 1000);
  const p = (n) => String(n).padStart(2, "0");
  return {
    key: `${t.getUTCFullYear()}-${p(t.getUTCMonth() + 1)}-${p(t.getUTCDate())}`,
    end: new Date(Date.UTC(t.getUTCFullYear(), t.getUTCMonth(), t.getUTCDate(), 13, 30)),
  };
}

function claimBatch(db, uid, tag, landId, { took = false, claims = 1, day = empireDay(), color = "#8B1A1A", difficulty = "EASY", flagId = `${landId}_${claims}` } = {}) {
  const b = db.batch();
  b.set(db.collection("lands").doc(landId), {
    ownerTag: tag, color, claimedAt: serverTimestamp(), dayKey: day.key, district: "Aurangabad", claims, difficulty,
  });
  b.set(db.collection("users").doc(uid).collection("flags").doc(flagId), {
    landId, spotName: "Bus stand", spotType: "BUS_STOP", claimedAt: serverTimestamp(),
    took, wholeDay: false, dayEnd: day.end, dayKey: day.key, difficulty,
  });
  return b.commit();
}

test("Empire: private tag, a record per claim, 4 h shield, whole day only after 19:00", async () => {
  await seedUser(ALICE_UID);
  await seedUser(BOB_UID);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aTag = "a1b2c3d4e5f60718";
  const bTag = "0f1e2d3c4b5a6978";
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/empire/me`).set({ tag: aTag, createdAt: serverTimestamp() }));
  await assertSucceeds(bobDb.doc(`users/${BOB_UID}/empire/me`).set({ tag: bTag, createdAt: serverTimestamp() }));
  // The tag is private and can't be changed.
  await assertFails(bobDb.doc(`users/${ALICE_UID}/empire/me`).get());
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/empire/me`).set({ tag: bTag, createdAt: serverTimestamp() }));

  // Alice can't plant someone else's tag, a made-up colour, or a land without today's record.
  await assertFails(claimBatch(aliceDb, ALICE_UID, bTag, "L_bus"));
  await assertFails(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus", { color: "#000000" }));
  await assertFails(aliceDb.collection("lands").doc("L_bus").set({
    ownerTag: aTag, color: "#8B1A1A", claimedAt: serverTimestamp(), dayKey: empireDay().key, district: "", claims: 1, difficulty: "EASY",
  }));
  // Unknown difficulty, or a record id that doesn't match the claim.
  await assertFails(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus", { difficulty: "GOD" }));
  await assertFails(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus", { flagId: "L_bus_9" }));
  // A record for another day doesn't count.
  await assertFails(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus", { day: { key: "2020-01-01", end: new Date(Date.UTC(2020, 0, 1, 13, 30)) } }));
  await assertSucceeds(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus"));
  // No daily cap: a second land the same day, in another difficulty.
  await assertSucceeds(claimBatch(aliceDb, ALICE_UID, aTag, "L_tree", { difficulty: "HARD" }));

  // Everyone sees the land (colour + tag only), nobody can delete it.
  const seen = await assertSucceeds(bobDb.doc("lands/L_bus").get());
  assert.equal(seen.data().ownerTag, aTag);
  assert.equal(Object.keys(seen.data()).includes("uid"), false);
  await assertFails(bobDb.doc("lands/L_bus").delete());

  // Shielded for 4 hours: Bob can't take it now.
  await assertFails(claimBatch(bobDb, BOB_UID, bTag, "L_bus", { took: true, claims: 2 }));
  // After the shield (simulate an old claim), Bob takes it, and "took" must be true.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc("lands/L_bus").update({ claimedAt: new Date(Date.now() - 5 * 3600 * 1000) });
  });
  await assertFails(claimBatch(bobDb, BOB_UID, bTag, "L_bus", { took: false, claims: 2 }));
  await assertSucceeds(claimBatch(bobDb, BOB_UID, bTag, "L_bus", { took: true, claims: 2 }));

  // Whole day: only the standing claim, only after 19:00 IST.
  const day = empireDay();
  const bobFlag = bobDb.doc(`users/${BOB_UID}/flags/L_bus_2`);
  if (Date.now() < day.end.getTime()) {
    await assertFails(bobFlag.update({ wholeDay: true }));
  }
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${BOB_UID}/flags/L_bus_2`).update({ dayEnd: new Date(Date.now() - 60000) });
  });
  await assertSucceeds(bobFlag.update({ wholeDay: true }));
  // Alice lost the land, so her record can't become "whole day".
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${ALICE_UID}/flags/L_bus_1`).update({ dayEnd: new Date(Date.now() - 60000) });
  });
  await assertFails(aliceDb.doc(`users/${ALICE_UID}/flags/L_bus_1`).update({ wholeDay: true }));
  // Alice wins her land back after Bob's shield: a new record, and she is a "Struggler".
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc("lands/L_bus").update({ claimedAt: new Date(Date.now() - 5 * 3600 * 1000) });
  });
  await assertSucceeds(claimBatch(aliceDb, ALICE_UID, aTag, "L_bus", { took: true, claims: 3 }));
});

test("Dual route: each member picks Location or Aas Pass once, only for themselves", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const team = (routes) => validHuntPayload(ALICE_UID, { mode: "TEAM", joinCode: "AASP01", openToJoin: true, routes });
  // The creator sets only their own, valid route.
  await assertFails(aliceDb.doc("hunts/r1").set(team({ [ALICE_UID]: "AAS_PASS", [BOB_UID]: "LOCATION" })));
  await assertFails(aliceDb.doc("hunts/r1").set(team({ [ALICE_UID]: "FLY" })));
  await assertSucceeds(aliceDb.doc("hunts/r1").set(team({ [ALICE_UID]: "AAS_PASS" })));
  // Bob joins and picks his own route in the same write; he can't pick Alice's.
  await assertFails(bobDb.doc("hunts/r1").update({
    memberUids: [ALICE_UID, BOB_UID], routes: { [ALICE_UID]: "LOCATION", [BOB_UID]: "LOCATION" }, updatedAt: serverTimestamp(),
  }));
  await assertSucceeds(bobDb.doc("hunts/r1").update({
    memberUids: [ALICE_UID, BOB_UID], routes: { [ALICE_UID]: "AAS_PASS", [BOB_UID]: "LOCATION" }, updatedAt: serverTimestamp(),
  }));
  // Locked: nobody changes a route after choosing.
  await assertFails(aliceDb.doc("hunts/r1").update({ routes: { [ALICE_UID]: "LOCATION", [BOB_UID]: "LOCATION" }, updatedAt: serverTimestamp() }));
  await assertFails(bobDb.doc("hunts/r1").update({ routes: { [ALICE_UID]: "AAS_PASS" }, updatedAt: serverTimestamp() }));
  // Difficulty is one of the known levels; Expand hunts may walk up to 15 km.
  await assertFails(aliceDb.doc("hunts/r3").set(validHuntPayload(ALICE_UID, { difficulty: "GOD" })));
  await assertSucceeds(aliceDb.doc("hunts/r3").set(validHuntPayload(ALICE_UID, { difficulty: "EXPAND", totalDistanceKm: 14.0 })));
  // A member who joined without a route may add their own later (once).
  await assertSucceeds(aliceDb.doc("hunts/r2").set(team({})));
  await assertSucceeds(aliceDb.doc("hunts/r2").update({ routes: { [ALICE_UID]: "LOCATION" }, updatedAt: serverTimestamp() }));
  // Aas Pass never creates Empire land by itself: a land still needs the Empire claim batch.
  await seedUser(ALICE_UID);
  await assertFails(aliceDb.doc("lands/L_aas").set({
    ownerTag: "a1b2c3d4e5f60718", color: "#8B1A1A", claimedAt: serverTimestamp(), dayKey: "2026-11-20", district: "", claims: 1, difficulty: "EASY",
  }));
});

test("Dual route: a full-size Aas Pass hunt can still save hints and check-ins (rules cost limit)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const stop = (i) => ({
    ...validSpot(i), category: "SHOP", points: 150, kind: "SPOT", sourceId: `osm:node/${i}`, verifyLabel: "shop", hintLevel: 0, teamUids: [],
    aasKind: "NAME", aasOptions: ["Raju Kirana", "Bada Peepal", "Khel Maidan", "Gaon Bus Stop"], aasAnswer: "Gaon Bus Stop",
    aasRiddleHi: "पहेली ".repeat(40), aasRiddleEn: "riddle ".repeat(40),
    aasOptionKinds: ["SHOP", "TREE", "PLAYGROUND", "BUS_STOP"], aasShowShape: false,
  });
  const spots = Array.from({ length: 10 }, (_, i) => stop(i + 1));
  await assertSucceeds(aliceDb.doc("hunts/big").set(validHuntPayload(ALICE_UID, {
    mode: "TEAM", joinCode: "BIG001", openToJoin: true, spotCount: 10, spots, difficulty: "EXPAND", totalDistanceKm: 14.0,
    routes: { [ALICE_UID]: "AAS_PASS" },
  })));
  await assertSucceeds(bobDb.doc("hunts/big").update({
    memberUids: [ALICE_UID, BOB_UID], routes: { [ALICE_UID]: "AAS_PASS", [BOB_UID]: "LOCATION" }, updatedAt: serverTimestamp(),
  }));
  // A wrong answer (= one hint) and a solved stop, by either member.
  const hinted = spots.map((s, i) => (i === 0 ? { ...s, hintLevel: 1, hintUnlocked: true, points: 125 } : s));
  await assertSucceeds(aliceDb.doc("hunts/big").update({ spots: hinted, updatedAt: serverTimestamp() }));
  const solved = hinted.map((s, i) => (i === 0 ? { ...s, spotCompleted: true, verifiedByUid: ALICE_UID, aiFeedback: "aas_pass", teamUids: [ALICE_UID, BOB_UID] } : s));
  await assertSucceeds(bobDb.doc("hunts/big").update({ spots: solved, completedSpots: 1, totalPointsEarned: 125, status: "ACTIVE", updatedAt: serverTimestamp() }));
});

test("Time-bound hunts: end time limits, nothing after the end, old hunts get one once, private history", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const hours = (h) => new Date(Date.now() + h * 3600_000);

  // Creating: an end time is optional (old apps), but when given it must be within the game time.
  await assertSucceeds(aliceDb.collection("hunts").doc("ttl_ok").set(validHuntPayload(ALICE_UID, { expiresAt: hours(12) })));
  await assertFails(aliceDb.collection("hunts").doc("ttl_long").set(validHuntPayload(ALICE_UID, { expiresAt: hours(48) })));
  await assertFails(aliceDb.collection("hunts").doc("ttl_past").set(validHuntPayload(ALICE_UID, { expiresAt: hours(-1) })));
  await assertSucceeds(aliceDb.collection("hunts").doc("ttl_friend").set(
    validHuntPayload(ALICE_UID, { mode: "FRIEND", expiresAt: hours(24 * 6) })));

  // A team hunt whose game time is over: no join, no progress.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hunts").doc("ttl_over").set(validHuntPayload(ALICE_UID, {
      mode: "TEAM", joinCode: "OVER12", openToJoin: true, expiresAt: hours(-1),
    }));
  });
  await assertFails(bobDb.collection("hunts").doc("ttl_over").update({
    memberUids: [ALICE_UID, BOB_UID], updatedAt: new Date(Date.now() - 500),
  }));
  await assertFails(aliceDb.collection("hunts").doc("ttl_over").update({
    completedSpots: 1, updatedAt: new Date(Date.now() - 500),
  }));

  // Still open: progress works.
  await assertSucceeds(aliceDb.collection("hunts").doc("ttl_ok").update({
    completedSpots: 1, updatedAt: new Date(Date.now() - 500),
  }));
  // The end time can't be moved by a progress write.
  await assertFails(aliceDb.collection("hunts").doc("ttl_ok").update({
    expiresAt: hours(20), updatedAt: new Date(Date.now() - 500),
  }));

  // An old hunt (no end time) gets one, once, from its creator only.
  await assertSucceeds(aliceDb.collection("hunts").doc("ttl_old").set(validHuntPayload(ALICE_UID)));
  await assertFails(bobDb.collection("hunts").doc("ttl_old").update({ expiresAt: hours(1), updatedAt: new Date(Date.now() - 500) }));
  await assertFails(aliceDb.collection("hunts").doc("ttl_old").update({ expiresAt: hours(48), updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(aliceDb.collection("hunts").doc("ttl_old").update({ expiresAt: hours(1), updatedAt: new Date(Date.now() - 500) }));
  await assertFails(aliceDb.collection("hunts").doc("ttl_old").update({ expiresAt: hours(5), updatedAt: new Date(Date.now() - 500) }));

  // Private place history: owner only, ids only.
  const hist = (db, uid) => db.collection("users").doc(uid).collection("history").doc("places");
  await assertSucceeds(hist(aliceDb, ALICE_UID).set({ spotIds: ["osm:1"], challengeIds: [], updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(hist(aliceDb, ALICE_UID).get());
  await assertFails(hist(bobDb, ALICE_UID).get());
  await assertFails(hist(aliceDb, ALICE_UID).set({ spotIds: [], challengeIds: [], lat: 1, updatedAt: new Date(Date.now() - 500) }));
});

test("Feedback: players send it (checked shape), only admins read it", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const { serverTimestamp } = require("firebase/firestore");
  const fb = (o = {}) => ({ uid: ALICE_UID, rating: 5, category: "IDEA", message: "Add more riddles", appVersion: "1.0.3", lang: "EN", createdAt: serverTimestamp(), ...o });

  await assertSucceeds(aliceDb.collection("feedback").doc("f1").set(fb()));
  await assertFails(aliceDb.collection("feedback").doc("f2").set(fb({ uid: BOB_UID })));       // as someone else
  await assertFails(aliceDb.collection("feedback").doc("f3").set(fb({ rating: 9 })));          // out of range
  await assertFails(aliceDb.collection("feedback").doc("f4").set(fb({ category: "SPAM" })));
  await assertFails(aliceDb.collection("feedback").doc("f5").set(fb({ message: "x".repeat(1001) })));
  await assertFails(aliceDb.collection("feedback").doc("f6").set(fb({ email: "a@b.c" })));     // extra field
  // Nobody but admins reads it; nobody edits or deletes it.
  await assertFails(aliceDb.collection("feedback").doc("f1").get());
  await assertFails(bobDb.collection("feedback").get());
  await assertFails(aliceDb.collection("feedback").doc("f1").update({ rating: 1 }));
  await assertFails(aliceDb.collection("feedback").doc("f1").delete());
});

test("Server check-ins: in v2 hunts a place stop pays only with the server's stamp", async () => {
  await seedUser(ALICE_UID);
  const done = (o = {}) => ({ ...validSpot(1), points: 100, spotCompleted: true, verifiedByUid: ALICE_UID, teamUids: [ALICE_UID], ...o });
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hunts").doc("v2_phone").set(validHuntPayload(ALICE_UID, { v: 2, spots: [done(), validSpot(2), validSpot(3), validSpot(4)] }));
    await db.collection("hunts").doc("v2_server").set(validHuntPayload(ALICE_UID, { v: 2, serverChecks: { "0": true }, spots: [done(), validSpot(2), validSpot(3), validSpot(4)] }));
    await db.collection("hunts").doc("v2_aas").set(validHuntPayload(ALICE_UID, { v: 2, spots: [done({ aiFeedback: "aas_pass" }), validSpot(2), validSpot(3), validSpot(4)] }));
    await db.collection("hunts").doc("v1_old").set(validHuntPayload(ALICE_UID, { spots: [done(), validSpot(2), validSpot(3), validSpot(4)] }));
  });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const award = (ref) => awardBatch(aliceDb, ALICE_UID, `stop_${ref}_0`, { kind: "STOP", points: 100, ref, stopIndex: 0 }, { spotsVerified: increment(1) });
  // Marked done by the phone only: refused.
  await assertFails(award("v2_phone"));
  // The server stamped it: paid.
  await assertSucceeds(award("v2_server"));
  // Solved from home (Aas Pass) and old hunts: as before.
  await assertSucceeds(award("v2_aas"));
  await assertSucceeds(award("v1_old"));
  // The app can never stamp a stop itself.
  await assertFails(aliceDb.collection("hunts").doc("v2_phone").update({ serverChecks: { "0": true }, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(aliceDb.collection("hunts").doc("v2_bad").set(validHuntPayload(ALICE_UID, { v: 2, serverChecks: { "0": true } })));
  await assertSucceeds(aliceDb.collection("hunts").doc("v2_new").set(validHuntPayload(ALICE_UID, { v: 2 })));
  await assertFails(aliceDb.collection("hunts").doc("v9").set(validHuntPayload(ALICE_UID, { v: 9 })));
});
