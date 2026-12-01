package com.barangay.bdms.ui.staff;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.DocumentRequest;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.StatusBadge;

import java.util.ArrayList;
import java.util.List;

public class StaffDocumentRequestAdapter extends RecyclerView.Adapter<StaffDocumentRequestAdapter.ViewHolder> {

    public interface OnRequestClickListener {
        void onRequestClick(@NonNull DocumentRequest request);
    }

    private final List<DocumentRequest> items = new ArrayList<>();
    private final OnRequestClickListener listener;

    public StaffDocumentRequestAdapter(@NonNull OnRequestClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<DocumentRequest> requests) {
        items.clear();
        items.addAll(requests);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_staff_document_request, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DocumentRequest req = items.get(position);
        Context ctx = holder.itemView.getContext();

        holder.tvDocType.setText(req.getDocumentType() != null ? req.getDocumentType() : "Document Request");
        holder.badgeStatus.setStatus(req.getStatus());

        String resident = req.getResidentName() != null && !req.getResidentName().isEmpty()
                ? req.getResidentName()
                : "Resident";
        String purokSuffix = req.getResidentPurok() != null && !req.getResidentPurok().isEmpty()
                ? " (" + req.getResidentPurok() + ")"
                : "";
        String control = req.getControlNumber() != null ? req.getControlNumber() : "Pending #";
        holder.tvResidentAndControl.setText(resident + purokSuffix + " • " + control);

        if (req.isWalkIn()) {
            styleFlag(ctx, holder.tvClearanceFlag, "Walk-In (Exempted)",
                    R.color.statusCompletedBg, R.color.statusCompletedText);
        } else if (req.isPurokClearanceVerified()) {
            styleFlag(ctx, holder.tvClearanceFlag, "Clearance Verified",
                    R.color.statusCompletedBg, R.color.statusCompletedText);
        } else {
            styleFlag(ctx, holder.tvClearanceFlag, "Clearance Unverified",
                    R.color.statusPendingBg, R.color.statusPendingText);
        }

        holder.tvDate.setText(DateFormatUtils.formatDateTime(req.getCreatedAt()));
        holder.itemView.setOnClickListener(v -> listener.onRequestClick(req));
    }

    private void styleFlag(Context ctx, TextView tv, String text, int bgRes, int textRes) {
        tv.setText(text);
        ViewCompat.setBackgroundTintList(tv, ContextCompat.getColorStateList(ctx, bgRes));
        tv.setTextColor(ContextCompat.getColor(ctx, textRes));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvDocType;
        final StatusBadge badgeStatus;
        final TextView tvResidentAndControl;
        final TextView tvClearanceFlag;
        final TextView tvDate;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDocType = itemView.findViewById(R.id.tvItemDocType);
            badgeStatus = itemView.findViewById(R.id.badgeItemStatus);
            tvResidentAndControl = itemView.findViewById(R.id.tvItemResidentAndControl);
            tvClearanceFlag = itemView.findViewById(R.id.tvItemClearanceFlag);
            tvDate = itemView.findViewById(R.id.tvItemDate);
        }
    }
}
