package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;

import java.util.ArrayList;
import java.util.List;

/**
 * S10 Walk-In resident search adapter.
 * Displays ONLY non-sensitive fields: fullName, purok, email, mobileNumber.
 */
public class WalkInResidentAdapter extends RecyclerView.Adapter<WalkInResidentAdapter.ViewHolder> {

    public interface OnResidentSelectListener {
        void onResidentSelected(@NonNull Profile resident);
    }

    private final List<Profile> items = new ArrayList<>();
    private final OnResidentSelectListener listener;

    public WalkInResidentAdapter(@NonNull OnResidentSelectListener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<Profile> residents) {
        items.clear();
        items.addAll(residents);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_staff_walkin_resident, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Profile resident = items.get(position);
        holder.tvName.setText(resident.getFullName() != null ? resident.getFullName() : "Resident");
        holder.tvPurok.setText(resident.getPurok() != null ? resident.getPurok() : "Unassigned Purok");

        String email = resident.getEmail() != null ? resident.getEmail() : "—";
        String mobile = resident.getMobileNumber() != null && !resident.getMobileNumber().isEmpty()
                ? " • " + resident.getMobileNumber()
                : "";
        holder.tvContact.setText(email + mobile);

        holder.itemView.setOnClickListener(v -> listener.onResidentSelected(resident));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvPurok;
        final TextView tvContact;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvWalkInItemName);
            tvPurok = itemView.findViewById(R.id.tvWalkInItemPurok);
            tvContact = itemView.findViewById(R.id.tvWalkInItemContact);
        }
    }
}
