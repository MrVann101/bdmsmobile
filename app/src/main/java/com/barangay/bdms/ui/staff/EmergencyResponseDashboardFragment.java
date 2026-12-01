package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.EmergencyReport;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.NotificationBellView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S5 — Emergency Response Dashboard (Staff/Admin).
 * Consumes server-grouped GET /api/emergency-reports/grouped-by-purok and renders
 * Purok filter chips + counts directly from the server map's keys (no client re-grouping).
 */
public class EmergencyResponseDashboardFragment extends Fragment {

    private static final String KEY_ALL = "__ALL__";

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyStateView;
    private LoadingOverlay loadingOverlay;
    private NotificationBellView notificationBell;
    private ChipGroup chipGroupPuroks;
    private StaffEmergencyAdapter adapter;

    private final Map<String, List<EmergencyReport>> groupedReports = new LinkedHashMap<>();
    private String selectedPurokKey = KEY_ALL;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s5_emergency_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        swipeRefresh = view.findViewById(R.id.swipeRefreshEmergencies);
        emptyStateView = view.findViewById(R.id.emptyStateView);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        notificationBell = view.findViewById(R.id.notificationBell);
        chipGroupPuroks = view.findViewById(R.id.chipGroupEmergencyPuroks);

        MaterialButton btnWalkIn = view.findViewById(R.id.btnWalkIn);
        btnWalkIn.setOnClickListener(v -> {
            if (getActivity() instanceof StaffMainActivity) {
                ((StaffMainActivity) getActivity()).openWalkInFlow();
            }
        });

        notificationBell.setOnBellClickListener(v -> {
            if (getActivity() instanceof StaffMainActivity) {
                ((StaffMainActivity) getActivity()).selectBottomTab(R.id.staffDashboardFragment, null);
            }
        });

        RecyclerView rv = view.findViewById(R.id.rvEmergencyReports);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new StaffEmergencyAdapter(new StaffEmergencyAdapter.OnEmergencyActionListener() {
            @Override
            public void onEmergencyClick(@NonNull EmergencyReport report) {
                if (report.getReportId() == null) return;
                Bundle args = new Bundle();
                args.putString(EmergencyReportDetailFragment.ARG_REPORT_ID, report.getReportId().toString());
                NavUtils.safeNavigate(EmergencyResponseDashboardFragment.this, R.id.action_emergencyDashboard_to_detail, args);
            }

            @Override
            public void onVerifyClick(@NonNull EmergencyReport report) {
                if (report.getReportId() == null) return;
                verifyEmergencyInline(report.getReportId().toString());
            }
        });
        rv.setAdapter(adapter);

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::fetchGroupedReports);
    }

    @Override
    public void onResume() {
        super.onResume();
        fetchGroupedReports();
        refreshUnreadBadge();
    }

    private void fetchGroupedReports() {
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getEmergencyReportsGroupedByPurok().enqueue(new Callback<Map<String, List<EmergencyReport>>>() {
            @Override
            public void onResponse(
                    @NonNull Call<Map<String, List<EmergencyReport>>> call,
                    @NonNull Response<Map<String, List<EmergencyReport>>> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    groupedReports.clear();
                    groupedReports.putAll(response.body());
                    if (!KEY_ALL.equals(selectedPurokKey) && !groupedReports.containsKey(selectedPurokKey)) {
                        selectedPurokKey = KEY_ALL;
                    }
                    renderPurokChips();
                    renderFilteredList();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load emergency reports."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Map<String, List<EmergencyReport>>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void renderPurokChips() {
        chipGroupPuroks.removeAllViews();

        int totalCount = 0;
        for (List<EmergencyReport> bucket : groupedReports.values()) {
            if (bucket != null) totalCount += bucket.size();
        }

        Chip allChip = createFilterChip("All (" + totalCount + ")", KEY_ALL);
        chipGroupPuroks.addView(allChip);
        if (KEY_ALL.equals(selectedPurokKey)) {
            allChip.setChecked(true);
        }

        // Build chips directly from server map keys — no client-side re-grouping
        for (Map.Entry<String, List<EmergencyReport>> entry : groupedReports.entrySet()) {
            String purokName = entry.getKey();
            int count = entry.getValue() != null ? entry.getValue().size() : 0;
            Chip chip = createFilterChip(purokName + " (" + count + ")", purokName);
            chipGroupPuroks.addView(chip);
            if (purokName.equals(selectedPurokKey)) {
                chip.setChecked(true);
            }
        }
    }

    private Chip createFilterChip(@NonNull String label, @NonNull String key) {
        Chip chip = new Chip(requireContext());
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setClickable(true);
        chip.setOnClickListener(v -> {
            selectedPurokKey = key;
            renderFilteredList();
        });
        return chip;
    }

    private void renderFilteredList() {
        List<EmergencyReport> visible = new ArrayList<>();
        if (KEY_ALL.equals(selectedPurokKey)) {
            for (List<EmergencyReport> bucket : groupedReports.values()) {
                if (bucket != null) {
                    visible.addAll(bucket);
                }
            }
        } else {
            List<EmergencyReport> bucket = groupedReports.get(selectedPurokKey);
            if (bucket != null) {
                visible.addAll(bucket);
            }
        }

        adapter.setItems(visible);
        if (visible.isEmpty()) {
            emptyStateView.setMessage(KEY_ALL.equals(selectedPurokKey)
                    ? "No emergency reports have been filed."
                    : "No emergency reports in " + selectedPurokKey + ".");
            emptyStateView.setVisibility(View.VISIBLE);
        } else {
            emptyStateView.setVisibility(View.GONE);
        }
    }

    private void verifyEmergencyInline(@NonNull String reportId) {
        loadingOverlay.show();
        repository.verifyEmergencyReport(reportId).enqueue(new Callback<EmergencyReport>() {
            @Override
            public void onResponse(@NonNull Call<EmergencyReport> call, @NonNull Response<EmergencyReport> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful()) {
                    Toast.makeText(requireContext(), "Emergency report verified.", Toast.LENGTH_SHORT).show();
                    fetchGroupedReports();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to verify report."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<EmergencyReport> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void refreshUnreadBadge() {
        repository.getMyNotifications().enqueue(new Callback<List<Notification>>() {
            @Override
            public void onResponse(@NonNull Call<List<Notification>> call, @NonNull Response<List<Notification>> response) {
                if (!isAdded() || !response.isSuccessful() || response.body() == null) return;
                int unread = 0;
                for (Notification n : response.body()) {
                    if (!n.isRead()) unread++;
                }
                notificationBell.setUnreadCount(unread);
            }

            @Override
            public void onFailure(@NonNull Call<List<Notification>> call, @NonNull Throwable t) {
            }
        });
    }
}
