# System Architecture & Component Interaction Document

This document explains the technical architecture, data pipeline, and component communication flow of the **Torrent Flood Monitoring & Disaster Analytics System**.

---

## 1. System Overview & Data Flow

```text
+------------------------+      Serial (9600 baud)      +-------------------------+
|  Arduino Uno R3        | ---------------------------> |  ESP8266 ESP-12E        |
|  (HC-SR04 Ultrasonic)  |   Comma / Line Format        |  (Wi-Fi NodeMCU)        |
+------------------------+                              +-------------------------+
                                                                     |
                                                           HTTPS / Firebase RTDB SDK
                                                                     v
                                                        +-------------------------+
                                                        |  Firebase Realtime DB   |
                                                        |  (Realtime Nodes)       |
                                                        +-------------------------+
                                                                     |
                                                           ValueEventListener
                                                                     v
                                                        +-------------------------+
                                                        |  FloodMonitorService    |
                                                        |  (Foreground Service)   |
                                                        +-------------------------+
                                                                     |
                                                        Direct station leaf listeners
                                                                     v
                                                        +-------------------------+
                                                        |  UI Layer (Dashboard,   |
                                                        |  Analytics, History)    |
                                                        +-------------------------+
```

---

## 2. Component Descriptions

### A. Hardware Sensor Stations (IoT Layer)
- **Arduino Uno R3 (`ArduinoUno1.ino`)**: Measures distance from the sensor to the water surface using HC-SR04 ultrasonic pulses, calculates water level ($Level = ReferenceHeight - Distance$), and drives local hardware LEDs and buzzer alerts. Outputs data over serial (`9600 baud`) in comma-separated format (`waterLevel,status`).
- **ESP8266 ESP-12E (`esp12e.ino`)**: Reads serial frames from Arduino, validates formatting, authenticates with Firebase RTDB using dedicated station credentials, updates live `/Current` node atomically, and pushes historical snapshots every 10 minutes (or on new DANGER event transitions).

### B. Firebase Realtime Database (Backend Layer)
- Serves as the central real-time pub/sub message broker.
- Maintains station `/Current` state and `/History` time-series nodes.
- Synchronizes live readings across mobile clients using persistent WebSockets.

### C. Android Application Architecture

#### 1. Data Layer (`com.example.mainpage.data.model`)
- **`EvacuationCenter`**: Encapsulates shelter details, landmarks, coordinates, and Haversine/GPS distance calculations.
- **`HistoryRecord`**: Model for historical logs with strict validation methods rejecting NaNs, corrupt values, or invalid timestamps.

#### 2. Service Layer (`com.example.mainpage.services`)
- **`FloodMonitorService`**: Android `dataSync` foreground service monitoring the selected station or highest fresh reading across known stations. It evaluates thresholds and triggers local danger alerts. Android 15 enforces a background runtime limit.
- **`MyFirebaseMessagingService`**: Handles FCM push notifications for critical alerts, DOST-PAGASA advisories, and weather warnings.
- **`WeatherMonitoringWorker`**: WorkManager job executing periodic background weather updates and RSS feed checks.
- **`BootReceiver`**: Schedules weather work and requests a monitoring restart where the platform allows it. On Android 15 or later, opening the app starts the live service after reboot.

#### 3. Helpers & Logic Layer (`com.example.mainpage.helpers`)
- **`FloodStatusHelper`**: Single source of truth for flood thresholds ($\le 50$ cm SAFE, $50.1-70$ cm WARNING, $>70$ cm DANGER), reading validation, timestamp freshness checks, and SharedPreferences storage.
- **`FirebaseAIHelper`**: Google Gemini API client via Firebase AI SDK for natural language safety advisories.
- **`WeatherHelper`**: OpenWeatherMap integration, Rothfusz Heat Index calculator, and weather severity evaluator.
- **`PagasaWeatherHelper`**: Secure RSS parser fetching official DOST-PAGASA weather/flood bulletins.
- **`NotificationDeduplicator`**: Thread-safe deduplication engine preventing redundant notifications.
- **`FlashlightHelper`**: Camera2 API manager controlling camera torch strobe alerts.

#### 4. UI Layer (`com.example.mainpage.ui.*`)
- **`ui.dashboard.MainActivity`**: Primary dashboard displaying water level gauges, wave animation, AI advice, and drawer navigation.
- **`ui.analytics.AIAnalyticsActivity`**: Linear regression uses recent distinct timestamps from the selected source. Gemini advice supplements local guidance. Offline and insufficient-history states suspend forecasting.
- **`ui.history.HistoryActivity`**: Filterable historical readings list and summary metrics.
- **`ui.evacuation.EvacuationActivity`**: GPS-sorted evacuation centers with distance metrics and Google Maps intent integration.
- **`ui.hotlines.HotlinesActivity`**: Clickable emergency hotlines triggering device dialer (`ACTION_DIAL`).
- **`ui.news.FloodNewsActivity`**: Embedded secure PAGASA news WebView.
- **`ui.views.WaterLevelChartView`**: Custom graph view rendering smooth Bezier trend curves and threshold lines.

---

## 3. Disaster Threshold & Safety Lifecycle

1. **SAFE ($\le 50.0$ cm)**: Green UI styling, normal monitoring mode, silence any active alarms.
2. **WARNING ($50.1 - 70.0$ cm)**: Orange UI styling, warning notification issued, stop danger-only alarms (flashlight/whistle).
3. **DANGER ($> 70.0$ cm)**: Red UI styling and local sound, vibration, and flashlight alerts. FCM delivery is a separate path that needs an external sender.
4. **NO DATA / Offline**: Gray UI styling, wave animation set to neutral gray, AI Safety Advisor displays explicit offline notice.
