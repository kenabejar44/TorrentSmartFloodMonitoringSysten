# Torrent - Flood Monitoring & AI Analytics System

A comprehensive, real-time Flood Monitoring and Disaster Preparedness Android application integrated with Arduino ultrasonic sensors, ESP8266 Wi-Fi hardware stations, Firebase Realtime Database, OpenWeatherMap, DOST-PAGASA RSS advisories, and Google Gemini AI.

---

## 1. Project Overview

Torrent provides real-time water-level tracking, threshold-based emergency notifications, mathematical trend forecasting, and contextual safety advisories across 9 barangays in Muntinlupa City (and a citywide aggregate view). It empowers residents and local disaster managers with instant situational awareness, GPS-sorted shelter locations, and reliable offline operations.

---

## 2. Main Application Features

- **Live Water Level Dashboard**: Displays current water levels (cm), status badge, percentage gauge, trend direction, and data freshness.
- **Consistent Flood Classification**: Classifies water levels strictly using standard thresholds:
  - **SAFE**: $\le 50.0$ cm (Green)
  - **WARNING**: $50.1 - 70.0$ cm (Orange)
  - **DANGER**: $> 70.0$ cm (Red)
- **Offline Station Resilience**: When switching to an offline station (e.g. sensor disconnected or `NO DATA`), visual gauges reset to neutral gray, active sound/vibration alerts stop, and AI Safety Advisor displays explicit `NO DATA` states instead of false `SAFE` claims.
- **All Locations Citywide Aggregation**: Citywide view (`MUN_ALL`) aggregates readings across all 9 monitoring stations, highlighting the maximum active water level and city condition.
- **Hybrid AI Analytics Architecture**:
  - **Mathematical Forecasting**: Least-squares linear regression model calculates rate of water-level change (cm/10m) and estimates future water levels (+10m, +20m, +30m).
  - **Contextual AI Safety Advisor**: Integrates Google Gemini Developer API (via Firebase AI SDK) to deliver natural language safety advisories, with deterministic local rule fallbacks when offline.
- **Historical Logs & Trend Graph**: Custom `WaterLevelChartView` rendering interactive historical graphs with non-clipped threshold markers (`SAFE 50cm`, `DANGER 70cm`) and time range filters (6h, 12h, 24h, All). Filters out corrupt or invalid readings (`NaN`, `Unknown Time`).
- **GPS-Based Evacuation Centers**: Sorts shelters by user proximity using Android `FusedLocationProviderClient`. Stores shelter names, barangays, addresses, and landmarks locally for offline access during network outages.
- **Clickable Emergency Hotlines**: Interactive hotline list with direct `ACTION_DIAL` triggers for PAGASA, NDRRMC, Red Cross, 911, and Muntinlupa Emergency Command Center.
- **Official DOST-PAGASA Bulletins**: Embedded secure RSS parser and WebView for official weather/flood advisories.
- **Emergency Alert System**: Foreground service triggering alarm whistle sound, vibration patterns, and device flashlight pulses during DANGER transitions with DND bypass support.

---

## 3. Technology Stack & Dependencies

- **Platform**: Android SDK 35 (Android 15), Java 17
- **Database & Backend**: Firebase Realtime Database, Firebase App Check, Firebase Cloud Messaging (FCM), Firebase Auth
- **AI Engine**: Google Gemini API via `com.google.firebase:firebase-ai` (Free Tier)
- **Hardware/IoT**: Arduino Uno R3 (HC-SR04 Ultrasonic Sensor), ESP8266 ESP-12E NodeMCU
- **HTTP/Networking**: Retrofit 2, Gson Converter
- **Background Processing**: Android Foreground Service, WorkManager, BroadcastReceivers
- **Location & Maps**: Google Play Services Location (`FusedLocationProviderClient`)

---

## 4. Application Architecture & Package Structure

Refactored into a clean, modular architecture:

```text
com.example.mainpage/
│
├── MainApplication.java                 # Global App Initialization (Firebase, App Check, WorkManager)
│
├── data/
│   └── model/
│       ├── EvacuationCenter.java        # Shelter data model with GPS distance calculations
│       └── HistoryRecord.java           # Historical log model with validation logic
│
├── services/
│   ├── FloodMonitorService.java         # Foreground Service for background water monitoring & alerts
│   ├── MyFirebaseMessagingService.java  # FCM Push Notification Service
│   ├── WeatherMonitoringWorker.java     # WorkManager job for periodic weather checks
│   └── BootReceiver.java                # System boot & update receiver
│
├── helpers/
│   ├── FloodStatusHelper.java           # Threshold rules, status parsing, SharedPreferences
│   ├── FirebaseAIHelper.java            # Gemini LLM integration & prompt engineering
│   ├── FlashlightHelper.java            # Device torch strobe alert controller
│   ├── NotificationDeduplicator.java    # Thread-safe alert deduplication
│   ├── PagasaWeatherHelper.java         # DOST-PAGASA RSS parser & advisory notifications
│   ├── SafeAreaHelper.java              # Edge-to-Edge window insets & system bar padding
│   └── WeatherHelper.java               # OpenWeatherMap heat index & weather evaluation
│
├── ui/
│   ├── dashboard/
│   │   └── MainActivity.java            # Dashboard UI (Live readings, wave animation, drawer)
│   ├── analytics/
│   │   └── AIAnalyticsActivity.java     # Mathematical Forecasting & Gemini AI Advisories
│   ├── history/
│   │   └── HistoryActivity.java         # Historical record lists & time range filters
│   ├── evacuation/
│   │   └── EvacuationActivity.java      # GPS-sorted shelters & Google Maps navigation
│   ├── hotlines/
│   │   └── HotlinesActivity.java        # Clickable Emergency Hotlines dialer
│   ├── news/
│   │   └── FloodNewsActivity.java       # Official PAGASA news WebView
│   ├── precaution/
│   │   └── PrecautionActivity.java      # Safety precautions guide
│   ├── splash/
│   │   └── SplashActivity.java          # App startup branding
│   └── views/
│       └── WaterLevelChartView.java     # Custom graph view for trend analysis
```

