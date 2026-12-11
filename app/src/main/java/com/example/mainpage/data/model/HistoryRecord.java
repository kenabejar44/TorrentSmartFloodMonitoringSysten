package com.example.mainpage.data.model;

import com.example.mainpage.helpers.FloodStatusHelper;

/**
 * Data model representing a historical water-level sensor reading log.
 * Stores timestamp, raw water level value, status classification, and station metadata.
 */
public class HistoryRecord {
    public String Timestamp;
    public Object WaterLevel;
    public String Status;
    public long timeMillis = 0;
    public String stationName = "";

    public HistoryRecord() {}

    public HistoryRecord(String timestamp, Object waterLevel, String status, long timeMillis, String stationName) {
        this.Timestamp = timestamp;
        this.WaterLevel = waterLevel;
        this.Status = status;
        this.timeMillis = timeMillis;
        this.stationName = stationName;
    }

    /**
     * Parses the water level into a numeric double value in centimeters.
     * Returns Double.NaN if missing or invalid.
     *
     * @return water level in centimeters or Double.NaN
     */
    public double getLevel() {
        return FloodStatusHelper.parseWaterLevel(WaterLevel);
    }

    /**
     * Calculates the deterministic status classification for this historical record.
     *
     * @return Status string (SAFE, WARNING, DANGER, NO DATA)
     */
    public String getCalculatedStatus() {
        return FloodStatusHelper.getStatus(getLevel());
    }

    /**
     * Validates whether this historical record contains a valid timestamp and numeric reading.
     *
     * @return true if valid, false if corrupt/missing/NaN
     */
    public boolean isValidRecord() {
        if (timeMillis <= 0 || timeMillis > System.currentTimeMillis() + 60000L) {
            return false;
        }
        if (Timestamp == null || Timestamp.trim().isEmpty() || "Unknown Time".equalsIgnoreCase(Timestamp)) {
            return false;
        }
        return FloodStatusHelper.isValidWaterLevelReading(WaterLevel);
    }
}
