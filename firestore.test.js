const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('/usr/local/lib/node_modules/@firebase/rules-unit-testing/dist/index.cjs.js');

const PROJECT_ID = 'gen-lang-client-0584214294';
const ADMIN_UID = 'admin-uid-1';
const USER1_UID = 'user-uid-1';
const USER2_UID = 'user-uid-2';
const VALID_SHA256 = 'a'.repeat(64);

let testEnv;

function validUserPayload(overrides = {}) {
  const nowMinus1s = new Date(Date.now() - 1000);
  return {
    userId: USER1_UID,
    username: 'JuanPerez',
    usernameKey: 'juanperez',
    phoneNumber: '+34600111222',
    phoneKey: '34600111222',
    googleEmail: 'juan@gmail.com',
    verificationStatus: 'PENDING_CODE',
    verified: false,
    verificationCodeHash: null,
    verificationAttempts: 0,
    verificationExpiresAtMs: 0,
    role: 'USER',
    appVersionCode: 1,
    createdAt: nowMinus1s,
    updatedAt: nowMinus1s,
    ...overrides,
  };
}

async function seedValidUser(uid, usernameKey, phoneKey, extra = {}) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const nowMinus1s = new Date(Date.now() - 1000);
    await db.doc(`phone_registry/${phoneKey}`).set({ userId: uid, createdAt: nowMinus1s });
    await db.doc(`username_registry/${usernameKey}`).set({ userId: uid, createdAt: nowMinus1s });
    await db.doc(`users/${uid}`).set(
      validUserPayload({
        userId: uid,
        username: usernameKey,
        usernameKey,
        phoneNumber: `+${phoneKey}`,
        phoneKey,
        ...extra,
      })
    );
  });
}

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync('firestore.rules', 'utf8'),
      host: '127.0.0.1',
      port: 8085,
    },
  });
});

test.afterEach(async () => {
  await testEnv.clearFirestore();
});

test.after(async () => {
  await testEnv.cleanup();
});

test('unauthenticated requests are denied across all collections', async () => {
  const unauthedDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthedDb.doc(`users/${USER1_UID}`).get());
  await assertFails(unauthedDb.collection('users').get());
  await assertFails(unauthedDb.doc('phone_registry/34600111222').get());
  await assertFails(unauthedDb.doc('username_registry/juanperez').get());
  await assertFails(unauthedDb.doc('app_config/settings').get());
  await assertFails(unauthedDb.doc('app_config/release').get());
});

test('atomic registration succeeds for unique phone and username and blocks duplicates', async () => {
  const db1 = testEnv.authenticatedContext(USER1_UID, {
    email: 'user1@gmail.com',
    email_verified: true,
  }).firestore();

  const nowMinus1s = new Date(Date.now() - 1000);
  const batch1 = db1.batch();
  batch1.set(db1.doc('phone_registry/34600111222'), { userId: USER1_UID, createdAt: nowMinus1s });
  batch1.set(db1.doc('username_registry/juanperez'), { userId: USER1_UID, createdAt: nowMinus1s });
  batch1.set(db1.doc(`users/${USER1_UID}`), validUserPayload());
  await assertSucceeds(batch1.commit());

  // Duplicate phone by another user must fail
  const db2 = testEnv.authenticatedContext(USER2_UID, {
    email: 'user2@gmail.com',
    email_verified: true,
  }).firestore();
  const batchDupPhone = db2.batch();
  batchDupPhone.set(db2.doc('phone_registry/34600111222'), { userId: USER2_UID, createdAt: nowMinus1s });
  batchDupPhone.set(db2.doc('username_registry/otrousuario'), { userId: USER2_UID, createdAt: nowMinus1s });
  batchDupPhone.set(
    db2.doc(`users/${USER2_UID}`),
    validUserPayload({
      userId: USER2_UID,
      username: 'OtroUsuario',
      usernameKey: 'otrousuario',
      googleEmail: 'user2@gmail.com',
    })
  );
  await assertFails(batchDupPhone.commit());

  // Duplicate username by another user must fail
  const batchDupUsername = db2.batch();
  batchDupUsername.set(db2.doc('phone_registry/34699888777'), { userId: USER2_UID, createdAt: nowMinus1s });
  batchDupUsername.set(db2.doc('username_registry/juanperez'), { userId: USER2_UID, createdAt: nowMinus1s });
  batchDupUsername.set(
    db2.doc(`users/${USER2_UID}`),
    validUserPayload({
      userId: USER2_UID,
      phoneNumber: '+34699888777',
      phoneKey: '34699888777',
      googleEmail: 'user2@gmail.com',
    })
  );
  await assertFails(batchDupUsername.commit());
});

test('non-admin cannot bypass registry reservation or spoof admin role or pre-verified state', async () => {
  const db1 = testEnv.authenticatedContext(USER1_UID, {
    email: 'user1@gmail.com',
    email_verified: true,
  }).firestore();

  // Direct write without registry entries must fail
  await assertFails(db1.doc(`users/${USER1_UID}`).set(validUserPayload()));

  const nowMinus1s = new Date(Date.now() - 1000);
  const batchSpoofAdmin = db1.batch();
  batchSpoofAdmin.set(db1.doc('phone_registry/34600111222'), { userId: USER1_UID, createdAt: nowMinus1s });
  batchSpoofAdmin.set(db1.doc('username_registry/juanperez'), { userId: USER1_UID, createdAt: nowMinus1s });
  batchSpoofAdmin.set(
    db1.doc(`users/${USER1_UID}`),
    validUserPayload({ role: 'ADMIN', verified: true, verificationStatus: 'VERIFIED' })
  );
  await assertFails(batchSpoofAdmin.commit());
});

