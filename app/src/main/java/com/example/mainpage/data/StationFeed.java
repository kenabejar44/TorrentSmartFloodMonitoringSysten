package com.example.mainpage.data;

import android.os.Handler;
import android.os.Looper;

import com.example.mainpage.helpers.FloodStatusHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Observes station leaves permitted by the Realtime Database rules. Call on the main thread. */
public final class StationFeed implements AutoCloseable {
    public static final String ALL_LOCATIONS = "MUN_ALL";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<DatabaseReference, ValueEventListener> listeners = new LinkedHashMap<>();
    private final Map<String, DataSnapshot> snapshots = new LinkedHashMap<>();
    private final Consumer<Map<String, DataSnapshot>> onUpdate;
    private final Runnable expire = this::publish;
    private final boolean live;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener authListener;
    private boolean attached;
    private boolean closed;
    private Reading lastReading;
    private boolean publishedReading;

    public static StationFeed current(DatabaseReference root, String selection, Consumer<Reading> onUpdate) {
        return new StationFeed(root, selection, "Current", onUpdate, null);
    }

    public static StationFeed history(DatabaseReference root, String selection,
                                      Consumer<Map<String, DataSnapshot>> onUpdate) {
        return new StationFeed(root, selection, "History", null, onUpdate);
    }

    private StationFeed(DatabaseReference root, String selection, String leaf,
                        Consumer<Reading> onCurrent, Consumer<Map<String, DataSnapshot>> onHistory) {
        this.live = onCurrent != null;
        this.onUpdate = live ? snapshots -> {
            Reading reading = highestFresh(snapshots);
            if (!publishedReading || !sameReading(reading, lastReading)) {
                publishedReading = true;
                lastReading = reading;
                onCurrent.accept(reading);
            }
        } : onHistory;
        DatabaseReference stations = root.child("FloodMonitoringSystem").child("Stations");
        for (String id : FloodStatusHelper.STATION_IDS) {
            if (!ALL_LOCATIONS.equals(id) && (ALL_LOCATIONS.equals(selection) || id.equals(selection))) {
                addListener(stations.child(id).child(leaf), id);
            }
        }
        authListener = firebaseAuth -> {
            if (closed) return;
            if (firebaseAuth.getCurrentUser() != null && !attached) {
                attached = true;
                listeners.forEach(DatabaseReference::addValueEventListener);
            } else if (firebaseAuth.getCurrentUser() == null && attached) {
                attached = false;
                listeners.forEach(DatabaseReference::removeEventListener);
                snapshots.clear();
                publish();
            }
        };
        auth.addAuthStateListener(authListener);
        handler.post(expire);
    }

    private void addListener(DatabaseReference ref, String stationId) {
        listeners.put(ref, new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                if (closed || !attached) return;
                snapshots.put(stationId, snapshot);
                publish();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                if (closed || !attached) return;
                snapshots.remove(stationId);
                publish();
            }
        });
    }

    private void publish() {
        handler.removeCallbacks(expire);
        if (closed) return;
        if (live) {
            long now = System.currentTimeMillis();
            long nextExpiry = Long.MAX_VALUE;
            for (DataSnapshot snapshot : snapshots.values()) {
                long timestamp = timestamp(snapshot);
                if (!FloodStatusHelper.isStaleTimestamp(timestamp, now)) {
                    nextExpiry = Math.min(nextExpiry, timestamp + FloodStatusHelper.STALE_DATA_THRESHOLD_MS);
                }
            }
            if (nextExpiry != Long.MAX_VALUE) {
                handler.postDelayed(expire, Math.max(1L, nextExpiry - now));
            }
        }
        onUpdate.accept(new HashMap<>(snapshots));
    }

    private static boolean sameReading(Reading first, Reading second) {
        return first == second || (first != null && second != null
                && first.stationId.equals(second.stationId) && first.level == second.level
                && first.timestamp == second.timestamp && Objects.equals(first.percentage, second.percentage));
    }

    private static long timestamp(DataSnapshot snapshot) {
        return FloodStatusHelper.parseTimestampToMillis(
                FloodStatusHelper.getTimestampValueFromSnapshot(snapshot));
    }

    private static Reading highestFresh(Map<String, DataSnapshot> snapshots) {
        long now = System.currentTimeMillis();
        Reading highest = null;
        for (String stationId : FloodStatusHelper.STATION_IDS) {
            DataSnapshot snapshot = snapshots.get(stationId);
            if (snapshot == null) continue;
            Object raw = FloodStatusHelper.getWaterLevelValueFromSnapshot(snapshot);
            long timestamp = timestamp(snapshot);
            if (FloodStatusHelper.isStaleTimestamp(timestamp, now)
                    || !FloodStatusHelper.isValidWaterLevelReading(raw)) continue;
            double level = FloodStatusHelper.parseWaterLevel(raw);
            if (highest == null || level > highest.level) {
                highest = new Reading(stationId, level, timestamp,
                        FloodStatusHelper.getPercentageValueFromSnapshot(snapshot));
            }
        }
        return highest;
    }

    @Override
    public void close() {
        closed = true;
        handler.removeCallbacks(expire);
        auth.removeAuthStateListener(authListener);
        if (attached) listeners.forEach(DatabaseReference::removeEventListener);
        snapshots.clear();
    }

    public static final class Reading {
        public final String stationId;
        public final double level;
        public final long timestamp;
        public final Double percentage;

        private Reading(String stationId, double level, long timestamp, Double percentage) {
            this.stationId = stationId;
            this.level = level;
            this.timestamp = timestamp;
            this.percentage = percentage;
        }
    }
}
