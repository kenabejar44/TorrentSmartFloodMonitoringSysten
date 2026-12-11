package com.example.mainpage.data.model;

/**
 * Data model representing an Evacuation Center with location coordinates,
 * barangay assignment, landmark description, and calculated GPS distance.
 */
public class EvacuationCenter {
    private String name;
    private double lat;
    private double lon;
    private String type; // Barangay Name (e.g., Putatan, Tunasan)
    private String address;
    private String landmark;
    private float distanceMeters = -1.0f; // -1 if GPS distance uncalculated

    public EvacuationCenter(String name, double lat, double lon, String type) {
        this(name, lat, lon, type, "", "");
    }

    public EvacuationCenter(String name, double lat, double lon, String type, String address, String landmark) {
        this.name = name;
        this.lat = lat;
        this.lon = lon;
        this.type = type;
        this.address = address;
        this.landmark = landmark;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public double getLat() {
        return lat;
    }

    public double getLon() {
        return lon;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getAddress() {
        return address;
    }

    public String getLandmark() {
        return landmark;
    }

    public float getDistanceMeters() {
        return distanceMeters;
    }

    public void setDistanceMeters(float distanceMeters) {
        this.distanceMeters = distanceMeters;
    }

    public String getFormattedDistance() {
        if (distanceMeters < 0) return "";
        if (distanceMeters < 1000) {
            return String.format("%.0f m away", distanceMeters);
        } else {
            return String.format("%.1f km away", distanceMeters / 1000.0f);
        }
    }
}
