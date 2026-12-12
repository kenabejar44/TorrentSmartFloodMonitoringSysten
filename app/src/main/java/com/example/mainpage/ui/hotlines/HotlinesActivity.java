package com.example.mainpage.ui.hotlines;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.mainpage.R;
import com.example.mainpage.helpers.SafeAreaHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Emergency Hotlines Activity displaying official disaster and local emergency numbers.
 * Provides interactive action dialers using Intent.ACTION_DIAL.
 */
public class HotlinesActivity extends AppCompatActivity {

    public static class HotlineItem {
        final String name;
        final String number;

        public HotlineItem(String name, String number) {
            this.name = name;
            this.number = number;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hotlines);

        com.google.android.material.appbar.MaterialToolbar toolbar = findViewById(R.id.toolbar);
        SafeAreaHelper.apply(this, findViewById(R.id.includeToolbar), null);

        if (toolbar != null) {
            toolbar.setTitle("Emergency Hotlines");
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        RecyclerView recyclerView = findViewById(R.id.recyclerHotlines);
        if (recyclerView != null) {
            recyclerView.setLayoutManager(new LinearLayoutManager(this));
            recyclerView.setAdapter(new HotlinesAdapter(getSampleHotlines(), this::dialNumber));
        }
    }

    private List<HotlineItem> getSampleHotlines() {
        List<HotlineItem> items = new ArrayList<>();
        items.add(new HotlineItem("Muntinlupa Emergency Hotline", "137-175"));
        items.add(new HotlineItem("Muntinlupa Emergency Landline", "(02) 8373-5165"));
        items.add(new HotlineItem("Muntinlupa Hotline Smart", "09215427123"));
        items.add(new HotlineItem("Muntinlupa Hotline Globe", "09272579322"));
        items.add(new HotlineItem("National Emergency Hotline", "911"));
        items.add(new HotlineItem("Philippine Red Cross", "143"));
        items.add(new HotlineItem("PAGASA Weather Bureau", "(02) 8284-0800"));
        items.add(new HotlineItem("NDRRMC Operations Center", "(02) 8911-1406"));
        return items;
    }

    private void dialNumber(String rawNumber) {
        try {
            String cleanNumber = rawNumber.replaceAll("[^0-9+]", "");
            Intent intent = new Intent(Intent.ACTION_DIAL);
            intent.setData(Uri.parse("tel:" + cleanNumber));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open phone dialer.", Toast.LENGTH_SHORT).show();
        }
    }

    private interface OnHotlineClickListener {
        void onClick(String number);
    }

    private static class HotlinesAdapter extends RecyclerView.Adapter<HotlinesAdapter.ViewHolder> {
        private final List<HotlineItem> items;
        private final OnHotlineClickListener listener;

        HotlinesAdapter(List<HotlineItem> items, OnHotlineClickListener listener) {
            this.items = items;
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_hotline, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            HotlineItem item = items.get(position);
            holder.txtTitle.setText(item.name);
            holder.txtNumber.setText(item.number);

            holder.itemView.setOnClickListener(v -> listener.onClick(item.number));
            holder.btnCall.setOnClickListener(v -> listener.onClick(item.number));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView txtTitle, txtNumber;
            View btnCall;

            ViewHolder(View itemView) {
                super(itemView);
                txtTitle = itemView.findViewById(R.id.txtHotlineTitle);
                txtNumber = itemView.findViewById(R.id.txtHotlineNumber);
                btnCall = itemView.findViewById(R.id.btnCall);
            }
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        Configuration override = new Configuration(newBase.getResources().getConfiguration());
        override.fontScale = 1.0f;
        applyOverrideConfiguration(override);
        super.attachBaseContext(newBase);
    }
}
