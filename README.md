# Shake Shot

Shake your Android phone to send a screenshot to your PC's browser.

## Use it
1. Install the APK and open Shake Shot.
2. Enter the server address (may already be filled in).
3. Tap **Send my PC link**, send it to yourself, and open it on your PC.
4. Tap **Start shake capture**, allow screen capture, then shake.

Keep your link private: anyone who has it can see your shots.

## USB
Needs Node.js and adb on your PC, and USB debugging on the phone.

    adb reverse tcp:3000 tcp:3000
    node server/server.js

Open the USB page shown in the app.

## Internet
Host `server/server.js` anywhere that keeps a Node process running, with https. One server serves everyone.
Whoever runs it can technically see the screenshots that pass through, so only use a server you trust.

## Build the APK
Every push to `main` builds it: GitHub repo, **Actions**, latest run, **shake-shot-apk**.
To pre-fill your server address, add a repository variable `SERVER_URL`
(Settings, Secrets and variables, Actions, Variables).
# Shake-Shot
