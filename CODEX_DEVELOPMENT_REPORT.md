# Torrent development report

## Executive summary

The audit began with a read-only review of Gemini's handover, project documentation, Git history and working changes, Android code and resources, both sketches, and the repository Firebase rules. The owner-reported root station registry is technically consistent with the firmware and repository rules. The checked-in ESP8266 sketch still used placeholder Firebase connection values, which would prevent that source build from publishing. The configuration of the board already in the field could not be determined.

The changes cover ESP8266 connection setup, candidate station authorization rules, Android foreground monitoring, analytics, history parsing, PAGASA navigation, weather retries, evacuation sorting, and the Muntinlupa hotline. Production work was restricted to read attempts against `finalfirebase-45c72`.

## Existing solutions verified and preserved

- **Station registry and publishing contract.** `/AuthorizedStations/ST001/uid` at the database root is the right lookup for the checked-in rule. The ESP8266 uses Firebase email/password authentication. Its ID token carries the Auth UID regardless of the email string. The `ST001` paths target Putatan, while `ST002` is Alabang. The firmware keeps its atomic `Current` payload, server timestamp, push-keyed history, and `NO_DATA` sentinel. The Uno sketch keeps its 9600-baud serial protocol, LCD, LEDs, buzzer, and sensor error handling. [Firebase rule conditions](https://firebase.google.com/docs/database/security/rules-conditions)
- **Android station handling.** Dashboard, analytics, and the live service derive flood status from the level. The thresholds are SAFE through 50 cm, WARNING above 50 through 70 cm, and DANGER above 70 cm. The station feed attaches to permitted leaf paths after authentication and expires quiet readings after 60 seconds. All Locations reports the highest fresh reading and identifies its station. Offline readings remain neutral, and citywide analytics uses one station's history at a time.
- **Existing features.** Gemini-era package structure and navigation were retained, along with history filters, chart threshold padding, local guidance, offline shelter data and search, hotline dialer intents, weather and PAGASA integration, and the FCM receiver. Package structure, UI layout, and the Uno implementation were reviewed in source.
- **Working tree.** The pre-existing deletion of `Compress ZIP.zip` and untracked `Torrent file.zip` were preserved. The ignored station header and weather secrets were left untouched.

## Problems discovered and modifications

| Modified file | Before | After and reason |
| --- | --- | --- |
| `ESP8266/FirebaseCommunication/esp12e/esp12e.ino` | Firebase URL and API key were placeholders. Firebase readiness was serviced only on valid serial frames. A periodic write and a danger transition could add two history records for one sample. | Uses the `finalfirebase-45c72` RTDB URL and a local `FIREBASE_API_KEY`, with a serial diagnostic for incomplete setup and token status. Polls Firebase readiness even when serial is idle. One successful current write can trigger one history append, counted toward the ten-minute interval. |
| `database.rules.json` | A station email match alone granted a write to that station, independent of the registry UID. | Candidate rules authorize a matching root registry UID or existing admin claim. Provisioned UID-based station writers keep their existing paths. Email-only writers need mappings before deployment. |
| `app/src/main/AndroidManifest.xml` | The exported dashboard accepted station-selection extras. | Only internal launches reach the dashboard. The launcher and app-created notification intents still use their existing entry points. |
| `app/src/main/java/com/example/mainpage/services/BootReceiver.java` and `FloodMonitorService.java` | Boot attempted to start a `dataSync` service on Android 15. The service lacked its timeout callback and could schedule a restart after task removal. | Android 15 skips the blocked boot start and task-removal alarm. The timeout callback promptly stops the service. Weather scheduling still runs on boot. [Android 15 foreground service requirements](https://developer.android.com/about/versions/15/behavior-changes-15) |
| `app/src/main/java/com/example/mainpage/services/WeatherMonitoringWorker.java` | Missing or rejected OpenWeatherMap credentials put periodic work into retry backoff. | PAGASA runs first. Missing credentials and HTTP 401/403 return to the regular schedule. Transient failures retain retries. |
| `app/src/main/java/com/example/mainpage/helpers/FloodStatusHelper.java` and `app/src/test/java/com/example/mainpage/FloodStatusHelperTest.java` | Legacy date formats accepted impossible dates and trailing characters. | Strict full-string parsing retains valid legacy dates and the existing numeric timestamp support. Regression coverage exercises both invalid cases and a valid leap day. |
| `app/src/main/java/com/example/mainpage/ui/analytics/AIAnalyticsActivity.java` and `app/src/main/java/com/example/mainpage/helpers/FirebaseAIHelper.java` | Insufficient data could display a stable projection, very old points could substitute for recent history, and every level change could request Gemini. The prompt asked for a separate prediction, and the reply replaced the deterministic guidance. | Forecasts require recent points with distinct timestamps. The live assessment remains available independently. Analytics refreshes Gemini advice at most every two minutes for an unchanged station and risk status. The prompt requests preparedness guidance, and the displayed result supplements local guidance. |
| `app/src/main/java/com/example/mainpage/ui/evacuation/EvacuationActivity.java` | Nearest relied on a cached location and silently fell back when no cache or permission existed. | Nearest requests location permission as needed and uses a bounded current-location request. The existing offline directory and barangay grouping remain available when location is unavailable. |
| `app/src/main/java/com/example/mainpage/ui/hotlines/HotlinesActivity.java` | The primary Muntinlupa short code displayed `137-135`. | Updated to the DDRM-published `137-175`. The national numbers in the app match the government directory. No calls were placed. [Muntinlupa DDRM](https://ddrm.muntinlupacity.gov.ph/) · [Philippine emergency hotline directory](https://ehotlines.e.gov.ph/) |
| `app/src/main/java/com/example/mainpage/ui/news/FloodNewsActivity.java` | The WebView matched PAGASA by URL substring, and other navigations could leave the app through arbitrary URI schemes. | Embedded navigation checks the HTTPS scheme, exact PAGASA host, and HTTPS port. Only user-initiated main-frame HTTP(S) links can open externally. File and content access are disabled. The existing TLS error cancellation is retained. [Android URI validation guidance](https://developer.android.com/privacy-and-security/risks/unsafe-uri-loading) |
| `README.md`, `ARCHITECTURE.md`, and this report | Setup and architecture docs omitted the station registry and overstated freshness and background behavior. | Documented firmware configuration, production checks, 60-second freshness, bounded background monitoring, and verification limits. |

## Firebase changes and evidence

- The Firebase CLI failed to read its existing login preference file inside the sandbox. The escalation returned `approval request failed`. The browser host was unavailable, and an unauthenticated URL check produced no usable timestamp evidence.
- Live rules parity, the live UID value, Email/Password and Anonymous provider settings, App Check enforcement, database timestamps, and successful station publishing remain unverified. No observed live timestamp establishes whether the owner's change restored the feed.
- The candidate rules were edited locally only. There was no deployment, backup, or production write. No sensor readings were generated. Before deployment, obtain authorized read access, back up live rules and affected records, confirm every active UID mapping, and validate anonymous reads, station-scoped writes, cross-station denial, admin access, and server timestamps in the emulator.

## Builds and automated tests

- The Gradle wrapper could not create a lock in the installed cache. An alternate writable cache reached Java compilation, where Gradle reported an access denial on the transformed Play Services location JAR. A second cache layout also failed during Gradle-generated class compilation. Full APK assembly and lint are unverified.
- The JDK compiler compiled all current Android app and unit-test Java sources against the installed Android SDK and cached dependencies. JUnit 4.13.2 passed **21 of 21 host tests** from those classes. This covered the threshold, freshness, legacy timestamp, weather, and AI helper tests. This host run used the compiler API and JUnit directly because Gradle could not complete.
- Both Arduino build targets were attempted with Arduino CLI 1.5.1. The CLI could not load board packages in the sandbox, and required network access was restricted. The elevated compile request returned `approval request failed`. Firmware compilation and physical testing remain unverified.
- The Firebase rules passed JSON parsing and static assertions for preserved authentication requirements, root UID matching, the admin exception, and removal of the email writer branch. No rules emulator test was completed.
- ADB reported zero connected devices. Android instrumentation, notification behavior, GPS, map navigation, and physical station checks remain unverified.

## GitHub

- Starting branch `master`, checked-out commit `18cce9f`. The local tracking ref for `origin/master` matched at audit start. The remote was `kenabejar44/TorrentSmartFloodMonitoringSysten`.
- The GitHub connector could read the repository and reported push permission. The local Git index was read-only in the managed sandbox, and the scoped Android commit escalation returned `approval request failed`. Direct Git remote access was blocked by the sandbox network. No files were staged, no commit was created, and no push was made. The complete audit changes remain in the working tree.

## Remaining issues

- The installed `Firebase_ESP_Client` 4.4.17 source initializes its authentication transport with a null CA. The ESP8266 implementation of that library switches to insecure TLS when the CA is null. Configuring an RTDB CA alone does not change the authentication path. Plan a tested migration to a client that verifies both endpoints before field rollout.
- Older firmware commits `f6dae56` and `e8e638d` contain a Wi-Fi password-shaped literal. Treat that value as exposed and rotate it if it is still active. The report excludes the value.
- The existing Firebase rules have permissive record validation and allow authorized station writers to alter history. Tightening schema and append-only behavior requires an inventory of all active writers and legacy record formats. RTDB App Check enforcement may reject an ESP8266 writer because the sketch lacks App Check token integration.
- A trusted FCM publisher is absent from the repository. Live receive topics, payload handling, notification permission, DND, OEM battery limits, and delivery after the foreground budget expires need validation. The checked-in app subscription does not itself send a push when RTDB changes.
- On a first launch without a network, anonymous sign-in can fail and the app has no explicit in-process retry. Check this on a fresh install before relying on recovery without an app relaunch.
- History screens still subscribe to whole station history leaves. Safely bounding downloads requires a compatible indexed timestamp migration or pagination for mixed legacy formats. The ESP8266 also reads the previous remote status on each frame. Measure quota, latency, and older firmware compatibility before optimizing either path.
- The release APK already tracked by the repository predates this audit. Weather keys supplied at build time are embedded in the APK. The PAGASA RSS URL, Gemini backend availability, current shelter directory and coordinates, the city's secondary hotline numbers, and actual route safety remain unverified.

## Physical hardware and device checks

1. On the Uno, verify the mounted reference height, sensor reading against physical distance, LCD and LED states, and the buzzer. Confirm one `waterLevel,status` frame every two seconds at 9600 baud, plus `-1.0,NO_DATA` when the sensor is disconnected. Check common ground and the board-appropriate UART level conversion.
2. On the ESP8266, use the local secrets header, verify the firmware's serial configuration and network connection, and observe Firebase readiness and successful writes from the actual sensor. Check the authenticated UID in the Firebase Console and match it to the root `ST001` registry entry.
3. Observe server timestamps advancing under `ST001/Current` and valid periodic records under `ST001/History`. Verify Wi-Fi reconnect, power cycle, token refresh, missing sensor, invalid serial, and DANGER transition behavior. Use an isolated bench or emulator for simulated readings. Observe only genuine station readings in production.
4. On Android, check 69 cm WARNING, >70 cm DANGER, offline reset, All Locations source selection, no-history forecasts, and local advice without Gemini. Exercise notification permission, mute, flashlight, vibration, and reboot and timeout behavior on Android 15 or later.
5. With mobile data off, confirm that the shelter directory remains accessible and nearest sorting can use a device fix. Deny location to verify barangay fallback. Confirm the hotline opens the dialer without initiating a call. Validate shelter locations and activation with DDRM.

## Recommended next steps

1. Verify the owner-reported UID mapping and capture genuine publishing timestamps before flashing a device that is already reporting.
2. Complete the Gradle APK and lint tasks, compile both sketches under the installed toolchain, and run the device checks.
3. Validate the candidate rules in the emulator, export the live rules and affected data to separate secure storage, and deploy only after all active station mappings and permissions are confirmed.
4. Rotate exposed Wi-Fi credentials, prioritize verified TLS for station authentication and RTDB, and validate the trusted FCM publishing path before relying on continuous alerts.
