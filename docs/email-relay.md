# Email relay

Back to the [README](../README.md)

Verification emails are sent by a small Google Apps Script, [`tools/email-relay/Code.gs`](../tools/email-relay/Code.gs), that runs in a dedicated Gmail account. The app calls it over HTTPS because Render's free tier blocks SMTP.

## How it works

1. `register` or `resend-otp` saves a 6-digit code and answers at once. The email is sent on a background thread.
2. The app posts the address, the code and a shared secret to the script. The wording of the email is in the script, so the relay cannot be used to send anything else.
3. Apps Script answers with a redirect. The app follows it only to Google's result server, and without the secret.
4. Timeouts and Google errors are retried, 3 attempts in total. Other errors are not, because they would fail again.

The relay URL, the secret and the code are never logged. Addresses are masked.

## Setup

1. In Google Apps Script, signed in to that Gmail account, create a project and paste in `Code.gs`.
2. In **Project Settings > Script Properties**, add `RELAY_SECRET` with a random value of 32 characters or more.
3. Run `checkSetup` once and allow it to send email.
4. **Deploy > New deployment > Web app**, execute as **Me**, access **Anyone**. Copy the URL that ends in `/exec`.
5. Set `EMAIL_RELAY_URL` to that URL and `EMAIL_RELAY_SECRET` to the same secret. The app does not start if the URL has a different form or the secret is shorter than 32 characters.

To change the script later without changing the URL: **Deploy > Manage deployments > Edit > Version: New version**. To change the secret, update the script property and `EMAIL_RELAY_SECRET` together.

## Log codes

At startup the app asks the relay for its status, without sending an email. The log shows `RELAY_OK` with the number of emails left today, or the reason it failed:

| Search the log for | Meaning |
|---|---|
| `RELAY_AUTH_FAILED` | `EMAIL_RELAY_SECRET` and `RELAY_SECRET` are different |
| `RELAY_QUOTA_EXCEEDED` | No emails left today |
| `RELAY_QUOTA_LOW` | Fewer than 20 emails left at startup |
| `RELAY_NOT_CONFIGURED` | `RELAY_SECRET` is missing or too short |
| `RELAY_REJECTED` | The script refused the request, the address or the code |
| `RELAY_BAD_DEPLOYMENT` | Wrong URL, access is not "Anyone", or an old script version |
| `RELAY_UNAVAILABLE` | Timeout or Google error, after 3 attempts when sending |
| `EMAIL_QUEUE_FULL` | More than 50 emails waiting, one was dropped |
| `EMAIL_UNEXPECTED_ERROR` | Any other error while sending |
