package com.example.mainpage.ui.analytics;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.example.mainpage.R;
import com.example.mainpage.helpers.FirebaseAIHelper;
import com.example.mainpage.data.StationFeed;
import com.example.mainpage.helpers.FloodStatusHelper;
import com.example.mainpage.helpers.SafeAreaHelper;
import com.example.mainpage.services.FloodMonitorService;
import com.example.mainpage.ui.views.WaterLevelChartView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AI Flood Analytics Activity.
 * Architecture:
 * 1. Deterministic Mathematical Forecasting: Uses Least-Squares Linear Regression over recent
 *    time series data to project water level trends for +10m, +20m, and +30m.
 * 2. Contextual AI Safety Advisories: Uses Firebase AI SDK (Gemini Free Tier) to generate natural
 *    language safety explanations, with rule-based fallback when offline.
 *
 * Implements strict offline station handling (neutral gray badges, no misleading SAFE claims)
 * and consistent status threshold classification (SAFE <=50cm, WARNING 50.1-70cm, DANGER >70cm).
 */
public class AIAnalyticsActivity extends AppCompatActivity {

    private static final String TAG = "AI_ANALYTICS";
    private static final String DB_URL = "https://finalfirebase-45c72-default-rtdb.firebaseio.com";

    // UI Views
    private TextView txtAnalyticsStation, btnChangeStationAnalytics;
    private View cardStationSelector;

    private LinearLayout loadingLayout, emptyStateLayout;
    private TextView txtEmptyMessage;
    private Button btnRetryAnalytics;
    private ScrollView contentScrollView;

    // Section 1: Current Risk Classification
    private TextView txtAssessmentBadge, txtCurrentWaterLevelDisplay, txtAssessmentTitle, txtAssessmentExplanation;

    // Section 2: Trend & Rate Analysis
    private TextView txtCurrentLevelVal, txtPastLevelVal, txtRateOfChangeVal, txtTrendStatus;

    // Section 3: Mathematical Forecasting
    private TextView txtPredictedRiskBadge;
    private TextView txtEst10MinVal, txtEst10MinRisk;
    private TextView txtEst20MinVal, txtEst20MinRisk;
    private TextView txtEst30MinVal, txtEst30MinRisk;

    // Section 4: Historical Graph
    private WaterLevelChartView waterLevelChart;

    // Section 5 & 6: Explanation & Recommendations
    private TextView txtPredictionExplanation, txtRecommendation;
    private ImageView imgRecommendationIcon;

    // Database & State
    private DatabaseReference databaseRef;
    private StationFeed currentFeed;
    private StationFeed historyFeed;
    private java.util.Map<String, DataSnapshot> historyByStation = java.util.Collections.emptyMap();
    private StationFeed.Reading liveReading;
    private String requestedAdviceStation;
    private String requestedAdviceStatus;
    private long requestedAdviceAt;
    private String localRecommendation;
    private static final long ADVICE_REFRESH_MS = 120_000L;
    private String contextualAdvice;
    private int adviceRequest;

    private String stationId = "ST001";
    private double currentWaterLevel = -1.0;
    private boolean hasValidCurrentReading = false;
    private FirebaseAIHelper aiHelper;

    // Historical readings container
    private static class ReadingPoint {
        final long timestampMs;
        final double levelCm;

        ReadingPoint(long timestampMs, double levelCm) {
            this.timestampMs = timestampMs;
            this.levelCm = levelCm;
        }
    }

