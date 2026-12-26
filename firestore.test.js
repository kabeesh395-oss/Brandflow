const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_01";
const BOB_UID = "bob_other_02";
const BIZ_A = "biz_studio_alpha";
const BIZ_B = "biz_studio_beta";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

function futureTime(offsetMs = 60000) {
  return new Date(Date.now() + offsetMs);
}

function validBusinessPayload(ownerUid = ALICE_UID) {
  const ts = pastTime(5000);
  return {
    ownerUid,
    name: "Kovai Craft Roasters",
    industry: "Specialty Coffee",
    region: "IN-TN",
    automationMode: "APPROVAL_REQUIRED",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validBrandGuidelinePayload(ownerUid = ALICE_UID, businessId = BIZ_A) {
  return {
    ownerUid,
    businessId,
    tagline: "Small-batch Nilgiri roasts crafted daily",
    voiceTone: "Warm editorial craftsmanship",
    targetAudience: "Urban coffee lovers and cafe owners",
    primaryColorHex: "#242B6E",
    accentColorHex: "#E25845",
    contactLine: "hello@kovaicraft.example | +91 98400 00000",
    bannedPhrases: ["guaranteed", "cheapest"],
    updatedAt: pastTime(3000),
  };
}

function validDraftPayload(ownerUid = ALICE_UID, businessId = BIZ_A) {
  const ts = pastTime(4000);
  return {
    ownerUid,
    businessId,
    clientRequestId: "req_2026_pongal_01",
    title: "Pongal Morning Roast Feature",
    platformTarget: "INSTAGRAM",
    festivalId: "in_tn_pongal",
    headline: "Celebrate Pongal With Fresh Harvest Roast",
    caption: "Warm morning brews crafted in small batches for the harvest season.",
    ctaText: "Visit our roastery",
    hashtags: ["#Pongal", "#SpecialtyCoffee"],
    posterTemplateId: "FESTIVAL_RIBBON",
    status: "DRAFT",
    version: 1,
    providerModel: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validEventPayload(ownerUid = ALICE_UID, businessId = BIZ_A) {
  return {
    ownerUid,
    businessId,
    title: "Roastery Tasting Weekend",
    dateIso: "2026-12-20",
    country: "IN",
    state: "TN",
    language: "en",
    dateType: "FIXED_DATE",
    dateSource: "Owner Custom Calendar",
    verificationStatus: "VERIFIED_FIXED",
    businessRelevance: "Local retail footfall and tasting launch",
    category: "Store Launch",
    suggestedAngle: "Highlight origin story and limited tasting slots",
    createdAt: pastTime(2000),
  };
}

function validAuditPayload(
  ownerUid = ALICE_UID,
  businessId = BIZ_A,
  action = "DRAFT_CREATED"
) {
  return {
    ownerUid,
    businessId,
    actorUid: ownerUid,
    trustOrigin: "CLIENT_APPEND_ONLY",
    action,
    targetType: "DRAFT",
    targetId: "draft_01",
    toStatus: "DRAFT",
    draftVersion: 1,
    summary: "Created initial campaign draft",
    createdAt: pastTime(1500),
  };
}

async function seedBusiness(uid = ALICE_UID, businessId = BIZ_A) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(uid)
      .collection("businesses")
      .doc(businessId)
      .set(validBusinessPayload(uid));
  });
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

// =============================================================================
// 1. Unauthenticated Denial
// =============================================================================
test("Unauthenticated user cannot read or write any business tenant data", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("businesses").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_B)
      .set(validBusinessPayload(ALICE_UID))
  );
});

