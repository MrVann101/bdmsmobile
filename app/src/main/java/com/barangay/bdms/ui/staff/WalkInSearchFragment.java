package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S10 Step 1 — Walk-In Resident Search (Staff/Admin).
 * Calls GET /api/residents/search?q=... (excluding all sensitive fields).
 * Selecting a resident proceeds to Step 3 (WalkInRequestFragment); otherwise opens Step 2 (WalkInRegisterFragment).
 */
public class WalkInSearchFragment extends Fragment {

    private BdmsRepository repository;
    private TextInputEditText etSearch;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyStateView;
    private LoadingOverlay loadingOverlay;
    private WalkInResidentAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_walkin_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        etSearch = view.findViewById(R.id.etWalkInSearch);
        MaterialButton btnSearch = view.findViewById(R.id.btnWalkInSearch);
        MaterialButton btnRegisterNew = view.findViewById(R.id.btnRegisterNewWalkIn);
        swipeRefresh = view.findViewById(R.id.swipeRefreshWalkInSearch);
        emptyStateView = view.findViewById(R.id.emptyStateView);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        RecyclerView rv = view.findViewById(R.id.rvWalkInResidents);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new WalkInResidentAdapter(this::openWalkInRequestForResident);
        rv.setAdapter(adapter);

        btnSearch.setOnClickListener(v -> performSearch());
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        btnRegisterNew.setOnClickListener(v ->
                NavUtils.safeNavigate(this, R.id.action_walkInSearch_to_register));

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::performSearch);

        performSearch();
    }

    private void performSearch() {
        String query = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.searchResidents(query.isEmpty() ? null : query, null).enqueue(new Callback<List<Profile>>() {
            @Override
            public void onResponse(@NonNull Call<List<Profile>> call, @NonNull Response<List<Profile>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<Profile> results = response.body();
                    adapter.setItems(results);
                    if (results.isEmpty()) {
                        emptyStateView.setMessage(query.isEmpty()
                                ? "No residents found. Tap 'Register New Walk-In Resident' above."
                                : "No resident matched \"" + query + "\". Register them as a new walk-in resident.");
                        emptyStateView.setVisibility(View.VISIBLE);
                    } else {
                        emptyStateView.setVisibility(View.GONE);
                    }
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to search residents."),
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

    private void openWalkInRequestForResident(@NonNull Profile resident) {
        if (resident.getId() == null) return;
        Bundle args = new Bundle();
        args.putString(WalkInRequestFragment.ARG_RESIDENT_ID, resident.getId().toString());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_NAME, resident.getFullName());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_EMAIL, resident.getEmail());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_PUROK, resident.getPurok());
        NavUtils.safeNavigate(this, R.id.action_walkInSearch_to_request, args);
    }
}
