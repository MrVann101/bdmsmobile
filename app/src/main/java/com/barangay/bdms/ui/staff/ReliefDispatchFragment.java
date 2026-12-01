package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.model.ReliefDistribution;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S7 — Relief Dispatch (Flagship Flow, Staff/Admin).
 * Fetches GET /api/relief-distributions?reportId=... FIRST to identify already-served residents,
 * then loads active residents in that Purok via GET /api/residents/search?purok=...
 * Already-served residents render greyed-out and completely non-interactive.
 */
public class ReliefDispatchFragment extends Fragment {

    public static final String ARG_REPORT_ID = "reportId";
    public static final String ARG_PUROK = "purok";
    public static final String ARG_DISASTER_TYPE = "disasterType";

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyStateView;
    private LoadingOverlay loadingOverlay;

    private TextView tvHeaderTitle, tvHeaderMeta, tvServedSummary;
    private TextInputLayout tilItemsGiven;
    private TextInputEditText etItemsGiven;
    private MaterialButton btnDispatch;
    private ReliefResidentAdapter adapter;

    @Nullable
    private String reportId;
    @Nullable
    private String purok;
    @Nullable
    private String disasterType;

    private final Set<UUID> servedIds = new HashSet<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s7_relief_dispatch, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        if (getArguments() != null) {
            reportId = getArguments().getString(ARG_REPORT_ID);
            purok = getArguments().getString(ARG_PUROK);
            disasterType = getArguments().getString(ARG_DISASTER_TYPE);
        }

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        tvHeaderTitle = view.findViewById(R.id.tvReliefHeaderTitle);
        tvHeaderMeta = view.findViewById(R.id.tvReliefHeaderMeta);
        tvServedSummary = view.findViewById(R.id.tvServedSummary);
        tilItemsGiven = view.findViewById(R.id.tilItemsGiven);
        etItemsGiven = view.findViewById(R.id.etItemsGiven);
        swipeRefresh = view.findViewById(R.id.swipeRefreshRelief);
        emptyStateView = view.findViewById(R.id.emptyStateView);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        btnDispatch = view.findViewById(R.id.btnAuthorizeDispatch);

        String disasterLabel = disasterType != null ? disasterType.toUpperCase(Locale.US) : "EMERGENCY";
        tvHeaderTitle.setText("Relief Dispatch • " + disasterLabel);
        tvHeaderMeta.setText("Target Area: " + (purok != null ? purok : "—"));

        RecyclerView rv = view.findViewById(R.id.rvReliefResidents);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ReliefResidentAdapter(selectedCount -> {
            btnDispatch.setEnabled(selectedCount > 0);
            btnDispatch.setText(selectedCount > 0
                    ? "Dispatch Relief to " + selectedCount + " Resident(s)"
                    : "Select Unserved Resident(s)");
        });
        rv.setAdapter(adapter);