// =============================================================================
// 2. Owner Workspace CRUD & Cross-User Tenant Isolation
// =============================================================================
test("Owner can create, list, and update business workspace; cross-user reads/writes are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const bizRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses")
    .doc(BIZ_A);

  await assertSucceeds(bizRef.set(validBusinessPayload(ALICE_UID)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("businesses").get()
  );
  await assertSucceeds(
    bizRef.update({
      name: "Kovai Craft Studio",
      automationMode: "MANUAL",
      updatedAt: pastTime(1000),
    })
  );

  // Reject autonomous mode
  await assertFails(
    bizRef.update({
      automationMode: "AUTONOMOUS",
      updatedAt: pastTime(500),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    bizRef.update({
      isVerified: true,
      updatedAt: pastTime(500),
    })
  );

  // Reject future timestamp tampering
  await assertFails(
    bizRef.update({
      name: "Tampered Time",
      updatedAt: futureTime(),
    })
  );

  // Cross-user isolation: Bob cannot list, read, write, update, or delete Alice's tenant
  const bobViewOfAlice = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses");
  await assertFails(bobViewOfAlice.get());
  await assertFails(bobViewOfAlice.doc(BIZ_A).get());
  await assertFails(
    bobViewOfAlice.doc(BIZ_A).update({
      name: "Hijacked",
      updatedAt: pastTime(500),
    })
  );
  await assertFails(bobViewOfAlice.doc(BIZ_A).delete());
  await assertFails(
    bobViewOfAlice.doc("biz_injected").set(validBusinessPayload(BOB_UID))
  );
});

// =============================================================================
// 3. Brand Memory & Prohibition of Local content:// / file:// URIs
// =============================================================================
test("Brand Memory enforces businessId parity and rejects Android content:// or file:// URIs", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const brandRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses")
    .doc(BIZ_A)
    .collection("brand")
    .doc("guideline");

  await assertSucceeds(brandRef.set(validBrandGuidelinePayload(ALICE_UID, BIZ_A)));

  // Accept valid remote cloud asset references (non-content://, non-file://)
  await assertSucceeds(
    brandRef.update({
      remoteAssetId: "asset_cloud_001",
      remoteAssetProvider: "cloudflare_r2",
      remoteAssetObjectKey: "tenants/biz_studio_alpha/logo_v1.png",
      remoteAssetChecksumSha256: "a".repeat(64),
      updatedAt: pastTime(600),
    })
  );

  // Reject Photo Picker content:// URI in remoteAssetId
  await assertFails(
    brandRef.update({
      remoteAssetId: "content://media/picker/0/com.android.providers.media.photopicker/media/42",
      updatedAt: pastTime(500),
    })
  );

  // Reject file:// path in remoteAssetObjectKey
  await assertFails(
    brandRef.update({
      remoteAssetObjectKey: "file:///data/user/0/app/files/logo.png",
      updatedAt: pastTime(500),
    })
  );

  // Reject unallowed logoUri field
  await assertFails(
    brandRef.update({
      logoUri: "content://media/external/images/1",
      updatedAt: pastTime(500),
    })
  );

  // Cross-business mismatch: businessId field does not match document path
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("brand")
      .doc("guideline")
      .set(validBrandGuidelinePayload(ALICE_UID, BIZ_B))
  );
});

// =============================================================================
// 4. Universal Draft Concurrency, Approval State Machine & Cross-Business Isolation
// =============================================================================
test("Draft content edits and approval transitions enforce version++ and valid state graph", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const draftRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses")
    .doc(BIZ_A)
    .collection("drafts")
    .doc("draft_01");

  // Create valid draft at status=DRAFT, version=1
  await assertSucceeds(draftRef.set(validDraftPayload(ALICE_UID, BIZ_A)));

  // Reject creating draft directly as APPROVED
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("drafts")
      .doc("draft_skip")
      .set({
        ...validDraftPayload(ALICE_UID, BIZ_A),
        status: "APPROVED",
      })
  );

  // Reject cross-business draft write (businessId mismatch against path)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("drafts")
      .doc("draft_cross_biz")
      .set(validDraftPayload(ALICE_UID, BIZ_B))
  );

  // Content edit succeeds with version 1 -> 2
  await assertSucceeds(
    draftRef.update({
      headline: "Harvest Brews Ready For Pongal",
      version: 2,
      updatedAt: pastTime(1500),
    })
  );

  // Stale concurrent content edit (version stays 2 instead of 3) MUST FAIL
  await assertFails(
    draftRef.update({
      headline: "Stale Concurrent Edit",
      version: 2,
      updatedAt: pastTime(1000),
    })
  );

  // Unauthorized transition DRAFT -> APPROVED (skipping PENDING_APPROVAL) MUST FAIL
  await assertFails(
    draftRef.update({
      status: "APPROVED",
      version: 3,
      updatedAt: pastTime(1000),
    })
  );

  // Valid transition DRAFT -> PENDING_APPROVAL with version 2 -> 3
  await assertSucceeds(
    draftRef.update({
      status: "PENDING_APPROVAL",
      version: 3,
      updatedAt: pastTime(900),
    })
  );

  // Content edit while PENDING_APPROVAL MUST FAIL (locked for review)
  await assertFails(
    draftRef.update({
      headline: "Sneaky Edit During Review",
      version: 4,
      updatedAt: pastTime(800),
    })
  );

  // Stale approval request using old version=3 MUST FAIL
  await assertFails(
    draftRef.update({
      status: "APPROVED",
      reviewerNote: "Looks great",
      version: 3,
      updatedAt: pastTime(800),
    })
  );

  // Valid transition PENDING_APPROVAL -> APPROVED with version 3 -> 4
  await assertSucceeds(
    draftRef.update({
      status: "APPROVED",
      reviewerNote: "Verified brand copy and contact line",
      version: 4,
      updatedAt: pastTime(700),
    })
  );

  // Deleting an APPROVED draft MUST FAIL
  await assertFails(draftRef.delete());

  // Re-opening APPROVED -> CHANGES_REQUESTED with version 4 -> 5 succeeds
  await assertSucceeds(
    draftRef.update({
      status: "CHANGES_REQUESTED",
      reviewerNote: "Update date before resharing",
      version: 5,
      updatedAt: pastTime(500),
    })
  );
});

