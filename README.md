# VoltLink — S1 Companion (APK)

A real, buildable Android app that packages the VoltLink UI. Every screen you
reviewed lives offline in `app/src/main/assets/index.html` and renders in a
WebView. Push to GitHub → Codemagic builds an installable `.apk`.

> **Scope note:** This repo is the **app + UI + build pipeline**. It does **not**
> include any scooter-control code (ADB access, CAN commands). Those are yours to
> implement in the native layer — see "Wiring the scooter engine" below.

---

## 1. Put it on GitHub

```bash
cd voltlink-app
git init
git add .
git commit -m "VoltLink app shell + Codemagic"
git branch -M main
git remote add origin https://github.com/<you>/voltlink-app.git
git push -u origin main
```

## 2. Build the APK with Codemagic

1. Go to **codemagic.io** → sign in with GitHub → **Add application**.
2. Pick the `voltlink-app` repo. Codemagic auto-detects `codemagic.yaml`.
3. Open `codemagic.yaml` and change the notification email (`you@example.com`).
4. Click **Start new build** → workflow **VoltLink APK**.
5. When it finishes, download the artifact: `app-debug.apk`.
   (It's also emailed to you, and every push to `main` rebuilds automatically.)

That APK is debug-signed — fine for sideloading onto any phone right now.

## 3. Make it "live" on your server (APK only)

Host the file so people can download/install it:

```
# copy the built apk to your server web root
scp app-debug.apk user@yourserver:/var/www/html/downloads/voltlink.apk
```

- Serve over **HTTPS** with MIME type `application/vnd.android.package-archive`.
- Share the link, e.g. `https://yourserver.com/downloads/voltlink.apk`.
- Users tap it on Android → allow "Install unknown apps" → installed.
- Optional: a tiny `version.json` on the server lets the app check for updates:
  ```json
  { "versionCode": 1, "versionName": "1.0", "url": "https://.../voltlink.apk" }
  ```

### Auto-publish from Codemagic to your server (optional)
Add this after the build step in `codemagic.yaml` (store the SSH key as an
encrypted env var in Codemagic, **never** commit it):

```yaml
      - name: Upload to server
        script: |
          scp -o StrictHostKeyChecking=no \
            app/build/outputs/apk/debug/app-debug.apk \
            $SERVER_USER@$SERVER_HOST:/var/www/html/downloads/voltlink.apk
```

---

## 4. Release signing (when you want a proper release APK)

```bash
keytool -genkey -v -keystore voltlink.jks -keyalg RSA -keysize 2048 \
  -validity 10000 -alias voltlink
```

Create `key.properties` (git-ignored):

```
storeFile=voltlink.jks
storePassword=******
keyAlias=voltlink
keyPassword=******
```

Then uncomment the `signingConfigs` block in `app/build.gradle.kts` and the
release lines in `codemagic.yaml`. In Codemagic, upload the keystore under
**Code signing identities** and reference it instead of committing the `.jks`.

---

## 5. Wiring the scooter engine (your part)

The UI calls native code through a JS bridge. In `MainActivity.kt`:

```kotlin
webView.addJavascriptInterface(ScooterBridge(this), "Scooter")
```

Then from the page you'd call e.g. `window.Scooter.connect()`,
`window.Scooter.lock()`, `window.Scooter.installApk(path)`.

You implement `ScooterBridge` with your own connection + command logic. Keep in
mind: it actuates a real vehicle, so gate physical actions behind the biometric
prompt, confirm before Boot/Unlock, and keep the Factory-Default reset path.

---

## Project layout

```
voltlink-app/
├─ codemagic.yaml              # CI: builds the APK
├─ settings.gradle.kts
├─ build.gradle.kts
├─ app/
│  ├─ build.gradle.kts
│  └─ src/main/
│     ├─ AndroidManifest.xml
│     ├─ assets/index.html     # the full VoltLink UI (all screens)
│     ├─ java/com/voltlink/companion/MainActivity.kt
│     └─ res/…                 # theme, strings, launcher icon
└─ README.md
```

Unofficial. Not affiliated with, endorsed by, or supported by Ola Electric.
"Ola" and "MoveOS" are trademarks of their respective owner.
