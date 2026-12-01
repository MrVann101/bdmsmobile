package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.AuditLog;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Collections;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S8 — Audit Log Viewer (Admin-only, strictly read-only).
 * Replaces the drifted Evacuation Center Operations mockup.
 */
public class AuditLogFragment extends Fragment {

    private static final String[][] ACTION_FILTERS = new String[][]{
            {"All Actions", null},
            {"User Created", "ADMIN_USER_CREATED"},
            {"Role Changed", "USER_ROLE_CHANGED"},
            {"Active Toggled", "USER_ACTIVE_CHANGED"},
            {"Template Updated", "TEMPLATE_UPDATED"},
            {"Purok Added", "PUROK_ADDED"},
            {"Notif Retried", "NOTIFICATION_RETRIED"},
            {"Notif Cancelled", "NOTIFICATION_CANCELLED"},
            {"Status Change", "STATUS_CHANGE"},
            {"Relief Dispatched", "RELIEF_DISPATCHED"},
            {"Complaint Resolved", "COMPLAINT_RESOLVED"}
    };

    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    private BdmsRepository repository;
    private AuditLogAdapter adapter;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyState;
    private LoadingOverlay loadingOverlay;
    private TextInputEditText etSearch;

    @Nullable
    private String selectedAction = null;
    private String currentQuery = "";
    private Call<List<AuditLog>> activeCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s8_audit_log, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        swipeRefresh = view.findViewById(R.id.swipeAuditLog);
        emptyState = view.findViewById(R.id.emptyAuditLogs);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        etSearch = view.findViewById(R.id.etAuditSearch);

        StatusBadge badgeReadOnly = view.findViewById(R.id.badgeAuditReadOnly);
        badgeReadOnly.setStatus("cancelled", "READ-ONLY");

        view.findViewById(R.id.btnBackAuditLog).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        RecyclerView rv = view.findViewById(R.id.rvAuditLogs);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new AuditLogAdapter();
        rv.setAdapter(adapter);

        emptyState.setMessage("No audit log records found.");

        setupActionChips(view.findViewById(R.id.chipGroupAuditActions));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                currentQuery = s != null ? s.toString().trim() : "";
                if (pendingSearch != null) {
                    debounceHandler.removeCallbacks(pendingSearch);
                }
                pendingSearch = () -> fetchAuditLogs(false);
                debounceHandler.postDelayed(pendingSearch, 300);
            }
        });

        swipeRefresh.setOnRefreshListener(() -> fetchAuditLogs(false));
        fetchAuditLogs(true);
    }

    private void setupActionChips(ChipGroup group) {
        group.removeAllViews();
        for (int i = 0; i < ACTION_FILTERS.length; i++) {
            String label = ACTION_FILTERS[i][0];
            String actionValue = ACTION_FILTERS[i][1];

            Chip chip = new Chip(requireContext());
            chip.setId(View.generateViewId());
            chip.setText(label);
            chip.setCheckable(true);
            chip.setChecked(i == 0);
            chip.setOnClickListener(v -> {
                selectedAction = actionValue;
                fetchAuditLogs(true);
            });
            group.addView(chip);
        }
    }

    private void fetchAuditLogs(boolean showBlockingOverlay) {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        if (activeCall != null) {
            activeCall.cancel();
        }
        if (showBlockingOverlay) {
            loadingOverlay.show();
        }

        String qParam = currentQuery.isEmpty() ? null : currentQuery;
        activeCall = repository.getAuditLogs(selectedAction, qParam);
        activeCall.enqueue(new Callback<List<AuditLog>>() {
            @Override
            public void onResponse(
                    @NonNull Call<List<AuditLog>> call,
                    @NonNull Response<List<AuditLog>> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);

                if (response.isSuccessful() && response.body() != null) {
                    List<AuditLog> logs = response.body();
                    adapter.setItems(logs);
                    emptyState.setVisibility(logs.isEmpty() ? View.VISIBLE : View.GONE);
                } else {
                    adapter.setItems(Collections.emptyList());
                    emptyState.setVisibility(View.VISIBLE);
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load audit logs."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<AuditLog>> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error loading audit logs.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (pendingSearch != null) {
            debounceHandler.removeCallbacks(pendingSearch);
        }
        if (activeCall != null) {
            activeCall.cancel();
        }
        super.onDestroyView();
    }
}
