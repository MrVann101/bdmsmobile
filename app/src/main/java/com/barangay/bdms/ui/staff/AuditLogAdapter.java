package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.AuditLog;
import com.barangay.bdms.ui.common.DateFormatUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Strictly read-only RecyclerView adapter for S8 Audit Log Viewer.
 */
public class AuditLogAdapter extends RecyclerView.Adapter<AuditLogAdapter.ViewHolder> {

    private final List<AuditLog> items = new ArrayList<>();
    private final Set<UUID> expandedIds = new HashSet<>();

    public void setItems(@NonNull List<AuditLog> logs) {
        items.clear();
        items.addAll(logs);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_audit_log, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AuditLog log = items.get(position);
        holder.tvAction.setText(log.getAction() != null ? log.getAction() : "ACTION");
        holder.tvTimestamp.setText(DateFormatUtils.formatDateTime(log.getCreatedAt()));

        String actorName = log.getPerformedByName();
        String actorEmail = log.getPerformedByEmail();
        String actorDisplay;
        if (actorName != null && !actorName.trim().isEmpty()) {
            actorDisplay = (actorEmail != null && !actorEmail.trim().isEmpty())
                    ? actorName + " (" + actorEmail + ")"
                    : actorName;
        } else if (log.getPerformedBy() != null) {
            actorDisplay = "User " + log.getPerformedBy();
        } else {
            actorDisplay = "Unknown actor";
        }
        holder.tvActor.setText(actorDisplay);

        String details = log.getDetails();
        holder.tvDetails.setText(details != null && !details.trim().isEmpty() ? details : log.describeAction());

        if (log.getTargetId() != null) {
            holder.tvTargetId.setVisibility(View.VISIBLE);
            holder.tvTargetId.setText("Target ID: " + log.getTargetId());
        } else {
            holder.tvTargetId.setVisibility(View.GONE);
        }

        String ip = log.getIpAddress() != null && !log.getIpAddress().trim().isEmpty()
                ? log.getIpAddress()
                : "N/A";
        holder.tvIp.setText("IP: " + ip);

        String ua = log.getUserAgent() != null && !log.getUserAgent().trim().isEmpty()
                ? log.getUserAgent()
                : "Unknown client";
        boolean expanded = log.getAuditLogId() != null && expandedIds.contains(log.getAuditLogId());
        holder.tvUserAgent.setMaxLines(expanded ? 10 : 2);
        holder.tvUserAgent.setText("Client: " + ua);

        holder.itemView.setOnClickListener(v -> {
            UUID id = log.getAuditLogId();
            if (id == null) return;
            if (expandedIds.contains(id)) {
                expandedIds.remove(id);
            } else {
                expandedIds.add(id);
            }
            int adapterPos = holder.getBindingAdapterPosition();
            if (adapterPos != RecyclerView.NO_POSITION) {
                notifyItemChanged(adapterPos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvAction;
        final TextView tvTimestamp;
        final TextView tvActor;
        final TextView tvDetails;
        final TextView tvTargetId;
        final TextView tvIp;
        final TextView tvUserAgent;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvAction = itemView.findViewById(R.id.tvAuditAction);
            tvTimestamp = itemView.findViewById(R.id.tvAuditTimestamp);
            tvActor = itemView.findViewById(R.id.tvAuditActor);
            tvDetails = itemView.findViewById(R.id.tvAuditDetails);
            tvTargetId = itemView.findViewById(R.id.tvAuditTargetId);
            tvIp = itemView.findViewById(R.id.tvAuditIp);
            tvUserAgent = itemView.findViewById(R.id.tvAuditUserAgent);
        }
    }
}
