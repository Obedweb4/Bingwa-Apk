# Bingwa Bridge (Android)

Runs on the phone whose SIM is your Bingwa-registered Till line.

1. Forwards M-PESA Till SMS to `POST /api/bridge/sms`.
2. Polls `GET /api/bridge/next` every 5 seconds for a paid order.
3. Dials the order's USSD code (one order at a time) and reads the reply.
4. Reports the outcome to `POST /api/bridge/result`.

## Get the APK
Push this folder and `.github/workflows/android-bridge-apk.yml` to GitHub. Open the repo's
Actions tab, run "Build Android bridge APK", then download `bingwa-bridge-apk` from the run.
Unzip it and install `app-debug.apk` on the phone.

## Set up on the phone
1. Android 13+: Settings > Apps > Bingwa Bridge > menu (three dots) > **Allow restricted settings**
   (needed for sideloaded apps to receive SMS).
2. Open the app, enter the site URL and the bridge secret.
3. Tap the four buttons in order: permissions, background running, test, start.
4. Keep the phone charged and the SIM funded.

## Safety built in
- Dials only codes that start with the allowed prefix (default `*180*`) and look like `*digits*#`.
- Dials each order at most once, so a retry can never double-deliver.
  Only a USSD request that never left the phone can be retried.
- Failed or unclear deliveries are reported to the server and show in /admin for manual handling.
- HTTPS only. The secret is stored in the app's private storage and never written to the log.
