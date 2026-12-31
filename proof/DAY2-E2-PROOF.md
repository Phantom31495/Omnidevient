# OMNIDEVIENT — DAY 2 · E2 BROKER PROOF (2026-11-25, Q49 law)

## The organ
Omnidevient's OWN broker, grown from the studied Shizuku mechanism
(lane-e2), beside Shizuku+ — which stays installed and untouched.
New code, truly zero: `src/broker/BrokerServer.kt` (the privileged
half), `BrokerProvider.kt` (the binder channel), `BrokerClient.kt`
(the client), `BrokerLane.kt` (the rung-B lane E3 executes through).

- Own descriptor `com.zachery.omnidevient.broker.IBroker`, own
  permission name, own provider authority — never Shizuku's names.
- Server: a `main()` in the same APK, started by the app_process
  route inside a shell; runs as shell (2000). The manager app never
  holds privilege.
- Binder distribution: the server deposits its binder INTO the app
  through the app's own exported provider (deposit accepted only
  from uid 0/2000), via ActivityManager's getContentProviderExternal
  channel; it re-deposits every 20 s so an app-process restart
  heals itself. The client links to death — server death clears
  the lane honestly.
- Attach (transact 14): the server verifies the named package
  belongs to the calling UID via IPackageManager.getPackageUid
  before granting; in this fitting only the manager package itself
  may attach (E2 serves the being first, per the study).

## Build + install
- `./build.sh` GATE PASS -> `build/omnidevient-v0.2.0.apk` (758,240 B),
  installed via rish `pm install -r` from /data/local/tmp -> Success.
- One real defect found and fixed during fitting: the first deposit
  route (system Context -> createPackageContext -> resolver.call)
  threw InvocationTargetException every cycle; replaced with the
  ActivityManager provider channel the studied mechanism uses, with
  the root cause logged. Deposit then landed first cycle.

## Device evidence
Server start (rish): `CLASSPATH=/data/local/tmp/omnidevient-day2.apk
app_process /system/bin com.zachery.omnidevient.broker.BrokerServer`
- `ps -A`: pid 25242, uid 2000, name `omnidevient_broker`.
- Logcat: "broker binder deposited by uid 2000, server pid 25242";
  "attach pkg=com.zachery.omnidevient uid=10632 verified=true granted=true".
- Probe (`probe/e2.json`, read back via rish):
  binderPresent=true, alive=true, serverPid=25242,
  attachedGranted=true, serverUid=2000 (read live from the server).

## DIFFERENTIAL PROOF — same commands, both brokers
Command 1: `id`
- Via Shizuku+ rish: `uid=2000(shell) gid=2000(shell) groups=2000(shell),1004(input),1007(log),1011(adb),1015(sdcard_rw),1028(sdcard_r),1078(ext_data_rw),1079(ext_obb_rw),3001(net_bt_admin),3002(net_bt),3003(inet),3006(net_bw_stats),3009(readproc),3011(uhid),3012(readtracefs) context=u:r:shell:s0`
- Via Omnidevient's broker: **byte-identical string**, exit 0.
Command 2: `settings get secure enabled_accessibility_services`
- Via rish: `com.zachery.ziggyassist/...ScreenAwareService:org.autojs.autojs6/...AccessibilityServiceUsher:com.kilon.agentvscreen/...VScreenAccessibilityService`
- Via Omnidevient's broker: **identical string**, exit 0.

## The lane carries real work (E3 re-test through the own broker)
E3 probe re-fired after E2 fitted — B1 now executes end-to-end
through Omnidevient's own broker (no rish in the path):
- apply OK (exit=0) · readback OK value='day2-e3' · revert OK (exit=0)
- validate OK: readback matched, key gone after revert.

## Crash buffer
`logcat -b crash -d | grep -ci omnidevient` -> 0 after all installs.

## Self-start leg (libadb-android) — FITTED later in this session; state NO_ENDPOINT

