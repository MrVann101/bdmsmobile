package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter for S12 User Management.
 * Renders only safe profile columns (never passwordHash, ctcNumber, ctcOrNumber, or disabilities).
 */
public class UserManagementAdapter extends RecyclerView.Adapter<UserManagementAdapter.ViewHolder> {

    public interface UserActionListener {
        void onToggleActive(@NonNull Profile user, boolean newActive, @NonNull SwitchMaterial toggleView);
        void onRequestRoleChange(@NonNull Profile user);
    }

    private final List<Profile> items = new ArrayList<>();
    private final UserActionListener listener;
    @Nullable
    private final String currentAdminId;

    public UserManagementAdapter(@Nullable String currentAdminId, @NonNull UserActionListener listener) {
        this.currentAdminId = currentAdminId;
        this.listener = listener;
    }

    public void setItems(@NonNull List<Profile> users) {
        items.clear();
        items.addAll(users);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_user, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Profile user = items.get(position);
        boolean isSelf = currentAdminId != null
                && user.getId() != null
                && currentAdminId.equalsIgnoreCase(user.getId().toString());

        String name = user.getFullName() != null ? user.getFullName() : "Unnamed User";
        holder.tvFullName.setText(isSelf ? name + " (You)" : name);
        holder.tvEmail.setText(user.getEmail() != null ? user.getEmail() : "—");

        String role = user.getRole() != null ? user.getRole().trim().toLowerCase(Locale.US) : "resident";
        String roleStatusTone;
        if ("admin".equals(role)) {
            roleStatusTone = "rejected";
        } else if ("staff".equals(role)) {
            roleStatusTone = "processing";
        } else {
            roleStatusTone = "completed";
        }
        holder.badgeRole.setStatus(roleStatusTone, role.toUpperCase(Locale.US));

        String purok = user.getPurok() != null && !user.getPurok().trim().isEmpty()
                ? user.getPurok()
                : "Unassigned Purok";
        String mobile = user.getMobileNumber() != null && !user.getMobileNumber().trim().isEmpty()
                ? " • " + user.getMobileNumber()
                : "";
        holder.tvMeta.setText(purok + mobile);

        holder.switchActive.setOnCheckedChangeListener(null);
        holder.switchActive.setChecked(user.isActive());
        holder.switchActive.setText(user.isActive() ? "Active" : "Inactive");
        holder.switchActive.setEnabled(!isSelf);
        holder.switchActive.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!buttonView.isPressed()) return;
            listener.onToggleActive(user, isChecked, holder.switchActive);
        });

        holder.btnChangeRole.setEnabled(!isSelf);
        holder.btnChangeRole.setAlpha(isSelf ? 0.45f : 1.0f);
        holder.btnChangeRole.setOnClickListener(isSelf ? null : v -> listener.onRequestRoleChange(user));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvFullName;
        final TextView tvEmail;
        final StatusBadge badgeRole;
        final TextView tvMeta;
        final SwitchMaterial switchActive;
        final MaterialButton btnChangeRole;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvFullName = itemView.findViewById(R.id.tvUserFullName);
            tvEmail = itemView.findViewById(R.id.tvUserEmail);
            badgeRole = itemView.findViewById(R.id.badgeUserRole);
            tvMeta = itemView.findViewById(R.id.tvUserMeta);
            switchActive = itemView.findViewById(R.id.switchUserActive);
            btnChangeRole = itemView.findViewById(R.id.btnChangeRole);
        }
    }
}
