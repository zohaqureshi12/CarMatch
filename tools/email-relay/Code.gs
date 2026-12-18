// CarMatch email relay, a Google Apps Script web app. It can only send one thing: a verification code.
// The secret is never in this file. It is in Project Settings > Script Properties: RELAY_SECRET.
//
// Request (POST, JSON):  {"secret": "...", "to": "user@example.com", "code": "123456"}
//                        {"secret": "...", "action": "health"}
// Answer:                {"ok": true|false, "code": "SENT", "message": "..."}
const MAX_BODY_CHARS = 2000;
// Exactly one plain address: no spaces, commas, line breaks or <>.
const ADDRESS = /^[A-Za-z0-9.!#$%&'*+\/=?^_`{|}~-]+@[A-Za-z0-9.-]+$/;
const SIX_DIGITS = /^[0-9]{6}$/;

function doPost(e) {
  try {
    return reply(handle(e));
  } catch (err) {
    console.error(err); // only visible to the script owner, under Executions
    return reply(fail('INTERNAL', 'Unexpected error in the relay.'));
  }
}

// Lets you check in a browser that the deployment is public. Reveals nothing.
function doGet() {
  return reply({ ok: true, code: 'ALIVE', message: 'CarMatch relay. Use POST.' });
}

function handle(e) {
  const raw = e && e.postData ? e.postData.contents : '';
  if (!raw) return fail('BAD_REQUEST', 'Empty body.');
  if (raw.length > MAX_BODY_CHARS) return fail('TOO_LARGE', 'Body is too large.');

  let data;
  try {
    data = JSON.parse(raw);
  } catch (err) {
    return fail('BAD_REQUEST', 'Body is not valid JSON.');
  }
  if (!data || typeof data !== 'object') return fail('BAD_REQUEST', 'Body must be a JSON object.');

  const secret = PropertiesService.getScriptProperties().getProperty('RELAY_SECRET');
  if (!secret || secret.length < 32) return fail('NOT_CONFIGURED', 'RELAY_SECRET is missing or too short.');
  if (data.secret !== secret) return fail('AUTH_FAILED', 'Wrong or missing secret.');

  if (data.action === 'health') {
    return {
      ok: true,
      code: 'HEALTHY',
      message: 'Relay is working.',
      remainingQuota: MailApp.getRemainingDailyQuota()
    };
  }
  if (data.action !== undefined) return fail('BAD_REQUEST', 'Unknown action.');

  if (typeof data.to !== 'string' || data.to.length > 254 || !ADDRESS.test(data.to)) {
    return fail('INVALID_RECIPIENT', 'The recipient must be one plain email address.');
  }
  if (typeof data.code !== 'string' || !SIX_DIGITS.test(data.code)) {
    return fail('INVALID_CODE', 'The code must be exactly 6 digits.');
  }
  if (MailApp.getRemainingDailyQuota() < 1) {
    return fail('QUOTA_EXCEEDED', 'Daily email quota is used up.');
  }

  MailApp.sendEmail({
    to: data.to,
    subject: 'CarMatch - Verify Your Email',
    body: textBody(data.code),
    htmlBody: htmlBody(data.code),
    name: 'CarMatch'
  });
  return { ok: true, code: 'SENT', message: 'Email accepted.' };
}

// No links or images: they make spam filters suspicious.
function textBody(code) {
  return [
    'Welcome to CarMatch!',
    '',
    'Your verification code is: ' + code,
    '',
    'This code expires in 10 minutes.',
    '',
    "If you didn't create a CarMatch account, please ignore this email."
  ].join('\n');
}

function htmlBody(code) {
  return [
    '<div style="font-family: Arial, sans-serif; color: #222222;">',
    '<h2>Welcome to CarMatch!</h2>',
    '<p>Your verification code is:</p>',
    '<p style="font-size: 28px; font-weight: bold; letter-spacing: 4px;">' + code + '</p>',
    '<p>This code expires in 10 minutes.</p>',
    '<p style="color: #666666;">If you didn\'t create a CarMatch account, please ignore this email.</p>',
    '</div>'
  ].join('\n');
}

function fail(code, message) {
  return { ok: false, code: code, message: message };
}

function reply(result) {
  return ContentService.createTextOutput(JSON.stringify(result))
      .setMimeType(ContentService.MimeType.JSON);
}

// Run this once from the editor. It asks for permission and sends nothing.
function checkSetup() {
  const secret = PropertiesService.getScriptProperties().getProperty('RELAY_SECRET');
  console.log('Secret set: ' + Boolean(secret && secret.length >= 32));
  console.log('Emails left today: ' + MailApp.getRemainingDailyQuota());
}