(An earlier draft of this section said the artifact "is not vendored anywhere
on disk (searched)" — that was wrong; the disk search had not finished. The
leg was then fitted in builds 4–5, same session.)

- **Artifacts (provenance):** libadb-android 3.1.1 jar, spake2-android 2.2.1
  AAR (classes.jar + `jni/arm64-v8a/libspake2.so`), bcprov 1.78.1, androidx
  annotation 1.8.1 — from `~/workspace/works/projects/quest-commander/libs/raw/`
  (official Maven artifacts, Apache-2.0), vendored into this project's
  `libs/`. Source zip also on disk in the documentation library
  (`files/tools/libadb-android-3.1.1-source.zip`).
- **Code:** `src/broker/SelfStart.kt` — `OmniAdbManager`
  (AbsAdbConnectionManager) with its own RSA-2048 keypair + self-signed
  cert persisted in the app's private files (`adb/private.key`,
  `adb/cert.der`); `SelfStart.runProbe` discovers the
  `_adb-tls-connect._tcp` endpoint via AdbMdns (8 s bound, multicast lock
  held) and attempts the connection; `issueStarter()` issues the broker
  starter through an established connection (reachable only after
  pairing); `pair()` kept for the face.
- **Certificate generation — two routes failed on evidence, third taken:**
  (1) BouncyCastle's cert builders live in bcpkix, not vendored;
  (2) the platform's `android.sun.security.x509` factory (the libadb
  reference app's route) threw
  `ClassNotFoundException: android.sun.security.x509.KeyIdentifier` on
  this device (logcat 2026-11-25 18:44). Taken: the v3 TBSCertificate is
  encoded directly as DER in SelfStart.kt (no dependency), signed
  SHA512withRSA, 10-year validity (the reference app's 1-day expiry
  would silently kill the leg — deliberate deviation).
- **Build:** kotlinc classpath + d8 inputs extended with the vendored
  jars; the packager adds `lib/arm64-v8a/libspake2.so` STORED,
  4096-aligned. apk-build-gate PASS — elf16k clean, dexdef 5,429
  classes, preflight PASS.
- **Device evidence** (`probe/e2-selfstart.json`, broadcast
  `com.zachery.omnidevient.probe.E2S`, read back via rish):
  - Run 1: `keyGeneratedThisRun:true`,
    `certFingerprint:6976ba7f5e63b198a0a2c250fbcede95`,
    `state:NO_ENDPOINT` — identity generated ON THE PHONE, persisted.
  - Run 2: `keyGeneratedThisRun:false`, **same fingerprint** —
    persistence proven.
  - NO_ENDPOINT is the true state: wireless-debugging TLS is off on
    this phone (the standing adbd is the classic port-5555 endpoint,
    not TLS), so no `_adb-tls-connect` service is advertised.
- **What remains his:** the first pairing — Android requires the
  pairing code from the phone's Wireless Debugging screen, a platform
  consent act that cannot be done headlessly. Until he pairs once
  (with wireless debugging TLS on), the leg reports NO_ENDPOINT /
  NOT_PAIRED honestly and the broker keeps starting through the
  standing shell route. The leg — engine, identity, discovery,
  starter-issuing code — is fitted and device-proven up to that
  consent boundary.

## Also not fitted in this organ (recorded honestly)
- External-client consent flow: attach currently admits only the
  manager package; the manager-face consent activity for future
  client apps is a later fitting, by design.

## Operations note (final-build regression, same session)
Reinstalling the app kills its process, which carries the provider —
the server's binder deposit dies with it and only heals when the new
provider instance is created and the server's 20 s re-deposit lands.
At the final regression the deposit had lapsed; the remedy was a
server restart (`~/start-broker.sh` on the phone), after which
exactly one server (pid 22315, uid 2000) held a live deposit, attach
granted, exec verified. Standing rule from this: after any reinstall,
restart the broker server and re-probe before trusting the lane.

## Verdict: E2 PROVEN (differential passed — same uid, same result; Shizuku+ untouched)
