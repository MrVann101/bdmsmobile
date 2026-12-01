package com.barangay.bdms.ui.staff;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.EmergencyReport;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class StaffEmergencyAdapter extends RecyclerView.Adapter<StaffEmergencyAdapter.ViewHolder> {

    public interface OnEmergencyActionListener {
        void onEmergencyClick(@NonNull EmergencyReport report);
        void onVerifyClick(@NonNull EmergencyReport report);
    }

    private final List<EmergencyReport> items = new ArrayList<>();
    private final OnEmergencyActionListener listener;

    public StaffEmergencyAdapter(@NonNull OnEmergencyActionListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<EmergencyReport> reports) {
        items.clear();
        items.addAll(reports);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_staff_emergency_report, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        EmergencyReport report = items.get(position);

        String disaster = report.getDisasterType() != null
                ? report.getDisasterType().toUpperCase(Locale.US)
                : "EMERGENCY";
        String purok = report.getPurok() != null ? report.getPurok() : "Unassigned";
        holder.tvTitle.setText(disaster + " • " + purok);
        holder.badgeStatus.setStatus(report.getStatus());

        String reporter = report.getResidentName() != null && !report.getResidentName().isEmpty()
                ? report.getResidentName()
                : "Resident";
        holder.tvMeta.setText(reporter + " • " + report.getHouseholdMembersAffected() + " household member(s) affected");

        if (report.getNeeds() != null && !report.getNeeds().isEmpty()) {
            holder.tvNeeds.setVisibility(View.VISIBLE);
            holder.tvNeeds.setText("Needs: " + TextUtils.join(", ", report.getNeeds()));
        } else {
            holder.tvNeeds.setVisibility(View.GONE);
        }

        holder.tvDate.setText(DateFormatUtils.formatDateTime(report.getCreatedAt()));

        boolean isReported = "reported".equalsIgnoreCase(report.getStatus());
        holder.btnVerify.setVisibility(isReported ? View.VISIBLE : View.GONE);
        holder.btnVerify.setOnClickListener(v -> listener.onVerifyClick(report));
        holder.itemView.setOnClickListener(v -> listener.onEmergencyClick(report));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle;
        final StatusBadge badgeStatus;
        final TextView tvMeta;
        final TextView tvNeeds;
        final TextView tvDate;
        final MaterialButton btnVerify;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvEmergencyItemTitle);
            badgeStatus = itemView.findViewById(R.id.badgeEmergencyItemStatus);
            tvMeta = itemView.findViewById(R.id.tvEmergencyItemMeta);
            tvNeeds = itemView.findViewById(R.id.tvEmergencyItemNeeds);
            tvDate = itemView.findViewById(R.id.tvEmergencyItemDate);
            btnVerify = itemView.findViewById(R.id.btnInlineVerifyEmergency);
        }
    }
}
