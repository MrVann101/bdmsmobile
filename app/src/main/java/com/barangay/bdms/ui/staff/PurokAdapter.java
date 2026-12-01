package com.barangay.bdms.ui.staff;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.ui.common.DateFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Display-only RecyclerView adapter for S14 Purok Management.
 * Puroks are add-only in v1 (zero edit or delete buttons).
 */
public class PurokAdapter extends RecyclerView.Adapter<PurokAdapter.ViewHolder> {

    private final List<Purok> items = new ArrayList<>();

    public void setItems(@NonNull List<Purok> puroks) {
        items.clear();
        items.addAll(puroks);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_purok, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Purok purok = items.get(position);
        holder.tvName.setText(purok.getName() != null ? purok.getName() : "Unnamed Purok");

        String desc = purok.getDescription();
        if (desc != null && !desc.trim().isEmpty()) {
            holder.tvDescription.setVisibility(View.VISIBLE);
            holder.tvDescription.setText(desc.trim());
        } else {
            holder.tvDescription.setVisibility(View.GONE);
        }

        if (purok.getCreatedAt() != null) {
            holder.tvCreatedAt.setVisibility(View.VISIBLE);
            holder.tvCreatedAt.setText("Added " + DateFormatUtils.formatDateTime(purok.getCreatedAt()));
        } else {
            holder.tvCreatedAt.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvDescription;
        final TextView tvCreatedAt;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvPurokName);
            tvDescription = itemView.findViewById(R.id.tvPurokDescription);
            tvCreatedAt = itemView.findViewById(R.id.tvPurokCreatedAt);
        }
    }
}