test('cross-user PII reads and user listing by non-admins are denied', async () => {
  await seedValidUser(USER1_UID, 'juanperez', '34600111222');

  const db2 = testEnv.authenticatedContext(USER2_UID, {
    email: 'user2@gmail.com',
    email_verified: true,
  }).firestore();

  await assertFails(db2.doc(`users/${USER1_UID}`).get());
  await assertFails(db2.collection('users').get());

  // Spoofed admin with email_verified: false must fail
  const spoofAdmin = testEnv.authenticatedContext('spoof-uid', {
    email: 'juancarlosgd@live.com',
    email_verified: false,
  }).firestore();
  await assertFails(spoofAdmin.collection('users').get());
});

test('OTP verification enforces issued hash, attempt limits, and block lock', async () => {
  await seedValidUser(USER1_UID, 'juanperez', '34600111222', {
    verificationStatus: 'PENDING_CODE',
    verified: false,
    verificationCodeHash: null,
  });

  const userDb = testEnv.authenticatedContext(USER1_UID, {
    email: 'user1@gmail.com',
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: 'juancarlosgd@live.com',
    email_verified: true,
  }).firestore();

  // Cannot self-verify from PENDING_CODE without an active code hash
  await assertFails(
    userDb.doc(`users/${USER1_UID}`).update({
      verified: true,
      verificationStatus: 'VERIFIED',
      verificationCodeHash: null,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin issues WhatsApp code hash
  await assertSucceeds(
    adminDb.doc(`users/${USER1_UID}`).update({
      verificationStatus: 'CODE_SENT',
      verificationCodeHash: VALID_SHA256,
      verificationAttempts: 0,
      verificationExpiresAtMs: Date.now() + 3600000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner logs 1 failed attempt
  await assertSucceeds(
    userDb.doc(`users/${USER1_UID}`).update({
      verificationAttempts: 1,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Owner completes verification
  await assertSucceeds(
    userDb.doc(`users/${USER1_UID}`).update({
      verified: true,
      verificationStatus: 'VERIFIED',
      verificationCodeHash: null,
      verificationAttempts: 0,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Admin blocks another user; blocked user cannot self-update
  await seedValidUser(USER2_UID, 'bloqueado', '34600222333', {
    verificationStatus: 'BLOCKED',
    verified: false,
  });
  const blockedDb = testEnv.authenticatedContext(USER2_UID, {
    email: 'user2@gmail.com',
    email_verified: true,
  }).firestore();
  await assertFails(
    blockedDb.doc(`users/${USER2_UID}`).update({
      verificationStatus: 'CODE_SENT',
      verificationCodeHash: VALID_SHA256,
      verificationAttempts: 0,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test('app_config settings and releases allow admin writes with HTTPS validation and deny non-admin writes', async () => {
  const userDb = testEnv.authenticatedContext(USER1_UID, {
    email: 'user1@gmail.com',
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: 'juancarlosgd@live.com',
    email_verified: true,
  }).firestore();

  const nowMinus1s = new Date(Date.now() - 1000);

  // Non-admin cannot lock/unlock tables or publish releases
  await assertFails(
    userDb.doc('app_config/settings').set({
      tablesLocked: false,
      lockMessage: 'hack',
      updatedBy: USER1_UID,
      updatedAt: nowMinus1s,
    })
  );
  await assertFails(
    userDb.doc('app_config/release').set({
      latestVersionCode: 2,
      latestVersionName: '2.0',
      releaseNotes: 'test',
      downloadUrl: 'https://example.com/app.apk',
      mandatoryUpdate: false,
      updatedBy: USER1_UID,
      updatedAt: nowMinus1s,
    })
  );

  // Admin can update settings (including HTTPS WhatsApp group URL) and release with https:// URL
  await assertSucceeds(
    adminDb.doc('app_config/settings').set({
      tablesLocked: true,
      lockMessage: 'Tablas bloqueadas por el administrador.',
      whatsappGroupUrl: 'https://chat.whatsapp.com/AbCdEfGhIjKlMnOpQrStUv',
      updatedBy: ADMIN_UID,
      updatedAt: nowMinus1s,
    })
  );
  // Invalid non-HTTPS whatsappGroupUrl is rejected even for admin
  await assertFails(
    adminDb.doc('app_config/settings').set({
      tablesLocked: true,
      lockMessage: 'Tablas bloqueadas.',
      whatsappGroupUrl: 'http://chat.whatsapp.com/insecure',
      updatedBy: ADMIN_UID,
      updatedAt: nowMinus1s,
    })
  );
  await assertSucceeds(
    adminDb.doc('app_config/release').set({
      latestVersionCode: 2,
      latestVersionName: '1.1',
      releaseNotes: 'Actualización de convenio y mejoras.',
      downloadUrl: 'https://example.com/nominapro-v1.1.apk',
      mandatoryUpdate: false,
      updatedBy: ADMIN_UID,
      updatedAt: nowMinus1s,
    })
  );

  // Non-https downloadUrl is rejected even for admin
  await assertFails(
    adminDb.doc('app_config/release').set({
      latestVersionCode: 3,
      latestVersionName: '1.2',
      releaseNotes: 'Insecure url',
      downloadUrl: 'http://example.com/insecure.apk',
      mandatoryUpdate: false,
      updatedBy: ADMIN_UID,
      updatedAt: nowMinus1s,
    })
  );

  // Authenticated user can read settings and release
  await assertSucceeds(userDb.doc('app_config/settings').get());
  await assertSucceeds(userDb.doc('app_config/release').get());
  // Registry docs cannot be modified once created
  await assertFails(userDb.doc('phone_registry/34600111222').update({ userId: USER2_UID }));
});
