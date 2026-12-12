package com.example.mainpage.ui.evacuation;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.mainpage.R;
import com.example.mainpage.data.model.EvacuationCenter;
import com.example.mainpage.helpers.SafeAreaHelper;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evacuation Centers Activity supporting GPS-based Nearest Evacuation Center sorting,
 * offline local storage of shelters, barangay search filtering, and Google Maps navigation.
 */
public class EvacuationActivity extends AppCompatActivity {

    private static final String TAG = "EvacuationActivity";

    public static class DisplayItem {
        public static final int TYPE_HEADER = 0;
        public static final int TYPE_CENTER = 1;

        final int viewType;
        final String headerTitle;
        final EvacuationCenter center;

        DisplayItem(String headerTitle) {
            this.viewType = TYPE_HEADER;
            this.headerTitle = headerTitle;
            this.center = null;
        }

        DisplayItem(EvacuationCenter center) {
            this.viewType = TYPE_CENTER;
            this.headerTitle = null;
            this.center = center;
        }
    }

    private final List<EvacuationCenter> knownCenters = new ArrayList<>();
    private final List<DisplayItem> displayedItems = new ArrayList<>();
    private EvacuationAdapter adapter;
    private View emptyStateEvacuation;
    private Spinner spinnerSort;

    private FusedLocationProviderClient fusedLocationClient;
    private Location userLocation = null;
    private boolean isSortNearest = false;
    private String currentSearchQuery = "";
    private CancellationTokenSource locationRequest;
    private final ActivityResultLauncher<String[]> locationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> fetchUserLocationAndSort());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_evacuation);

        Toolbar toolbar = findViewById(R.id.toolbar);
        SafeAreaHelper.apply(this, findViewById(R.id.includeToolbar), null);

        if (toolbar != null) {
            toolbar.setTitle("Evacuation Centers");
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        emptyStateEvacuation = findViewById(R.id.emptyStateEvacuation);
        EditText edtSearchCenter = findViewById(R.id.edtSearchCenter);
        spinnerSort = findViewById(R.id.spinnerSort);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        initSampleCenters();
        setupSortSpinner();

        setupRecyclerView();

        if (edtSearchCenter != null) {
            edtSearchCenter.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchQuery = s.toString();
                    filterAndSortCenters();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        fetchUserLocationAndSort();
    }

    private void setupSortSpinner() {
        if (spinnerSort == null) return;

        String[] sortOptions = {"By Barangay", "Nearest Evacuation Center (GPS)"};
        ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, sortOptions);
        spinnerSort.setAdapter(sortAdapter);

        spinnerSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                isSortNearest = (position == 1);
                if (isSortNearest && userLocation == null) {
                    if (hasLocationPermission()) {
                        fetchUserLocationAndSort();
                    } else {
                        locationPermission.launch(new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                        });
                    }
                } else {
                    filterAndSortCenters();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void fetchUserLocationAndSort() {
        filterAndSortCenters();
        if (!hasLocationPermission()) {
            showLocationUnavailable();
            return;
        }
        if (locationRequest != null) return;
        boolean precise = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        CurrentLocationRequest request = new CurrentLocationRequest.Builder()
                .setPriority(precise ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setMaxUpdateAgeMillis(30_000)
                .setDurationMillis(12_000)
                .build();
        locationRequest = new CancellationTokenSource();
        fusedLocationClient.getCurrentLocation(request, locationRequest.getToken())
                .addOnCompleteListener(task -> {
                    locationRequest = null;
                    if (isFinishing() || isDestroyed()) return;
                    if (task.isSuccessful() && task.getResult() != null) {
                        userLocation = task.getResult();
                        calculateDistances();
                        filterAndSortCenters();
                    } else {
                        showLocationUnavailable();
                    }
                });
    }

    private void showLocationUnavailable() {
        if (isSortNearest) {
            Toast.makeText(this, "Location unavailable. Showing centers by barangay.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (locationRequest != null) locationRequest.cancel();
        super.onDestroy();
    }

    private void calculateDistances() {
        if (userLocation == null) return;

        float[] results = new float[1];
        for (EvacuationCenter center : knownCenters) {
            Location.distanceBetween(
                    userLocation.getLatitude(), userLocation.getLongitude(),
                    center.getLat(), center.getLon(),
                    results
            );
            center.setDistanceMeters(results[0]);
        }
    }

    private void filterAndSortCenters() {
        displayedItems.clear();
        String q = currentSearchQuery.trim().toLowerCase();

        List<EvacuationCenter> filtered = new ArrayList<>();
        for (EvacuationCenter center : knownCenters) {
            if (q.isEmpty() || center.getName().toLowerCase().contains(q) || center.getType().toLowerCase().contains(q) || center.getLandmark().toLowerCase().contains(q)) {
                filtered.add(center);
            }
        }

        if (isSortNearest && userLocation != null) {
            // Sort ascending by calculated distance
            Collections.sort(filtered, (a, b) -> Float.compare(a.getDistanceMeters(), b.getDistanceMeters()));
            for (EvacuationCenter center : filtered) {
                displayedItems.add(new DisplayItem(center));
            }
        } else {
            // Group centers by barangay using LinkedHashMap to preserve order
            Map<String, List<EvacuationCenter>> grouped = new LinkedHashMap<>();

            for (EvacuationCenter center : filtered) {
                String barangay = center.getType();
                if (!grouped.containsKey(barangay)) {
                    grouped.put(barangay, new ArrayList<>());
                }
                List<EvacuationCenter> list = grouped.get(barangay);
                if (list != null) {
                    list.add(center);
                }
            }

            for (Map.Entry<String, List<EvacuationCenter>> entry : grouped.entrySet()) {
                displayedItems.add(new DisplayItem("Barangay " + entry.getKey()));
                for (EvacuationCenter center : entry.getValue()) {
                    displayedItems.add(new DisplayItem(center));
                }
            }
        }

        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }

        if (emptyStateEvacuation != null) {
            emptyStateEvacuation.setVisibility(displayedItems.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void setupRecyclerView() {
        RecyclerView recyclerCenters = findViewById(R.id.recyclerCenters);
        recyclerCenters.setLayoutManager(new LinearLayoutManager(this));

        adapter = new EvacuationAdapter(displayedItems, (center) -> {
            try {
                Uri gmmIntentUri = Uri.parse("google.navigation:q=" + center.getLat() + "," + center.getLon());
                Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
                mapIntent.setPackage("com.google.android.apps.maps");
                if (mapIntent.resolveActivity(getPackageManager()) != null) {
                    startActivity(mapIntent);
                } else {
                    Toast.makeText(this, "Opening map navigation...", Toast.LENGTH_SHORT).show();
                    Intent genericMapIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + center.getLat() + "," + center.getLon() + "?q=" + Uri.encode(center.getName())));
                    startActivity(genericMapIntent);
                }
            } catch (Exception e) {
                Toast.makeText(this, "No map application available.", Toast.LENGTH_SHORT).show();
            }
        });
        recyclerCenters.setAdapter(adapter);
    }

    private void initSampleCenters() {
        knownCenters.clear();

        // BRGY. PUTATAN
        knownCenters.add(new EvacuationCenter("Danilo R. Teves Covered Court", 14.3995, 121.0350, "Putatan", "Putatan Main Road", "Near Putatan Elementary School"));
        knownCenters.add(new EvacuationCenter("Brgy. Hall Covered Putatan", 14.3980, 121.0360, "Putatan", "Barangay Hall Complex", "Adjacent to Barangay Hall"));
        knownCenters.add(new EvacuationCenter("Putatan Elementary School", 14.3984, 121.0364, "Putatan", "Soldiers Hills", "Opposite Public Park"));
        knownCenters.add(new EvacuationCenter("South Greenheights Covered Court", 14.3930, 121.0280, "Putatan", "South Greenheights Village", "Subdivision Court"));

        // BRGY. TUNASAN
        knownCenters.add(new EvacuationCenter("Tunasan Pavilion", 14.3810, 121.0410, "Tunasan", "National Road, Tunasan", "Behind Tunasan Barangay Hall"));
        knownCenters.add(new EvacuationCenter("Tunasan Elementary School", 14.3830, 121.0430, "Tunasan", "Centennial Ave", "Near Baywalk Park"));
        knownCenters.add(new EvacuationCenter("Tunasan Covered Court", 14.3824, 121.0427, "Tunasan", "National Highway", "Town Plaza"));
        knownCenters.add(new EvacuationCenter("JRF Covered Court Victoria Homes", 14.3680, 121.0250, "Tunasan", "Victoria Homes Subdivision", "Main Clubhouse"));
        knownCenters.add(new EvacuationCenter("JRF Pavilion Victoria Homes", 14.3685, 121.0255, "Tunasan", "Victoria Homes Phase 1", "Community Pavilion"));
        knownCenters.add(new EvacuationCenter("Victoria Homes Elementary School", 14.3670, 121.0240, "Tunasan", "Victoria Ave", "Near Main Gate"));
        knownCenters.add(new EvacuationCenter("Laguerta Covered Court", 14.3750, 121.0350, "Tunasan", "Laguerta Compound", "Community Sports Complex"));

        // BRGY. SUCAT
        knownCenters.add(new EvacuationCenter("Barangay Hall Sucat Covered Court", 14.4605, 121.0505, "Sucat", "M.L. Quezon St", "Near Sucat Station"));
        knownCenters.add(new EvacuationCenter("Sucat Elementary School GYM", 14.4600, 121.0500, "Sucat", "M.L. Quezon St", "School Gymnasium"));
        knownCenters.add(new EvacuationCenter("Bagong Silang Elementary School", 14.4550, 121.0480, "Sucat", "Bagong Silang", "Community School"));

        // BRGY. POBLACION
        knownCenters.add(new EvacuationCenter("Muntinlupa Evacuation Center", 14.3720, 121.0300, "Poblacion", "Tunasan Baywalk", "Primary City Evacuation Hub"));
        knownCenters.add(new EvacuationCenter("Muntinlupa Elementary School", 14.3883, 121.0442, "Poblacion", "National Highway", "Near Public Market"));
        knownCenters.add(new EvacuationCenter("Itaas Elementary School", 14.3780, 121.0390, "Poblacion", "NBP Reservation", "Beside Bureau of Corrections"));
        knownCenters.add(new EvacuationCenter("Muntinlupa National High School", 14.3820, 121.0340, "Poblacion", "NBP Compound", "Main High School Grounds"));
        knownCenters.add(new EvacuationCenter("Poblacion Elementary School", 14.3890, 121.0450, "Poblacion", "Poblacion Street", "Town Center"));
        knownCenters.add(new EvacuationCenter("Brgy. Poblacion Covered Court", 14.3870, 121.0430, "Poblacion", "Poblacion Proper", "Barangay Sports Center"));
        knownCenters.add(new EvacuationCenter("Biazon Covered Court", 14.3850, 121.0420, "Poblacion", "Southville 3", "Housing Complex Court"));

        // BRGY. CUPANG
        knownCenters.add(new EvacuationCenter("JRF Multi-Purpose Hall", 14.4375, 121.0480, "Cupang", "Old National Highway", "Barangay Plaza"));
        knownCenters.add(new EvacuationCenter("Mullet Compound Covered Court", 14.4385, 121.0460, "Cupang", "Mullet Compound", "Subdivision Hall"));
        knownCenters.add(new EvacuationCenter("Cupang Elementary School-Main", 14.4372, 121.0478, "Cupang", "Cupang Proper", "Main Elementary School"));
        knownCenters.add(new EvacuationCenter("Cupang Senior High", 14.4360, 121.0470, "Cupang", "Cupang Main", "Senior High Campus"));

        // BRGY. BULI
        knownCenters.add(new EvacuationCenter("Buli Covered Court", 14.4485, 121.0494, "Buli", "National Road Buli", "Adjacent to Buli Barangay Hall"));

        // BRGY. BAYANAN
        knownCenters.add(new EvacuationCenter("Bayanan Baywalk Covered Court", 14.4108, 121.0469, "Bayanan", "Bayanan Baywalk", "Laguna Lake Shoreline"));
        knownCenters.add(new EvacuationCenter("Bayanan Elementary School Unit 1", 14.4100, 121.0450, "Bayanan", "Bayanan Main", "Unit 1 Grounds"));
        knownCenters.add(new EvacuationCenter("Bayanan Elementary School Main", 14.4090, 121.0440, "Bayanan", "Bayanan Main St", "Main Campus"));
        knownCenters.add(new EvacuationCenter("Pleasant Covered Court", 14.4130, 121.0430, "Bayanan", "Pleasant Village", "Subdivision Court"));

        // BRGY. AYALA ALABANG
        knownCenters.add(new EvacuationCenter("Brgy. Ayala Alabang Community Center", 14.4059, 121.0223, "Ayala Alabang", "Madrigal Ave", "Main Community Center"));
        knownCenters.add(new EvacuationCenter("Ayala Alabang Basilan Covered Court", 14.4040, 121.0200, "Ayala Alabang", "Basilan St", "Sports Complex"));
    }

    private interface OnCenterClickListener {
        void onCenterClick(EvacuationCenter center);
    }

    private static class EvacuationAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<DisplayItem> items;
        private final OnCenterClickListener listener;

        EvacuationAdapter(List<DisplayItem> items, OnCenterClickListener listener) {
            this.items = items;
            this.listener = listener;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).viewType;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == DisplayItem.TYPE_HEADER) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_evacuation_header, parent, false);
                return new HeaderViewHolder(view);
            } else {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_evacuation_center, parent, false);
                return new CenterViewHolder(view);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            DisplayItem item = items.get(position);
            if (holder instanceof HeaderViewHolder) {
                ((HeaderViewHolder) holder).headerTitle.setText(item.headerTitle);
            } else if (holder instanceof CenterViewHolder) {
                CenterViewHolder centerHolder = (CenterViewHolder) holder;
                EvacuationCenter center = item.center;
                if (center != null) {
                    centerHolder.name.setText(center.getName());
                    centerHolder.type.setText(String.format("Barangay: %s", center.getType()));

                    String formattedDist = center.getFormattedDistance();
                    if (!formattedDist.isEmpty() && centerHolder.txtDistance != null) {
                        centerHolder.txtDistance.setText(formattedDist);
                        centerHolder.txtDistance.setVisibility(View.VISIBLE);
                    } else if (centerHolder.txtDistance != null) {
                        centerHolder.txtDistance.setVisibility(View.GONE);
                    }

                    centerHolder.itemView.setOnClickListener(v -> listener.onCenterClick(center));
                    if (centerHolder.btnDirections != null) {
                        centerHolder.btnDirections.setOnClickListener(v -> listener.onCenterClick(center));
                    }
                }
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class HeaderViewHolder extends RecyclerView.ViewHolder {
            TextView headerTitle;

            HeaderViewHolder(View itemView) {
                super(itemView);
                headerTitle = itemView.findViewById(R.id.txtBarangayHeader);
            }
        }

        static class CenterViewHolder extends RecyclerView.ViewHolder {
            TextView name, type, txtDistance;
            ImageView icon;
            View btnDirections;

            CenterViewHolder(View itemView) {
                super(itemView);
                name = itemView.findViewById(R.id.centerName);
                type = itemView.findViewById(R.id.centerType);
                txtDistance = itemView.findViewById(R.id.txtCenterDistance);
                icon = itemView.findViewById(R.id.centerIcon);
                btnDirections = itemView.findViewById(R.id.btnDirections);
            }
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        android.content.res.Configuration override = new android.content.res.Configuration(newBase.getResources().getConfiguration());
        override.fontScale = 1.0f;
        applyOverrideConfiguration(override);
        super.attachBaseContext(newBase);
    }
}
