const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid";
const BOB = "bob_uid";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowPast() {
  return new Date(Date.now() - 1000);
}

function validProfile(uid, fighterId, username) {
  const ts = nowPast();
  return {
    uid,
    fighterId,
    username,
    currentRank: "Novato",
    rankPoints: 0,
    maxRank: "Novato",
    battlePoints: 0,
    fightCoins: 50,
    diamonds: 20,
    quarterKey: "2026-Q4",
    unlockedCharacters: ["kelv", "tusu"],
    hpLevel: 0,
    dmgLevel: 0,
    resLevel: 0,
    blockLevel: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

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

test("Unauthenticated users are denied everywhere", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE).get());
  await assertFails(db.collection("leaderboard").get());
  await assertFails(db.collection("matchmaking_queue").where("status", "==", "waiting").get());
  await assertFails(db.collection("rooms").doc("r1").get());
});

test("Owner creates & updates own profile; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(validProfile(ALICE, "LCH-AL01", "Alice")));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).update({
    fightCoins: 75,
    hpLevel: 1,
    updatedAt: nowPast(),
  }));

  // Immutable field tamper fails
  await assertFails(aliceDb.collection("users").doc(ALICE).update({
    fighterId: "LCH-HACK",
    updatedAt: nowPast(),
  }));
  // Shadow ghost field fails
  await assertFails(aliceDb.collection("users").doc(ALICE).update({
    isAdmin: true,
    updatedAt: nowPast(),
  }));
  // Cross-user read/write fails
  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(bobDb.collection("users").doc(ALICE).update({ diamonds: 0, updatedAt: nowPast() }));
  // List users fails
  await assertFails(aliceDb.collection("users").get());
});

test("Fighter ID exact lookup works; list scraping denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  await assertSucceeds(aliceDb.collection("fighter_ids").doc("LCH-AL01").set({
    uid: ALICE,
    fighterId: "LCH-AL01",
    username: "Alice",
    currentRank: "Novato",
    maxRank: "Novato",
    updatedAt: nowPast(),
  }));
  await assertSucceeds(bobDb.collection("fighter_ids").doc("LCH-AL01").get());
  await assertFails(bobDb.collection("fighter_ids").get());
});

test("Atomic diamond transfer inbox enforces sender/recipient isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(BOB).collection("incoming_transfers").doc("tx_1").set({
      fromUid: ALICE,
      fromFighterId: "LCH-AL01",
      fromName: "Alice",
      toUid: BOB,
      amount: 10,
      status: "pending",
      createdAt: nowPast(),
      updatedAt: nowPast(),
    })
  );

  // Alice cannot claim Bob's transfer
  await assertFails(
    aliceDb.collection("users").doc(BOB).collection("incoming_transfers").doc("tx_1").update({
      status: "claimed",
      updatedAt: nowPast(),
    })
  );
  // Bob claims his own transfer
  await assertSucceeds(
    bobDb.collection("users").doc(BOB).collection("incoming_transfers").doc("tx_1").update({
      status: "claimed",
      updatedAt: nowPast(),
    })
  );
});

test("Matchmaking queue & room lifecycle strictly isolated to memberUids", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext("eve_uid").firestore();

  await assertSucceeds(aliceDb.collection("matchmaking_queue").doc(ALICE).set({
    uid: ALICE,
    fighterId: "LCH-AL01",
    username: "Alice",
    currentRank: "Novato",
    rankPoints: 0,
    status: "waiting",
    roomId: "",
    createdAt: nowPast(),
    updatedAt: nowPast(),
  }));

  await assertSucceeds(bobDb.collection("matchmaking_queue").where("status", "==", "waiting").get());
  await assertFails(bobDb.collection("matchmaking_queue").get());

  // Bob pairs with Alice and creates room
  await assertSucceeds(bobDb.collection("rooms").doc("rank_1").set({
    hostUid: BOB,
    guestUid: ALICE,
    memberUids: [BOB, ALICE],
    mode: "rank",
    status: "selecting",
    stageId: "dojo_1",
    hostName: "Bob",
    guestName: "Alice",
    hostFighterId: "LCH-BO01",
    guestFighterId: "LCH-AL01",
    hostRank: "Novato",
    guestRank: "Novato",
    hostCharId: "kelv",
    guestCharId: "tusu",
    hostReady: false,
    guestReady: false,
    hostHeartbeatMs: 1000,
    guestHeartbeatMs: 1000,
    roundNumber: 1,
    roundTimer: 60,
    hostRoundsWon: 0,
    guestRoundsWon: 0,
    winnerUid: "",
    createdAt: nowPast(),
    updatedAt: nowPast(),
  }));

  await assertSucceeds(bobDb.collection("matchmaking_queue").doc(ALICE).update({
    status: "matched",
    roomId: "rank_1",
    updatedAt: nowPast(),
  }));

  // Eve cannot read or mutate Alice & Bob's room
  await assertFails(eveDb.collection("rooms").doc("rank_1").get());
  await assertFails(eveDb.collection("rooms").doc("rank_1").update({ status: "cancelled", updatedAt: nowPast() }));

  // Alice can lock her own character
  await assertSucceeds(aliceDb.collection("rooms").doc("rank_1").update({
    guestCharId: "tusu",
    guestReady: true,
    updatedAt: nowPast(),
  }));

  // Alice cannot overwrite Bob's hostCharId
  await assertFails(aliceDb.collection("rooms").doc("rank_1").update({
    hostCharId: "kelv",
    updatedAt: nowPast(),
  }));
});

test("Private chat messages & leaderboard queries align with rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext("eve_uid").firestore();

  const convId = `${ALICE}_${BOB}`;
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("m1").set({
      senderUid: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "Buena pelea!",
      createdAt: nowPast(),
    })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").where("memberUids", "array-contains", BOB).get()
  );
  await assertFails(
    eveDb.collection("conversations").doc(convId).collection("messages").where("memberUids", "array-contains", "eve_uid").get()
  );

  // Leaderboard public read & owner write
  await assertSucceeds(aliceDb.collection("leaderboard").doc(ALICE).set({
    uid: ALICE,
    fighterId: "LCH-AL01",
    username: "Alice",
    currentRank: "Maestro",
    rankPoints: 10,
    maxRank: "Maestro",
    battlePoints: 5200,
    updatedAt: nowPast(),
  }));
  await assertSucceeds(bobDb.collection("leaderboard").orderBy("battlePoints", "desc").limit(100).get());
  await assertFails(bobDb.collection("leaderboard").doc(ALICE).update({ battlePoints: 99999, updatedAt: nowPast() }));
});
