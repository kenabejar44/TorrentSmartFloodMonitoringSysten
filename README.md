# Torrent | Smart Flood Monitoring and Early Warning Prototype

Torrent is a PLMun BS Information Technology capstone prototype for flood awareness and preparedness in Muntinlupa City. It combines an ultrasonic water-level station, Firebase Realtime Database, and a native Android app. The checked-in station firmware publishes to **Putatan (`ST001`)**. The app offers nine configured barangay entries and an **All Locations** view. Physical coverage depends on which stations are installed and reporting.

## How it works

```text
HC-SR04 ultrasonic sensor
    ↓ distance to water surface
Arduino Uno R3 → LCD, LEDs, and DANGER buzzer
    ↓ 9600-baud serial: waterLevel,status
ESP8266 ESP-12E NodeMCU
    ↓ Wi-Fi and authenticated Firebase writes
Firebase Realtime Database → Torrent Android dashboard, history, and analytics
```

The Uno samples approximately every two seconds and subtracts the measured distance from a configured **200 cm reference** to estimate water level. The powered station can operate its local indicators without internet. The ESP8266 writes the latest valid or explicitly unavailable state to `Current`. It saves valid `History` snapshots about every ten minutes or on a detected transition into DANGER, subject to successful database writes.

| Water level | Status |
| --- | --- |
| At or below 50 cm | **SAFE** |
| Above 50 cm through 70 cm | **WARNING** |
| Above 70 cm | **DANGER** |
| Missing, invalid, or at least 60 seconds old | **NO DATA** in the app |

A level is measured at the configured sensor location. The prototype does not directly measure rainfall, water flow, or drainage conditions. [Arduino sketch](Arduino/FloodSensor/ArduinoUno1/ArduinoUno1.ino) · [ESP8266 sketch](ESP8266/FirebaseCommunication/esp12e/esp12e.ino) · [Threshold and freshness logic](app/src/main/java/com/example/mainpage/helpers/FloodStatusHelper.java)

## Android features

- **Dashboard and station selection.** View the current level, timestamp and status. All Locations displays the highest fresh level and names its source. If there are no fresh readings, the app displays NO DATA. [Station feed](app/src/main/java/com/example/mainpage/data/StationFeed.java)
- **Station history and FloodTrendAI.** Browse historical readings and trends. Linear regression estimates levels 10, 20, and 30 minutes ahead when enough recent readings have distinct timestamps. In All Locations, projections use the displayed station's own history. Gemini through Firebase AI Logic can supplement local preparedness guidance. [Flood Analytics](app/src/main/java/com/example/mainpage/ui/analytics/AIAnalyticsActivity.java)
- **Weather and advisories.** OpenWeatherMap provides weather data when configured. The app opens PAGASA's official HTTPS flood and weather pages and offers Retry and Open in Browser if an embedded page fails. PAGASA advisory polling is a separate integration. [PAGASA screen](app/src/main/java/com/example/mainpage/ui/news/FloodNewsActivity.java)
- **Evacuation and preparedness.** The app bundles a shelter directory, precautions, and emergency hotlines. Location access enables proximity sorting by straight-line distance. Directions open in an external maps app. Hotline buttons open the dialer. Confirm available shelters and routes through the local authority. [Evacuation directory](app/src/main/java/com/example/mainpage/ui/evacuation/EvacuationActivity.java) · [Emergency hotlines](app/src/main/java/com/example/mainpage/ui/hotlines/HotlinesActivity.java)

### Phone alerts

The running Android monitoring service evaluates fresh station readings and can post threshold notifications. DANGER can trigger sound, vibration, and flashlight alerts where the device supports them and permissions allow. Android 15 limits the background runtime of the `dataSync` service. Open the app after reboot to resume local monitoring on Android 15 or later.

