package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter for S11 Admin Notification Center.
 * Strictly binds Retry (enabled/visible ONLY for "failed") and Cancel (ONLY for "pending").
 */
public class NotificationCenterAdapter extends RecyclerView.Adapter<NotificationCenterAdapter.ViewHolder> {

    public interface ActionListener {
        void onRetry(@NonNull Notification notification);
        void onCancel(@NonNull Notification notification);
    }

    private final List<Notification> items = new ArrayList<>();
    private final ActionListener listener;

    public NotificationCenterAdapter(@NonNull ActionListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<Notification> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_notification, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Notification item = items.get(position);
        String status = item.getDeliveryStatus() != null
                ? item.getDeliveryStatus().trim().toLowerCase(Locale.US)
                : "pending";

        String typeText = item.getType() != null
                ? item.getType().replace('_', ' ').toUpperCase(Locale.US)
                : "NOTIFICATION";
        holder.tvType.setText(typeText);
        holder.badgeStatus.setStatus(status);
        holder.tvTitle.setText(item.getTitle() != null ? item.getTitle() : "Notification");

        String recipient;
        if (item.getRecipientName() != null && !item.getRecipientName().trim().isEmpty()) {
            recipient = item.getRecipientEmail() != null && !item.getRecipientEmail().trim().isEmpty()
                    ? "To: " + item.getRecipientName() + " (" + item.getRecipientEmail() + ")"
                    : "To: " + item.getRecipientName();
        } else if (item.getRecipientEmail() != null && !item.getRecipientEmail().trim().isEmpty()) {
            recipient = "To: " + item.getRecipientEmail();
        } else {
            recipient = "Recipient ID: " + (item.getUserId() != null ? item.getUserId() : "N/A");
        }
        holder.tvRecipient.setText(recipient);
        holder.tvMessage.setText(item.getMessage() != null ? item.getMessage() : "");

        String lastAttempt = item.getLastAttemptAt() != null
                ? DateFormatUtils.formatDateTime(item.getLastAttemptAt())
                : "Not attempted";
        String created = DateFormatUtils.formatDateTime(item.getCreatedAt());
        holder.tvAttempts.setText("Attempts: " + item.getDeliveryAttempts()
                + " • Last attempt: " + lastAttempt
                + " • Created: " + created);

        boolean isFailed = "failed".equals(status);
        boolean isPending = "pending".equals(status);

        if (isFailed && item.getFailureReason() != null && !item.getFailureReason().trim().isEmpty()) {
            holder.tvFailureReason.setVisibility(View.VISIBLE);
            holder.tvFailureReason.setText("Failure reason: " + item.getFailureReason().trim());
        } else {
            holder.tvFailureReason.setVisibility(View.GONE);
        }

        holder.btnRetry.setEnabled(isFailed);
        holder.btnRetry.setAlpha(isFailed ? 1.0f : 0.4f);
        holder.btnRetry.setOnClickListener(isFailed ? v -> listener.onRetry(item) : null);

        holder.btnCancel.setEnabled(isPending);
        holder.btnCancel.setAlpha(isPending ? 1.0f : 0.4f);
        holder.btnCancel.setOnClickListener(isPending ? v -> listener.onCancel(item) : null);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvType;
        final StatusBadge badgeStatus;
        final TextView tvTitle;
        final TextView tvRecipient;
        final TextView tvMessage;
        final TextView tvAttempts;
        final TextView tvFailureReason;
        final MaterialButton btnRetry;
        final MaterialButton btnCancel;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvType = itemView.findViewById(R.id.tvNotifType);
            badgeStatus = itemView.findViewById(R.id.badgeDeliveryStatus);
            tvTitle = itemView.findViewById(R.id.tvNotifTitle);
            tvRecipient = itemView.findViewById(R.id.tvNotifRecipient);
            tvMessage = itemView.findViewById(R.id.tvNotifMessage);
            tvAttempts = itemView.findViewById(R.id.tvNotifAttempts);
            tvFailureReason = itemView.findViewById(R.id.tvNotifFailureReason);
            btnRetry = itemView.findViewById(R.id.btnRetryNotif);
            btnCancel = itemView.findViewById(R.id.btnCancelNotif);
        }
    }
}
