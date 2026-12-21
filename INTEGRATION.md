# VoltLink — scooter engine integration

This adds the real connect/install engine to VoltLink, ported from the GPL-3.0
project **ola-s1-mods** (https://github.com/Asjohn720/ola-s1-mods).

## What it actually does
VoltLink talks **only to the scooter's Android infotainment head unit**, over your
own Wi-Fi hotspot, using the unauthenticated root diagnostics service the unit
exposes on **TCP port 50005**. With it VoltLink can:
- auto-discover the scooter on the hotspot and connect;
- authorise a wireless-ADB key in RAM;
- sideload the bundled mod apps (SmartBall floating nav, Android Auto head unit);
- launch/uninstall apps, read RAM/model/MoveOS, take a screenshot, run root shell.

It does **not** touch vehicle firmware, the motor controller, BMS, throttle,
braking, or any CAN / vehicle-control bus, and it can't lock/unlock the scooter or
open the boot — those buttons now say so instead of faking success. Changes are
reversible with a vehicle restart.

## ⚠️ Licensing — you must decide this
ola-s1-mods is **GPL-3.0**. Because VoltLink now includes its code, the whole app
is a derivative work: to distribute any build you must license **all of VoltLink
under GPL-3.0** and make the **complete source** available to recipients. A LICENSE
(GPL-3.0) and NOTICE have been added. You can't keep VoltLink closed-source while
shipping this.

## Files added / changed
- `app/src/main/java/com/voltlink/companion/scooter/**` — the engine (grpc, adb, discovery, model)
- `app/src/main/java/com/voltlink/companion/MainActivity.kt` — scooter methods on the `VoltLink` JS bridge
- `app/src/main/assets/index.html` — real `runScan` / `runInstall` / mod install; honest lock/unlock/boot
- `app/src/main/assets/mods/*.apk` — bundled SmartBall + Android Auto
- `app/build.gradle.kts` — dadb, grpc-okhttp, grpc-stub, coroutines
- `app/src/main/AndroidManifest.xml` — location / nearby-wifi / multicast permissions
- `LICENSE`, `NOTICE`

## JS bridge API (all async; results arrive via `window.__voltlink(type, payload)`)
`VoltLink.scooterScan()`, `scooterConnect(ip)`, `scooterTest(ip)`,
`scooterRunSetup(jsonIds)`, `scooterInstallMod(id)`, `scooterLaunch(pkg)`,
`scooterUninstall(pkg)`, `scooterRam()`, `scooterInfo()`, `scooterScreenshot()`,
`scooterShell(cmd)`, `scooterDisconnect()`. Live `[*]/[+]/[!]` log lines stream as
`type:"log"`. Mod ids: `balls`, `android_auto`.

## Not wired (by design)
- "Install any app / sideload" from an arbitrary phone APK needs an Android file
  picker (Storage Access Framework) — the hook is there, the picker isn't built.
- `musicmod` was dropped: no APK for it was present in the sources you provided.

## Build
Codemagic picks up the new deps automatically on push. Requires internet at build
time for dadb + grpc artifacts (already on mavenCentral, which your settings use).

## Vehicle lock / unlock / boot
These are handled by the official **Ola Electric** app (com.olaelectric.companion):
the lock/unlock/boot buttons call `VoltLink.openOfficialApp()`, which opens that app
(or its Play listing if not installed). VoltLink never drives the vehicle control bus.
A `<queries>` entry for the package is in the manifest so detection works on Android 11+.

## Option B — live telemetry
`VoltLink.scooterTelemetry()` reads SOC / range / odometer / pack temp from the head
unit and fills the Home screen; unconfirmed values render as "—" (never faked).
`VoltLink.scooterTelemetryDump()` returns the raw Ola service data so the exact keys
for a given MoveOS build can be confirmed (Tools - Dump telemetry sources).