    private final List<ReadingPoint> historicalReadings = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_analytics);

        if (getIntent().hasExtra("station_id")) {
            stationId = getIntent().getStringExtra("station_id");
            FloodStatusHelper.saveSelectedStation(this, stationId, FloodStatusHelper.getStationDisplayName(stationId));
        } else {
            stationId = FloodStatusHelper.getSavedStationId(this);
        }

        try {
            aiHelper = new FirebaseAIHelper();
        } catch (Throwable t) {
            Log.e(TAG, "AI Helper init note: " + t.getMessage());
        }

        initViews();
        setupToolbar();

        databaseRef = FirebaseDatabase.getInstance(DB_URL).getReference();

        loadAnalyticsData();
    }

    private void initViews() {
        txtAnalyticsStation = findViewById(R.id.txtAnalyticsStation);
        btnChangeStationAnalytics = findViewById(R.id.btnChangeStationAnalytics);
        cardStationSelector = findViewById(R.id.cardStationSelector);

        loadingLayout = findViewById(R.id.loadingLayout);
        emptyStateLayout = findViewById(R.id.emptyStateLayout);
        txtEmptyMessage = findViewById(R.id.txtEmptyMessage);
        btnRetryAnalytics = findViewById(R.id.btnRetryAnalytics);
        contentScrollView = findViewById(R.id.contentScrollView);

        txtAssessmentBadge = findViewById(R.id.txtAssessmentBadge);
        txtCurrentWaterLevelDisplay = findViewById(R.id.txtCurrentWaterLevelDisplay);
        txtAssessmentTitle = findViewById(R.id.txtAssessmentTitle);
        txtAssessmentExplanation = findViewById(R.id.txtAssessmentExplanation);

        txtCurrentLevelVal = findViewById(R.id.txtCurrentLevelVal);
        txtPastLevelVal = findViewById(R.id.txtPastLevelVal);
        txtRateOfChangeVal = findViewById(R.id.txtRateOfChangeVal);
        txtTrendStatus = findViewById(R.id.txtTrendStatus);

        txtPredictedRiskBadge = findViewById(R.id.txtPredictedRiskBadge);
        txtEst10MinVal = findViewById(R.id.txtEst10MinVal);
        txtEst10MinRisk = findViewById(R.id.txtEst10MinRisk);
        txtEst20MinVal = findViewById(R.id.txtEst20MinVal);
        txtEst20MinRisk = findViewById(R.id.txtEst20MinRisk);
        txtEst30MinVal = findViewById(R.id.txtEst30MinVal);
        txtEst30MinRisk = findViewById(R.id.txtEst30MinRisk);

        waterLevelChart = findViewById(R.id.waterLevelChart);
        txtPredictionExplanation = findViewById(R.id.txtPredictionExplanation);
        txtRecommendation = findViewById(R.id.txtRecommendation);
        imgRecommendationIcon = findViewById(R.id.imgRecommendationIcon);

        updateStationTitle();

        if (cardStationSelector != null) {
            cardStationSelector.setOnClickListener(v -> showStationSelectionDialog());
        }
        if (btnChangeStationAnalytics != null) {
            btnChangeStationAnalytics.setOnClickListener(v -> showStationSelectionDialog());
        }
        if (btnRetryAnalytics != null) {
            btnRetryAnalytics.setOnClickListener(v -> loadAnalyticsData());
        }
    }

    private void setupToolbar() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        SafeAreaHelper.apply(this, findViewById(R.id.includeToolbar), null);

        if (toolbar != null) {
            toolbar.setTitle("Flood Analytics");
            toolbar.setNavigationOnClickListener(v -> finish());
        }
    }

    private void updateStationTitle() {
        String displayName = FloodStatusHelper.getStationDisplayName(stationId);
        if (txtAnalyticsStation != null) {
            txtAnalyticsStation.setText(String.format("Station: %s (%s)", displayName, stationId));
        }
    }

    private void showStationSelectionDialog() {
        final String[] ids = FloodStatusHelper.STATION_IDS;
        final String[] names = FloodStatusHelper.STATION_NAMES;

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select Area / Barangay");
        builder.setItems(names, (dialog, which) -> {
            stationId = ids[which];
            FloodStatusHelper.saveSelectedStation(this, stationId, names[which]);

            Intent serviceIntent = new Intent(this, FloodMonitorService.class);
            serviceIntent.putExtra("station_id", stationId);
            serviceIntent.putExtra("station_name", names[which]);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }

            updateStationTitle();
            loadAnalyticsData();
        });
        builder.show();
    }

    private void showLoading(boolean show) {
        if (loadingLayout != null) loadingLayout.setVisibility(show ? View.VISIBLE : View.GONE);
        if (emptyStateLayout != null) emptyStateLayout.setVisibility(View.GONE);
        if (contentScrollView != null) contentScrollView.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    private void showError(String message) {
        if (loadingLayout != null) loadingLayout.setVisibility(View.GONE);
        if (contentScrollView != null) contentScrollView.setVisibility(View.GONE);
        if (emptyStateLayout != null) {
            emptyStateLayout.setVisibility(View.VISIBLE);
            if (txtEmptyMessage != null) txtEmptyMessage.setText(message);
        }
    }

    private void detachListeners() {
        if (currentFeed != null) currentFeed.close();
        if (historyFeed != null) historyFeed.close();
    }

    private void loadAnalyticsData() {
        showLoading(true);
        detachListeners();
        historyByStation = java.util.Collections.emptyMap();
        liveReading = null;
        hasValidCurrentReading = false;
        adviceRequest++;
        currentFeed = StationFeed.current(databaseRef, stationId, reading -> {
            if (isFinishing() || isDestroyed()) return;
            liveReading = reading;
            refreshAnalytics();
        });
        historyFeed = StationFeed.history(databaseRef, stationId, history -> {
            if (isFinishing() || isDestroyed()) return;
            historyByStation = history;
            refreshAnalytics();
        });
    }

    private void refreshAnalytics() {
        hasValidCurrentReading = liveReading != null;
        currentWaterLevel = hasValidCurrentReading ? liveReading.level : -1.0;
        historicalReadings.clear();
        if (hasValidCurrentReading) {
            DataSnapshot history = historyByStation.get(liveReading.stationId);
            if (history != null) {
                for (DataSnapshot point : history.getChildren()) addSnapshotToHistoricalReadings(point);
            }
            historicalReadings.add(new ReadingPoint(liveReading.timestamp, liveReading.level));
        } else {
            requestedAdviceStation = null;
            contextualAdvice = null;
            DataSnapshot history = historyByStation.get(stationId);
            if (history != null) {
                for (DataSnapshot point : history.getChildren()) addSnapshotToHistoricalReadings(point);
            }
        }
        historicalReadings.sort((a, b) -> Long.compare(a.timestampMs, b.timestampMs));
        performAnalyticsAndForecasting();
    }

    private void addSnapshotToHistoricalReadings(DataSnapshot data) {
        Object val = FloodStatusHelper.getWaterLevelValueFromSnapshot(data);
        Object tsObj = FloodStatusHelper.getTimestampValueFromSnapshot(data);

        if (val != null && FloodStatusHelper.isValidWaterLevelReading(val)) {
            double lvl = FloodStatusHelper.parseWaterLevel(val);
            long ts = FloodStatusHelper.parseTimestampToMillis(tsObj);
            long now = System.currentTimeMillis();
            if (ts > 0 && ts <= now + 60000L) {
                historicalReadings.add(new ReadingPoint(ts, lvl));
            }
        }
    }

    private void performAnalyticsAndForecasting() {

        showLoading(false);

        // Handle Offline Station where live current sensor is disconnected
        if (!hasValidCurrentReading) {
            showOfflineDataState();
            return;
        }

        double levelToDisplay = currentWaterLevel;

        // 1. Current Risk Classification (Deterministic using FloodStatusHelper)
        String currentRiskStatus = FloodStatusHelper.getStatus(levelToDisplay);
        int currentStatusColor = FloodStatusHelper.getStatusColor(this, levelToDisplay);

        if (txtAssessmentBadge != null) {
            txtAssessmentBadge.setText(currentRiskStatus);
            txtAssessmentBadge.setBackgroundResource(getBadgeDrawableRes(currentRiskStatus));
        }
        if (txtCurrentWaterLevelDisplay != null) {
            txtCurrentWaterLevelDisplay.setText(String.format(Locale.getDefault(), "%.1f cm", levelToDisplay));
            txtCurrentWaterLevelDisplay.setTextColor(currentStatusColor);
        }
        if (txtAssessmentTitle != null) {
            String title = currentRiskStatus + " Condition Classification";
            if (StationFeed.ALL_LOCATIONS.equals(stationId)) {
                title += " · Highest: " + FloodStatusHelper.getStationDisplayName(liveReading.stationId);
            }
            txtAssessmentTitle.setText(title);
        }
        if (txtAssessmentExplanation != null) {
            txtAssessmentExplanation.setText(FloodStatusHelper.getStatusDescription(levelToDisplay));
        }

        // 2. Historical Trend Analysis & Rate of Change Calculation
        long now = System.currentTimeMillis();
        long oneHourAgo = now - 3600000L;
        double level1HourAgo = -1.0;

        for (int i = historicalReadings.size() - 1; i >= 0; i--) {
            ReadingPoint pt = historicalReadings.get(i);
            if (pt.timestampMs <= oneHourAgo) {
                level1HourAgo = pt.levelCm;
                break;
            }
        }
        // Linear Regression over recent time window
        long analysisCutoff = now - (2 * 3600000L);
        List<ReadingPoint> recentPoints = new ArrayList<>();
        for (ReadingPoint pt : historicalReadings) {
            if (pt.timestampMs >= analysisCutoff) {
                recentPoints.add(pt);
            }
        }
        double slopePerMinute = 0.0;
        boolean hasForecast = false;
        if (recentPoints.size() >= 2) {
            double sumX = 0, sumY = 0, sumXY = 0, sumXX = 0;
            long refTime = recentPoints.get(recentPoints.size() - 1).timestampMs;

            for (ReadingPoint pt : recentPoints) {
                double xMins = (pt.timestampMs - refTime) / 60000.0;
                double yLevel = pt.levelCm;

                sumX += xMins;
                sumY += yLevel;
                sumXY += (xMins * yLevel);
                sumXX += (xMins * xMins);
            }

            int n = recentPoints.size();
            double denominator = (n * sumXX) - (sumX * sumX);
            if (Math.abs(denominator) > 1e-6) {
                hasForecast = true;
                slopePerMinute = ((n * sumXY) - (sumX * sumY)) / denominator;
                if (slopePerMinute > 2.0) slopePerMinute = 2.0;
                if (slopePerMinute < -2.0) slopePerMinute = -2.0;
            }
        }

        double ratePer10Mins = slopePerMinute * 10.0;

        String trendDirection;
        if (!hasForecast) {
            trendDirection = "N/A";
        } else if (ratePer10Mins > 0.5) {
            trendDirection = FloodStatusHelper.TREND_RISING;
        } else if (ratePer10Mins < -0.5) {
            trendDirection = FloodStatusHelper.TREND_FALLING;
        } else {
            trendDirection = FloodStatusHelper.TREND_STABLE;
        }

        int trendColor = FloodStatusHelper.getTrendColor(this, trendDirection);

        if (txtCurrentLevelVal != null) {
            txtCurrentLevelVal.setText(String.format(Locale.getDefault(), "%.1f cm", levelToDisplay));
        }
        if (txtPastLevelVal != null) {
            txtPastLevelVal.setText(level1HourAgo < 0 ? "N/A" : String.format(Locale.getDefault(), "%.1f cm", level1HourAgo));
        }
        if (txtRateOfChangeVal != null) {
            String sign = ratePer10Mins > 0 ? "+" : "";
            txtRateOfChangeVal.setText(hasForecast
                    ? String.format(Locale.getDefault(), "%s%.1f cm / 10m", sign, ratePer10Mins)
                    : "N/A");
        }
        if (txtTrendStatus != null) {
            txtTrendStatus.setText(trendDirection);
            txtTrendStatus.setTextColor(trendColor);
        }

        // 3. Mathematical Forecasting (+10m, +20m, +30m Projections via Linear Regression)
        double est10Min = Math.max(0.0, levelToDisplay + (slopePerMinute * 10.0));
        double est20Min = Math.max(0.0, levelToDisplay + (slopePerMinute * 20.0));
        double est30Min = Math.max(0.0, levelToDisplay + (slopePerMinute * 30.0));

        String risk10Min = showProjection(txtEst10MinVal, txtEst10MinRisk, est10Min, hasForecast);
        String risk20Min = showProjection(txtEst20MinVal, txtEst20MinRisk, est20Min, hasForecast);
        String risk30Min = showProjection(txtEst30MinVal, txtEst30MinRisk, est30Min, hasForecast);

        String overallPredictedRisk = hasForecast ? getHighestRisk(risk10Min, risk20Min, risk30Min) : "N/A";

        if (txtPredictedRiskBadge != null) {
            txtPredictedRiskBadge.setText(String.format("PREDICTED: %s", overallPredictedRisk));
            txtPredictedRiskBadge.setBackgroundResource(getBadgeDrawableRes(overallPredictedRisk));
        }

        // 4. Update Historical Graph
        if (waterLevelChart != null) {
            List<WaterLevelChartView.ChartPoint> chartPoints = new ArrayList<>();
            for (ReadingPoint pt : historicalReadings) {
                chartPoints.add(new WaterLevelChartView.ChartPoint(pt.timestampMs, pt.levelCm));
            }
            waterLevelChart.setChartData(chartPoints);
        }

        // 5. Generate Prediction Explanation Narrative
        String explanationText = hasForecast
                ? buildPredictionExplanation(levelToDisplay, currentRiskStatus, trendDirection, ratePer10Mins, slopePerMinute, est10Min, est20Min, est30Min)
                : "Forecast unavailable. At least two recent readings at different times are required.";
        if (txtPredictionExplanation != null) {
            txtPredictionExplanation.setText(explanationText);
        }

        // 6. Actionable Safety Recommendation (Gemini AI with Local Fallback)
        localRecommendation = buildSafetyRecommendation(currentRiskStatus, overallPredictedRisk, trendDirection);
        if (txtRecommendation != null) {
            txtRecommendation.setText(localRecommendation);
        }
        if (imgRecommendationIcon != null) {
            imgRecommendationIcon.setColorFilter(currentStatusColor);
        }

        String sourceId = liveReading.stationId;
        double pastLevel = level1HourAgo;
        long elapsed = SystemClock.elapsedRealtime();
        if (sourceId.equals(requestedAdviceStation)
                && currentRiskStatus.equals(requestedAdviceStatus)
                && elapsed - requestedAdviceAt < ADVICE_REFRESH_MS) {
            if (contextualAdvice != null && txtRecommendation != null) {
                txtRecommendation.setText(localRecommendation + "\n\n" + contextualAdvice);
            }
            return;
        }
        requestedAdviceStation = sourceId;
        requestedAdviceStatus = currentRiskStatus;
        requestedAdviceAt = elapsed;
        contextualAdvice = null;
        int request = ++adviceRequest;
        if (aiHelper != null) {
            aiHelper.generateAnalyticsInsight(FloodStatusHelper.getStationDisplayName(sourceId),
                    levelToDisplay, pastLevel, new FirebaseAIHelper.AICallback() {
                @Override
                public void onSuccess(String result) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || !hasValidCurrentReading
                                || request != adviceRequest) return;
                        try {
                            if (result != null && result.trim().startsWith("{")) {
                                org.json.JSONObject json = new org.json.JSONObject(result);
                                String rec = json.optString("recommendation", "");
                                if (!rec.isEmpty() && txtRecommendation != null) {
                                    contextualAdvice = "AI CONTEXTUAL ADVISORY: " + rec;
                                    txtRecommendation.setText(localRecommendation + "\n\n" + contextualAdvice);
                                }
                            }
                        } catch (org.json.JSONException ignored) {}
                    });
                }

                @Override
                public void onError(Throwable error) {
                    // Keep the local recommendation.
                }
            });
        }
    }

    private String showProjection(TextView value, TextView badge, double estimate, boolean hasForecast) {
        String risk = hasForecast ? FloodStatusHelper.getStatus(estimate) : "N/A";
        if (value != null) {
            value.setText(hasForecast ? String.format(Locale.getDefault(), "%.1f cm", estimate) : "N/A");
        }
        if (badge != null) {
            badge.setText(risk);
            badge.setBackgroundResource(getBadgeDrawableRes(risk));
        }
        return risk;
    }

    private void showOfflineDataState() {
        showLoading(false);

        if (txtAssessmentBadge != null) {
            txtAssessmentBadge.setText("NO DATA");
            txtAssessmentBadge.setBackgroundResource(R.drawable.bg_badge_nodata);
        }
        if (txtCurrentWaterLevelDisplay != null) {
            txtCurrentWaterLevelDisplay.setText("--.- cm");
            txtCurrentWaterLevelDisplay.setTextColor(getColor(R.color.text_secondary));
        }
        if (txtAssessmentTitle != null) {
            txtAssessmentTitle.setText("Sensor Disconnected / Offline");
        }
        if (txtAssessmentExplanation != null) {
            txtAssessmentExplanation.setText("No fresh sensor readings are available for " + FloodStatusHelper.getStationDisplayName(stationId) + ".");
        }

        if (txtCurrentLevelVal != null) txtCurrentLevelVal.setText("N/A");
        if (txtPastLevelVal != null) txtPastLevelVal.setText("N/A");
        if (txtRateOfChangeVal != null) txtRateOfChangeVal.setText("N/A");
        if (txtTrendStatus != null) {
            txtTrendStatus.setText("OFFLINE");
            txtTrendStatus.setTextColor(getColor(R.color.text_secondary));
        }

        if (txtEst10MinVal != null) txtEst10MinVal.setText("N/A");
        if (txtEst10MinRisk != null) {
            txtEst10MinRisk.setText("OFFLINE");
            txtEst10MinRisk.setBackgroundResource(R.drawable.bg_badge_nodata);
        }

        if (txtEst20MinVal != null) txtEst20MinVal.setText("N/A");
        if (txtEst20MinRisk != null) {
            txtEst20MinRisk.setText("OFFLINE");
            txtEst20MinRisk.setBackgroundResource(R.drawable.bg_badge_nodata);
        }

        if (txtEst30MinVal != null) txtEst30MinVal.setText("N/A");
        if (txtEst30MinRisk != null) {
            txtEst30MinRisk.setText("OFFLINE");
            txtEst30MinRisk.setBackgroundResource(R.drawable.bg_badge_nodata);
        }

        if (txtPredictedRiskBadge != null) {
            txtPredictedRiskBadge.setText("PREDICTED: OFFLINE");
            txtPredictedRiskBadge.setBackgroundResource(R.drawable.bg_badge_nodata);
        }

        if (waterLevelChart != null) {
            List<WaterLevelChartView.ChartPoint> chartPoints = new ArrayList<>();
            for (ReadingPoint pt : historicalReadings) {
                chartPoints.add(new WaterLevelChartView.ChartPoint(pt.timestampMs, pt.levelCm));
            }
            waterLevelChart.setChartData(chartPoints);
        }

        if (txtPredictionExplanation != null) {
            txtPredictionExplanation.setText("Live sensor stream disconnected. Mathematical forecasting suspended until sensor reconnects.");
        }

        if (txtRecommendation != null) {
            txtRecommendation.setText("SENSOR DISCONNECTED: Live data unavailable for station " + FloodStatusHelper.getStationDisplayName(stationId) + ". Please check other neighboring stations or official PAGASA advisories.");
        }

        if (imgRecommendationIcon != null) {
            imgRecommendationIcon.setColorFilter(getColor(R.color.text_secondary));
        }
    }

    private int getBadgeDrawableRes(String status) {
        if (FloodStatusHelper.STATUS_SAFE.equalsIgnoreCase(status)) {
            return R.drawable.bg_badge_safe;
        } else if (FloodStatusHelper.STATUS_WARNING.equalsIgnoreCase(status)) {
            return R.drawable.bg_badge_warning;
        } else if (FloodStatusHelper.isDangerOrCritical(status)) {
            return R.drawable.bg_badge_critical;
        } else {
            return R.drawable.bg_badge_nodata;
        }
    }

    private String getHighestRisk(String... risks) {
        boolean hasCritical = false;
        boolean hasWarning = false;

        for (String r : risks) {
            if (FloodStatusHelper.isDangerOrCritical(r)) hasCritical = true;
            else if (FloodStatusHelper.STATUS_WARNING.equalsIgnoreCase(r)) hasWarning = true;
        }

        if (hasCritical) return FloodStatusHelper.STATUS_DANGER;
        if (hasWarning) return FloodStatusHelper.STATUS_WARNING;
        return FloodStatusHelper.STATUS_SAFE;
    }

    private String buildPredictionExplanation(double currentLevel, String currentStatus, String trend, double ratePer10Min, double slopePerMinute, double est10, double est20, double est30) {
        String stationName = FloodStatusHelper.getStationDisplayName(stationId);
        StringBuilder sb = new StringBuilder();

        sb.append(String.format(Locale.getDefault(),
                "The water level at %s is currently %.1f cm (%s condition) and is %s at approximately %.1f cm every 10 minutes.\n\n",
                stationName, currentLevel, currentStatus, trend.toLowerCase(), Math.abs(ratePer10Min)));

        sb.append(String.format(Locale.getDefault(),
                "Mathematical Forecasting (Linear Trend Model):\n" +
                        "• Estimated level in +10 mins: %.1f cm (%s)\n" +
                        "• Estimated level in +20 mins: %.1f cm (%s)\n" +
                        "• Estimated level in +30 mins: %.1f cm (%s)\n\n",
                est10, FloodStatusHelper.getStatus(est10),
                est20, FloodStatusHelper.getStatus(est20),
                est30, FloodStatusHelper.getStatus(est30)));

        if (slopePerMinute > 0.05) {
            if (currentLevel <= 50.0 && est30 > 50.0) {
                double minsToWarning = (50.0 - currentLevel) / slopePerMinute;
                sb.append(String.format(Locale.getDefault(),
                        "Threshold Analysis: Water level is projected to cross the WARNING threshold (50.0 cm) within approximately %.0f minutes.\n\n",
                        minsToWarning));
            } else if (currentLevel <= 70.0 && est30 > 70.0) {
                double minsToCritical = (70.0 - currentLevel) / slopePerMinute;
                sb.append(String.format(Locale.getDefault(),
                        "Threshold Warning: Water level is projected to reach the DANGER threshold (70.0 cm) within approximately %.0f minutes!\n\n",
                        minsToCritical));
            }
        }

        return sb.toString();
    }

    private String buildSafetyRecommendation(String currentStatus, String predictedStatus, String trend) {
        if (FloodStatusHelper.isDangerOrCritical(currentStatus) || FloodStatusHelper.isDangerOrCritical(predictedStatus)) {
            return "DANGER WARNING: Water level is at or approaching danger levels (>70 cm). Residents in low-lying barangays should prepare for immediate evacuation. Keep emergency kits, flashlights, and communications ready.";
        } else if (FloodStatusHelper.STATUS_WARNING.equalsIgnoreCase(currentStatus) || FloodStatusHelper.STATUS_WARNING.equalsIgnoreCase(predictedStatus)) {
            String conditions = "N/A".equals(trend) ? "Water level is elevated."
                    : "Water level is at or approaching warning levels. Trend: " + trend.toLowerCase(Locale.ROOT) + ".";
            return "WARNING ADVISORY: " + conditions + " Stay alert, secure household items, and monitor official barangay and PAGASA weather announcements.";
        } else {
            return "CURRENT READING: The station water level is within the safe range (50 cm or below). Continue to monitor local advisories.";
        }
    }

    @Override
    protected void onDestroy() {
        detachListeners();
        super.onDestroy();
    }
}