---

## 5. Firebase Realtime Database Structure

```json
{
  "FloodMonitoringSystem": {
    "Stations": {
      "ST001": {
        "Current": {
          "WaterLevel": 45.2,
          "Status": "SAFE",
          "Timestamp": 1711200000000
        },
        "History": {
          "-Nxxx": {
            "WaterLevel": 45.2,
            "Status": "SAFE",
            "Timestamp": 1711200000000
          }
        }
      },
      "ST002": { ... },
      "ST003": { ... }
    }
  }
}
```

---

## 6. Flood-Level Thresholds & Classification Rules

All screens derive status strictly via `FloodStatusHelper.getStatus(double waterLevelCm)`:

| Water Level Range | Classification | Visual Color | Action Required |
|---|---|---|---|
| $\le 50.0$ cm | **SAFE** | Green (`#2ECC71`) | Normal monitoring |
| $50.1 - 70.0$ cm | **WARNING** | Orange (`#F39C12`) | Prepare emergency kits, stay alert |
| $> 70.0$ cm | **DANGER** | Red (`#E74C3C`) | Evacuate low-lying areas immediately |
| Missing / Invalid | **NO DATA** | Gray (`#808080`) | Station offline / sensor disconnected |
| Timestamp > 2 hrs old | **STALE DATA** | Gray (`#808080`) | Outdated reading |

---

## 7. Hybrid AI Analytics Architecture

```text
[ Sensor / Database Stream ]
          │
          ├──► Linear Regression Model ──► Mathematical Projections (+10m, +20m, +30m)
          │
          └──► Gemini AI SDK (Firebase) ──► Contextual Natural Language Safety Advisory
                      │ (If Offline)
                      └──► Local Rule Fallback Engine (SmartAI)
```

- **Deterministic Flood Forecasting**: Uses least-squares linear regression slope calculations ($m$ in cm/min) over recent time-series data to predict water levels for the next 10, 20, and 30 minutes.
- **Contextual AI Safety Advisories**: Formulates structured prompts combining live weather metrics, heat index, and water levels, sending them to Google Gemini via the Firebase AI Logic SDK. If offline, the app seamlessly switches to local rule-based safety advisories.

---

## 8. Setup & Installation Instructions

1. **Clone Repository**:
   ```bash
   git clone <repository-url>
   ```
2. **Open in Android Studio**: Open the project folder in Android Studio Ladybug (or newer).
3. **Configure `secrets.properties`**: Create a `secrets.properties` file in the project root:
   ```properties
   WEATHER_API_KEY="YOUR_OPENWEATHERMAP_API_KEY"
   ```
4. **Firebase Configuration**: Ensure `google-services.json` is present in the `app/` directory.

---

## 9. GPS & Location Permission Requirements

The application requires location permissions to automatically detect the user's barangay and calculate distance to evacuation centers:
- `ACCESS_FINE_LOCATION`: Precise GPS coordinates for nearest shelter sorting.
- `ACCESS_COARSE_LOCATION`: Approximate network location.
- `POST_NOTIFICATIONS`: Android 13+ permission for emergency alerts.
- `ACCESS_NOTIFICATION_POLICY`: Optional access to play critical alerts during Do Not Disturb mode.

---

## 10. How to Build and Run

- **Build Debug APK**:
  ```bash
  ./gradlew assembleDebug
  ```
- **Run Unit Tests**:
  ```bash
  ./gradlew testDebugUnitTest
  ```

---

## 11. Known Limitations & Offline Functionality

- **Offline Functionality**: Evacuation centers, landmarks, local safety rules, emergency hotlines, and rule-based advisories work without internet connection.
- **Google Maps Navigation**: Requires active mobile data or pre-downloaded offline Google Maps data to compute turn-by-turn driving directions.
- **Gemini AI**: Requires active internet connectivity; automatically falls back to local rule-based analysis when offline.

---

## 12. Troubleshooting

- **No Water Level Data Shown**: Verify ESP8266 Wi-Fi connection and check if `/FloodMonitoringSystem/Stations/ST001/Current` node exists in Firebase RTDB.
- **Location Permission Denied**: The app will default to listing shelters grouped by Barangay without distance metrics.
- **DND Sound Alerts Blocked**: Grant "Notification Policy Access" in Android Settings -> Special App Access -> Do Not Disturb Access.
