#include <ESP8266WiFi.h>

// Create station_secrets.h beside this sketch to supply the deployment credentials.
#if __has_include("station_secrets.h")
#include "station_secrets.h"
#endif
#ifndef WIFI_SSID
#define WIFI_SSID ""
#endif
#ifndef WIFI_PASSWORD
#define WIFI_PASSWORD ""
#endif
#ifndef STATION_PASSWORD
#define STATION_PASSWORD ""
#endif
#ifndef FIREBASE_API_KEY
#define FIREBASE_API_KEY ""
#endif
#include <Firebase_ESP_Client.h>
#include "addons/TokenHelper.h"
#include <math.h>

#define DATABASE_URL "https://finalfirebase-45c72-default-rtdb.firebaseio.com"

// Hardware Station Dedicated Credentials (Spark Plan No-Cost Auth)
#define STATION_EMAIL "ST001@station.local"


FirebaseData fbdo;
FirebaseAuth auth;
FirebaseConfig config;

#define CURRENT_PATH "/FloodMonitoringSystem/Stations/ST001/Current"
#define HISTORY_PATH "/FloodMonitoringSystem/Stations/ST001/History"

const float MAX_WATER_LEVEL = 200.0;
const unsigned long HISTORY_INTERVAL = 600000UL;
unsigned long lastHistorySave = 0;
bool stationConfigured = false;

bool parseArduinoData(
  String data,
  float &level,
  String &status
) {
  data.trim();

  String levelString = "";

  // FORMAT 1: COMMA SEPARATED
  int comma = data.indexOf(',');
  if (comma > 0) {
    levelString = data.substring(0, comma);
    status = data.substring(comma + 1);
  }
  // FORMAT 2: DESCRIPTIVE SERIAL DATA
  else {
    int waterLabel = data.indexOf("Water Level:");
    int statusLabel = data.indexOf("Status:");

    if (waterLabel < 0 || statusLabel < 0) {
      return false;
    }

    int startPosition = waterLabel + 12;
    int cmPosition = data.indexOf("cm", startPosition);

    if (cmPosition < 0 || cmPosition > statusLabel) {
      return false;
    }

    levelString = data.substring(
      startPosition,
      cmPosition
    );

    status = data.substring(statusLabel + 7);
  }

  levelString.trim();
  status.trim();
  status.toUpperCase();

  // SUPPORT SENSOR ERROR / DISCONNECTION STATUS
  if (status == "NO_DATA" || status == "ERROR") {
    level = -1.0f;
    status = "NO_DATA";
    return true;
  }

  // VALIDATE STATUS
  if (status != "SAFE" &&
      status != "WARNING" &&
      status != "DANGER") {
    return false;
  }

  // CONVERT WATER LEVEL
  char* endPointer;
  level = strtof(
    levelString.c_str(),
    &endPointer
  );

  if (levelString.length() == 0 ||
      endPointer == levelString.c_str() ||
      *endPointer != '\0' ||
      !isfinite(level)) {
    return false;
  }

  // VALIDATE CENTIMETERS
  if (level < 0 || level > MAX_WATER_LEVEL) {
    return false;
  }

  return true;
}

bool saveHistory(float level, String status) {
  if (level < 0 || status == "NO_DATA" || status == "ERROR") {
    return false; // Do not save error or missing readings to historical database
  }

  FirebaseJson json;
  json.set("WaterLevel", level);
  json.set("Status", status);
  json.set("Timestamp/.sv", "timestamp");

  if (Firebase.RTDB.pushJSON(
        &fbdo,
        HISTORY_PATH,
        &json
      )) {
    Serial.println("HISTORY SAVED SUCCESSFULLY");
    return true;
  }

  Serial.print("HISTORY SAVE FAILED: ");
  Serial.println(fbdo.errorReason());
  return false;
}

