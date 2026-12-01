package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * S7 Relief Dispatch resident checklist adapter.
 * Already-served residents render greyed out and completely non-interactive.
 * Sensitive fields (ctcNumber, ctcOrNumber, disabilities, passwordHash) are never displayed.
 */
public class ReliefResidentAdapter extends RecyclerView.Adapter<ReliefResidentAdapter.ViewHolder> {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount);
    }

    private final List<Profile> residents = new ArrayList<>();
    private final Set<UUID> servedResidentIds = new HashSet<>();
    private final Set<UUID> selectedResidentIds = new HashSet<>();
    private final OnSelectionChangedListener listener;

    public ReliefResidentAdapter(@NonNull OnSelectionChangedListener listener) {
        this.listener = listener;
    }

    public void setData(@NonNull List<Profile> residentList, @NonNull Set<UUID> alreadyServed) {
        residents.clear();
        residents.addAll(residentList);
        servedResidentIds.clear();
        servedResidentIds.addAll(alreadyServed);
        // Never retain a served resident in the selectable set
        selectedResidentIds.removeAll(servedResidentIds);
        notifyDataSetChanged();
        listener.onSelectionChanged(selectedResidentIds.size());
    }

    public void markServed(@NonNull UUID residentId) {
        servedResidentIds.add(residentId);
        selectedResidentIds.remove(residentId);
        notifyDataSetChanged();
        listener.onSelectionChanged(selectedResidentIds.size());
    }

    @NonNull
    public List<Profile> getSelectedResidents() {
        List<Profile> selected = new ArrayList<>();
        for (Profile profile : residents) {
            if (profile.getId() != null
                    && selectedResidentIds.contains(profile.getId())
                    && !servedResidentIds.contains(profile.getId())) {
                selected.add(profile);
            }
        }
        return selected;
    }

    public int getUnservedCount() {
        int count = 0;
        for (Profile profile : residents) {
            if (profile.getId() != null && !servedResidentIds.contains(profile.getId())) {
                count++;
            }
        }
        return count;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_staff_relief_resident, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Profile resident = residents.get(position);
        UUID id = resident.getId();
        boolean isServed = id != null && servedResidentIds.contains(id);

        holder.tvName.setText(resident.getFullName() != null ? resident.getFullName() : "Resident");
        String purok = resident.getPurok() != null ? resident.getPurok() : "—";
        String mobile = resident.getMobileNumber() != null && !resident.getMobileNumber().isEmpty()
                ? resident.getMobileNumber()
                : "No mobile";
        holder.tvMeta.setText(purok + " • " + mobile);

        holder.cbSelected.setOnCheckedChangeListener(null);

        if (isServed) {
            // Hard rule: already-served residents are greyed out and completely non-interactive
            holder.cbSelected.setChecked(true);
            holder.cbSelected.setEnabled(false);
            holder.cbSelected.setClickable(false);
            holder.card.setEnabled(false);
            holder.card.setClickable(false);
            holder.card.setFocusable(false);
            holder.card.setAlpha(0.55f);
            holder.card.setOnClickListener(null);
            holder.badgeAlreadyServed.setVisibility(View.VISIBLE);
            holder.badgeAlreadyServed.setStatus("completed", "ALREADY SERVED");
        } else {
            boolean isChecked = id != null && selectedResidentIds.contains(id);
            holder.cbSelected.setChecked(isChecked);
            holder.cbSelected.setEnabled(true);
            holder.cbSelected.setClickable(true);
            holder.card.setEnabled(true);
            holder.card.setClickable(true);
            holder.card.setFocusable(true);
            holder.card.setAlpha(1.0f);
            holder.badgeAlreadyServed.setVisibility(View.GONE);

            holder.cbSelected.setOnCheckedChangeListener((buttonView, checked) -> {
                if (id == null) return;
                if (checked) {
                    selectedResidentIds.add(id);
                } else {
                    selectedResidentIds.remove(id);
                }
                listener.onSelectionChanged(selectedResidentIds.size());
            });
            holder.card.setOnClickListener(v -> holder.cbSelected.toggle());
        }
    }

    @Override
    public int getItemCount() {
        return residents.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final CheckBox cbSelected;
        final TextView tvName;
        final TextView tvMeta;
        final StatusBadge badgeAlreadyServed;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.cardReliefResident);
            cbSelected = itemView.findViewById(R.id.cbReliefResident);
            tvName = itemView.findViewById(R.id.tvReliefResidentName);
            tvMeta = itemView.findViewById(R.id.tvReliefResidentMeta);
            badgeAlreadyServed = itemView.findViewById(R.id.badgeAlreadyServed);
        }
    }
}
