package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Complaint;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.StatusBadge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class StaffComplaintAdapter extends RecyclerView.Adapter<StaffComplaintAdapter.ViewHolder> {

    public interface OnComplaintClickListener {
        void onComplaintClick(@NonNull Complaint complaint);
    }

    private final List<Complaint> items = new ArrayList<>();
    private final OnComplaintClickListener listener;

    public StaffComplaintAdapter(@NonNull OnComplaintClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<Complaint> complaints) {
        items.clear();
        items.addAll(complaints);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_staff_complaint, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Complaint complaint = items.get(position);
        boolean isHigh = "high".equalsIgnoreCase(complaint.getPriority());
        boolean isOverdue = complaint.isOverdue();
        boolean isUrgent = isHigh || isOverdue;

        // Visual rule: solid red left-edge bar on high priority or overdue rows
        holder.viewUrgentBar.setVisibility(isUrgent ? View.VISIBLE : View.GONE);

        String category = complaint.getCategory() != null
                ? complaint.getCategory().toUpperCase(Locale.US)
                : "COMPLAINT";
        holder.tvCategory.setText(category);
        holder.badgeStatus.setStatus(complaint.getStatus());

        if (isUrgent) {
            holder.badgePriority.setVisibility(View.VISIBLE);
            holder.badgePriority.setStatus("high", isOverdue ? "OVERDUE" : "HIGH");
        } else {
            holder.badgePriority.setVisibility(View.GONE);
        }

        String reporter = complaint.getResidentName() != null && !complaint.getResidentName().isEmpty()
                ? complaint.getResidentName()
                : "Resident";
        String purok = complaint.getPurok() != null ? complaint.getPurok() : "Unassigned Purok";
        holder.tvReporter.setText(reporter + " • " + purok);

        holder.tvDescription.setText(complaint.getDescription() != null ? complaint.getDescription() : "");
        holder.tvSla.setText("SLA Due: " + DateFormatUtils.formatDateTime(complaint.getSlaDueAt())
                + " • Filed: " + DateFormatUtils.formatDateTime(complaint.getCreatedAt()));

        holder.itemView.setOnClickListener(v -> listener.onComplaintClick(complaint));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final View viewUrgentBar;
        final TextView tvCategory;
        final StatusBadge badgePriority;
        final StatusBadge badgeStatus;
        final TextView tvReporter;
        final TextView tvDescription;
        final TextView tvSla;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            viewUrgentBar = itemView.findViewById(R.id.viewComplaintUrgentBar);
            tvCategory = itemView.findViewById(R.id.tvComplaintCategory);
            badgePriority = itemView.findViewById(R.id.badgeComplaintPriority);
            badgeStatus = itemView.findViewById(R.id.badgeComplaintStatus);
            tvReporter = itemView.findViewById(R.id.tvComplaintReporter);
            tvDescription = itemView.findViewById(R.id.tvComplaintDescription);
            tvSla = itemView.findViewById(R.id.tvComplaintSla);
        }
    }
}