void setup() {
  Serial.begin(9600);
  Serial.setTimeout(1000);
  delay(1000);

  Serial.println();
  Serial.println("ESP8266 FLOOD MONITORING SYSTEM");

  stationConfigured = WIFI_SSID[0] != '\0' && STATION_PASSWORD[0] != '\0' &&
                      FIREBASE_API_KEY[0] != '\0';
  if (!stationConfigured) {
    Serial.println("Station configuration missing. Check station_secrets.h.");
    return;
  }

  // WIFI CONFIGURATION & NON-BLOCKING INITIALIZATION
  WiFi.mode(WIFI_STA);
  WiFi.begin(
    WIFI_SSID,
    WIFI_PASSWORD
  );

  Serial.print("Connecting to WiFi");
  int attempts = 0;
  while (WiFi.status() != WL_CONNECTED && attempts < 20) {
    delay(500);
    Serial.print(".");
    attempts++;
  }

  if (WiFi.status() != WL_CONNECTED) {
    Serial.println();
    Serial.println("WiFi CONNECTION INITIAL ATTEMPT TIMED OUT - WILL RETRY IN LOOP");
  } else {
    Serial.println();
    Serial.println("WIFI CONNECTED");
    Serial.print("IP: ");
    Serial.println(WiFi.localIP());
  }

  // FIREBASE CONFIGURATION & STATION AUTHENTICATION
  config.api_key = FIREBASE_API_KEY;
  config.database_url = DATABASE_URL;
  config.token_status_callback = tokenStatusCallback;

  // Station Node Specific Auth (Firebase Auth Spark Free Tier)
  auth.user.email = STATION_EMAIL;
  auth.user.password = STATION_PASSWORD;

  // START FIREBASE
  Firebase.begin(
    &config,
    &auth
  );

  Firebase.reconnectWiFi(true);
  Serial.println("FIREBASE INITIALIZED");
  Serial.println("WAITING FOR ARDUINO DATA...");
}

void loop() {
  if (!stationConfigured) {
    delay(1000);
    return;
  }

  // RETRYABLE WIFI RECONNECTION
  if (WiFi.status() != WL_CONNECTED) {
    WiFi.reconnect();
    delay(1000);
    return;
  }

  // Let the Firebase client advance authentication even while serial is idle.
  const bool firebaseReady = Firebase.ready();

  // CHECK SERIAL DATA
  if (!Serial.available()) {
    return;
  }

  String data = Serial.readStringUntil('\n');
  data.trim();

  if (data.length() == 0) {
    return;
  }

  Serial.print("RECEIVED: ");
  Serial.println(data);

  // PARSE DATA
  float waterLevel = 0;
  String status = "";

  if (!parseArduinoData(
        data,
        waterLevel,
        status
      )) {
    Serial.println("INVALID SERIAL DATA!");
    return;
  }

  Serial.println("SERIAL DATA PARSED SUCCESSFULLY");
  Serial.print("WATER LEVEL: ");
  Serial.print(waterLevel, 2);
  Serial.println(" cm");
  Serial.print("STATUS: ");
  Serial.println(status);

  // CHECK FIREBASE
  if (!firebaseReady) {
    Serial.println("FIREBASE NOT READY");
    return;
  }

  // READ PREVIOUS STATUS FOR DANGER TRANSITION DETECTION
  String previousStatus = "";
  bool previousStatusRead = Firebase.RTDB.getString(
    &fbdo,
    String(CURRENT_PATH) + "/Status"
  );

  if (previousStatusRead) {
    previousStatus = fbdo.stringData();
    Serial.print("PREVIOUS STATUS: ");
    Serial.println(previousStatus);
  } else {
    Serial.println("PREVIOUS STATUS NOT AVAILABLE");
  }

  bool newDangerEvent =
    previousStatusRead &&
    status == "DANGER" &&
    previousStatus != "DANGER";

  // ATOMIC SINGLE JSON UPDATE FOR CURRENT PATH
  FirebaseJson currentJson;
  currentJson.set("WaterLevel", waterLevel);
  currentJson.set("Status", status);
  currentJson.set("Timestamp/.sv", "timestamp");

  bool currentUpdated = Firebase.RTDB.setJSON(
    &fbdo,
    CURRENT_PATH,
    &currentJson
  );

  if (currentUpdated) {
    Serial.println("CURRENT DATA UPDATED ATOMICALLY");
  } else {
    Serial.print("CURRENT DATA UPDATE FAILED: ");
    Serial.println(fbdo.errorReason());
  }

  // A danger transition also satisfies a periodic history save due on the same frame.
  if (currentUpdated && (newDangerEvent || millis() - lastHistorySave >= HISTORY_INTERVAL)) {
    if (saveHistory(waterLevel, status)) {
      lastHistorySave = millis();
    }
  }

  Serial.println();
}