The app subscribes to Firebase Cloud Messaging topics and receives messages from a configured sender. Automatic push alerts on a database state change require a trusted publisher, which is outside this repository. Verify physical-device delivery with the app backgrounded and the phone locked before relying on it. [Monitoring service](app/src/main/java/com/example/mainpage/services/FloodMonitorService.java) · [FCM receiver](app/src/main/java/com/example/mainpage/services/MyFirebaseMessagingService.java) · [Android 15 service limits](https://developer.android.com/about/versions/15/behavior-changes-15#fgs-data-sync)

## Set up the Android app

1. Clone the repository and open it in Android Studio. The app uses Java and XML, JDK 21 for Gradle, compile SDK 36, target SDK 35, and minimum SDK 24.
2. Confirm that `app/google-services.json` matches the Firebase project for the build. Configure Firebase Authentication and App Check for the intended environment.
3. For OpenWeatherMap, create the ignored `secrets.properties` in the project root with `WEATHER_API_KEY=YOUR_OPENWEATHERMAP_API_KEY`. The value is compiled into the APK, so use a key intended for client distribution.
4. Build and test from the project root.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintRelease
.\gradlew.bat connectedDebugAndroidTest
```

The connected test task requires a running emulator or attached Android device. On macOS or Linux, use `./gradlew` in place of `.\gradlew.bat`. The debug APK is generated under `app/build/outputs/apk/debug/`. To produce release artifacts, use `assembleRelease bundleRelease` and sign them with the authorized release or upload key as appropriate. A build in the repository does not establish release readiness. [Android build configuration](app/build.gradle.kts)

## Set up the prototype station

1. Build `ArduinoUno1.ino` for Arduino Uno with the `LiquidCrystal_I2C` library. Build `esp12e.ino` with the ESP8266 Arduino core and `Firebase_ESP_Client`.
2. Confirm the installed sensor reference height and the pin assignments against the Uno sketch. Use a common ground and suitable level shifting from Uno TX to the ESP8266 RX.
3. Create the ignored `ESP8266/FirebaseCommunication/esp12e/station_secrets.h` next to the ESP8266 sketch. Keep actual values in the local file.

```cpp
#define WIFI_SSID "YOUR_WIFI_SSID"
#define WIFI_PASSWORD "YOUR_WIFI_PASSWORD"
#define STATION_PASSWORD "YOUR_STATION_PASSWORD"
#define FIREBASE_API_KEY "YOUR_FIREBASE_API_KEY"
```

4. Match the firmware database URL and API key to the intended Firebase project. Enable Email/Password sign-in for the station account and Anonymous sign-in for app readers. Map the station account's Firebase Authentication UID to its station registry entry.
5. On an isolated bench or emulator database, confirm that the Uno sends frames at 9600 baud, the ESP8266 connects, `Current/Timestamp` advances, and valid `History` snapshots are written. Use an isolated database for simulated levels.

## Firebase data and rules

```text
AuthorizedStations/ST001/uid
FloodMonitoringSystem/Stations/ST001/Current
FloodMonitoringSystem/Stations/ST001/History/{recordId}
```

A station reading carries `WaterLevel` in centimeters, `Status`, and a Firebase server `Timestamp`. The checked-in rules allow authenticated reads of the per-station `Current` and `History` paths. Writes require the registered station UID or an admin claim. The rules in Git describe the candidate configuration. Back up the deployed rules and affected data, verify every writer mapping, and run emulator rule tests before deploying changes. App Check enforcement is configured separately. The checked-in ESP8266 client has no App Check token integration. [Firebase rules](database.rules.json)

## Verification and capstone evaluation

The Torrent 1.1 project build, release lint, and **21 host unit tests** passed. An emulator smoke test opened the dashboard, and the PAGASA flood and weather screens rendered on the emulator after the HTTPS fix. A read-only Firebase check retrieved a stored `ST001` record. A previous ESP8266 revision compiled with the local configuration header. These checks cover different parts of the prototype.

Physical measurement accuracy, end-to-end alert latency, locked-phone remote push delivery, and wider field coverage require physical test records. The capstone evaluation plan draws on ISO/IEC 25019:2023 for quality in use and ISO/IEC 25010:2023 for product quality. Evaluation targets and planned participant feedback should be reported separately from observed results. [Quality-in-use model](https://www.iso.org/standard/78177.html) · [Product quality model](https://www.iso.org/standard/78176.html)

### Troubleshooting

| Symptom | Check |
| --- | --- |
| The app shows NO DATA | Confirm the selected station's `Current` timestamp is advancing, a sensor frame reaches the ESP8266, and the station Auth UID matches its registry entry. Check the Wi-Fi and Firebase errors on the serial monitor. |
| No notification arrives | Check Android notification permission and channel settings. Confirm the live monitoring service is running for local alerts, or confirm the trusted sender and delivery logs for FCM. |
| A PAGASA page fails to load | Use Retry or Open PAGASA in Browser. If the browser also reports a certificate error, check the device date and network. |
| Shelter distances are unavailable | Confirm location access and a usable location fix. The barangay directory remains available without distance sorting. |

See [System architecture](ARCHITECTURE.md) and the [Development report](CODEX_DEVELOPMENT_REPORT.md) for implementation and audit details.
