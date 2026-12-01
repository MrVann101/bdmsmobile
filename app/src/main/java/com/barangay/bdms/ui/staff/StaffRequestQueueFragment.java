package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.DocumentRequest;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.tabs.TabLayout;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S2 — Document Request Queue (Staff/Admin).
 * Filters live via GET /api/document-requests?status=... across all 5 lifecycle statuses + All.
 */
public class StaffRequestQueueFragment extends Fragment {

    public static final String ARG_INITIAL_STATUS = "initialStatus";

    private static final String[] TAB_LABELS = {
            "Pending", "Processing", "Ready", "Completed", "Rejected", "All"
    };
    private static final String[] TAB_STATUS_VALUES = {
            "pending", "processing", "ready", "completed", "rejected", null
    };

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyStateView;
    private LoadingOverlay loadingOverlay;
    private StaffDocumentRequestAdapter adapter;

    @Nullable
    private String currentStatusFilter = "pending";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s2_request_queue, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        MaterialButton btnWalkIn = view.findViewById(R.id.btnWalkIn);
        btnWalkIn.setOnClickListener(v -> NavUtils.safeNavigate(this, R.id.action_staffRequestQueue_to_walkInSearch));

        TabLayout tabLayout = view.findViewById(R.id.tabRequestStatus);
        swipeRefresh = view.findViewById(R.id.swipeRefreshRequests);
        emptyStateView = view.findViewById(R.id.emptyStateView);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        RecyclerView rv = view.findViewById(R.id.rvStaffRequests);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new StaffDocumentRequestAdapter(request -> {
            if (request.getRequestId() == null) return;
            Bundle args = new Bundle();
            args.putString(StaffRequestDetailFragment.ARG_REQUEST_ID, request.getRequestId().toString());
            NavUtils.safeNavigate(this, R.id.action_staffRequestQueue_to_requestDetail, args);
        });
        rv.setAdapter(adapter);

        String requestedInitial = getArguments() != null ? getArguments().getString(ARG_INITIAL_STATUS) : null;
        int initialIndex = 0;
        for (int i = 0; i < TAB_LABELS.length; i++) {
            tabLayout.addTab(tabLayout.newTab().setText(TAB_LABELS[i]));
            if (requestedInitial != null && requestedInitial.equalsIgnoreCase(TAB_STATUS_VALUES[i])) {
                initialIndex = i;
            }
        }
        currentStatusFilter = TAB_STATUS_VALUES[initialIndex];
        TabLayout.Tab initialTab = tabLayout.getTabAt(initialIndex);
        if (initialTab != null) {
            initialTab.select();
        }

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int pos = tab.getPosition();
                if (pos >= 0 && pos < TAB_STATUS_VALUES.length) {
                    currentStatusFilter = TAB_STATUS_VALUES[pos];
                    fetchRequests();
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                fetchRequests();
            }
        });

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::fetchRequests);
    }

    @Override
    public void onResume() {
        super.onResume();
        fetchRequests();
    }

    private void fetchRequests() {
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getDocumentRequests(currentStatusFilter).enqueue(new Callback<List<DocumentRequest>>() {
            @Override
            public void onResponse(@NonNull Call<List<DocumentRequest>> call, @NonNull Response<List<DocumentRequest>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<DocumentRequest> list = response.body();
                    adapter.setItems(list);
                    if (list.isEmpty()) {
                        String label = currentStatusFilter != null ? currentStatusFilter : "matching";
                        emptyStateView.setMessage("No " + label + " document requests found.");
                        emptyStateView.setVisibility(View.VISIBLE);
                    } else {
                        emptyStateView.setVisibility(View.GONE);
                    }
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Failed to load document requests."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<DocumentRequest>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }
}