// =============================================================================
// 5. Append-Only Client Audit Logs (Trust Origin & Immutability)
// =============================================================================
test("Client audit logs enforce CLIENT_APPEND_ONLY, actorUid parity, and reject updates/deletes", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const logRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses")
    .doc(BIZ_A)
    .collection("auditLogs")
    .doc("log_01");

  await assertSucceeds(logRef.set(validAuditPayload(ALICE_UID, BIZ_A)));

  // Reject forging SERVER_VERIFIED trustOrigin from client SDK
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("auditLogs")
      .doc("log_forged")
      .set({
        ...validAuditPayload(ALICE_UID, BIZ_A),
        trustOrigin: "SERVER_VERIFIED",
      })
  );

  // Reject spoofing another actorUid
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("auditLogs")
      .doc("log_spoofed")
      .set({
        ...validAuditPayload(ALICE_UID, BIZ_A),
        actorUid: BOB_UID,
      })
  );

  // Immutability: even owner cannot update or delete an audit log entry
  await assertFails(logRef.update({ summary: "Rewritten history" }));
  await assertFails(logRef.delete());

  // Cross-user denial on audit logs
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("auditLogs")
      .get()
  );
});

// =============================================================================
// 6. Custom Marketing Events Validation
// =============================================================================
test("Marketing events enforce verification metadata and reject cross-business writes", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const eventRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("businesses")
    .doc(BIZ_A)
    .collection("events")
    .doc("evt_01");

  await assertSucceeds(eventRef.set(validEventPayload(ALICE_UID, BIZ_A)));
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("events")
      .get()
  );

  // Reject invalid date format
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("events")
      .doc("evt_bad_date")
      .set({
        ...validEventPayload(ALICE_UID, BIZ_A),
        dateIso: "12/20/2026",
      })
  );

  // Reject cross-business event write
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("businesses")
      .doc(BIZ_A)
      .collection("events")
      .doc("evt_cross_biz")
      .set(validEventPayload(ALICE_UID, BIZ_B))
  );
});

// All elements must match the Kotlin List<String> model, including later slots.
test("Brand phrases and draft hashtags validate every element on creates and edits", async () => {
  await seedBusiness(ALICE_UID, BIZ_A);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bizRef = aliceDb.collection("users").doc(ALICE_UID).collection("businesses").doc(BIZ_A);
  const brandRef = bizRef.collection("brand").doc("guideline");
  const draftRef = bizRef.collection("drafts").doc("draft_list_validation");
  const phrases = Array.from({ length: 20 }, (_, index) => "phrase " + index);
  const tags = Array.from({ length: 15 }, (_, index) => "#tag" + index);

  await assertFails(brandRef.set({ ...validBrandGuidelinePayload(), bannedPhrases: ["valid", 42] }));
  await assertSucceeds(brandRef.set({ ...validBrandGuidelinePayload(), bannedPhrases: phrases }));
  await assertFails(brandRef.update({ bannedPhrases: [...phrases.slice(0, 19), null], updatedAt: pastTime(1000) }));
  await assertFails(brandRef.update({ bannedPhrases: [...phrases, "extra"], updatedAt: pastTime(1000) }));
  await assertSucceeds(brandRef.update({ bannedPhrases: [], updatedAt: pastTime(1000) }));

  await assertFails(draftRef.set({ ...validDraftPayload(), hashtags: ["#valid", { text: "wrong type" }] }));
  await assertSucceeds(draftRef.set({ ...validDraftPayload(), hashtags: tags }));
  await assertFails(draftRef.update({ hashtags: [...tags.slice(0, 14), false], version: 2, updatedAt: pastTime(1000) }));
  await assertFails(draftRef.update({ hashtags: [...tags, "#extra"], version: 2, updatedAt: pastTime(1000) }));
  await assertSucceeds(draftRef.update({ hashtags: [], version: 2, updatedAt: pastTime(1000) }));
});