        btnDispatch.setEnabled(false);
        btnDispatch.setOnClickListener(v -> startBatchDispatch());

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::loadServedThenResidents);

        if (reportId == null || reportId.trim().isEmpty() || purok == null || purok.trim().isEmpty()) {
            Toast.makeText(requireContext(), "Missing emergency report or Purok details.", Toast.LENGTH_SHORT).show();
            NavUtils.safeNavigateUp(this);
            return;
        }

        loadServedThenResidents();
    }

    /**
     * Step 1: Fetch existing relief distributions FIRST to build servedResidentIds set.
     * Step 2: Load residents in the report's Purok so already-served rows are greyed out immediately.
     */
    private void loadServedThenResidents() {
        if (reportId == null || purok == null) return;
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getReliefDistributions(reportId).enqueue(new Callback<List<ReliefDistribution>>() {
            @Override
            public void onResponse(@NonNull Call<List<ReliefDistribution>> call, @NonNull Response<List<ReliefDistribution>> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    servedIds.clear();
                    for (ReliefDistribution dist : response.body()) {
                        if (dist.getResidentId() != null) {
                            servedIds.add(dist.getResidentId());
                        }
                    }
                    loadResidentsInPurok();
                } else {
                    loadingOverlay.hide();
                    swipeRefresh.setRefreshing(false);
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to check existing distributions."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ReliefDistribution>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadResidentsInPurok() {
        repository.searchResidents(null, purok).enqueue(new Callback<List<Profile>>() {
            @Override
            public void onResponse(@NonNull Call<List<Profile>> call, @NonNull Response<List<Profile>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<Profile> residents = response.body();
                    adapter.setData(residents, servedIds);
                    tvServedSummary.setText(servedIds.size() + " of " + residents.size()
                            + " resident(s) already served in " + purok);
                    if (residents.isEmpty()) {
                        emptyStateView.setMessage("No active residents registered in " + purok + ".");
                        emptyStateView.setVisibility(View.VISIBLE);
                    } else {
                        emptyStateView.setVisibility(View.GONE);
                    }
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load residents for " + purok + "."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Profile>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void startBatchDispatch() {
        tilItemsGiven.setError(null);
        String itemsGiven = etItemsGiven.getText() != null ? etItemsGiven.getText().toString().trim() : "";
        if (itemsGiven.isEmpty()) {
            tilItemsGiven.setError("Describe the relief items given");
            return;
        }

        List<Profile> selected = adapter.getSelectedResidents();
        if (selected.isEmpty()) {
            Toast.makeText(requireContext(), "Select at least one unserved resident.", Toast.LENGTH_SHORT).show();
            return;
        }

        loadingOverlay.show();
        btnDispatch.setEnabled(false);

        List<String> duplicateNames = new ArrayList<>();
        List<String> errorMessages = new ArrayList<>();
        dispatchNext(selected, 0, itemsGiven, 0, duplicateNames, errorMessages);
    }

    private void dispatchNext(
            @NonNull List<Profile> queue,
            int index,
            @NonNull String itemsGiven,
            int successCount,
            @NonNull List<String> duplicateNames,
            @NonNull List<String> errorMessages
    ) {
        if (!isAdded()) return;
        if (index >= queue.size()) {
            loadingOverlay.hide();
            showDispatchSummary(successCount, duplicateNames, errorMessages);
            loadServedThenResidents();
            return;
        }

        Profile resident = queue.get(index);
        if (resident.getId() == null || reportId == null) {
            dispatchNext(queue, index + 1, itemsGiven, successCount, duplicateNames, errorMessages);
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("reportId", reportId);
        body.put("residentId", resident.getId().toString());
        body.put("itemsGiven", itemsGiven);

        repository.dispatchRelief(body).enqueue(new Callback<ReliefDistribution>() {
            @Override
            public void onResponse(@NonNull Call<ReliefDistribution> call, @NonNull Response<ReliefDistribution> response) {
                if (!isAdded()) return;
                if (response.isSuccessful()) {
                    servedIds.add(resident.getId());
                    adapter.markServed(resident.getId());
                    dispatchNext(queue, index + 1, itemsGiven, successCount + 1, duplicateNames, errorMessages);
                } else if (response.code() == 409) {
                    // Concurrent duplicate dispatch conflict — mark served and report cleanly
                    servedIds.add(resident.getId());
                    adapter.markServed(resident.getId());
                    duplicateNames.add(resident.getFullName() != null ? resident.getFullName() : "Resident");
                    dispatchNext(queue, index + 1, itemsGiven, successCount, duplicateNames, errorMessages);
                } else {
                    errorMessages.add((resident.getFullName() != null ? resident.getFullName() : "Resident")
                            + ": " + ApiErrorUtils.parseErrorMessage(response, "Dispatch failed"));
                    dispatchNext(queue, index + 1, itemsGiven, successCount, duplicateNames, errorMessages);
                }
            }

            @Override
            public void onFailure(@NonNull Call<ReliefDistribution> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                errorMessages.add((resident.getFullName() != null ? resident.getFullName() : "Resident")
                        + ": Network error");
                dispatchNext(queue, index + 1, itemsGiven, successCount, duplicateNames, errorMessages);
            }
        });
    }

    private void showDispatchSummary(
            int successCount,
            @NonNull List<String> duplicateNames,
            @NonNull List<String> errorMessages
    ) {
        if (!isAdded()) return;
        if (duplicateNames.isEmpty() && errorMessages.isEmpty()) {
            Toast.makeText(requireContext(),
                    "Relief dispatched to " + successCount + " resident(s) and notifications sent.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Dispatched successfully: ").append(successCount);
        if (!duplicateNames.isEmpty()) {
            sb.append("\n\nAlready served (duplicate prevented): ")
                    .append(android.text.TextUtils.join(", ", duplicateNames));
        }
        if (!errorMessages.isEmpty()) {
            sb.append("\n\nErrors:\n").append(android.text.TextUtils.join("\n", errorMessages));
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Relief Dispatch Result")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
    }
}
