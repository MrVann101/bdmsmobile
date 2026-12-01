package com.barangay.bdms.ui.staff;

import android.os.Bundle;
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
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S14 — Purok Management (Admin-only, add-only in v1).
 * Lists Puroks from GET /api/puroks with zero edit/delete controls and adds new Puroks
 * via a BottomSheetDialog with inline HTTP 409 duplicate-name error handling.
 */
public class PurokManagementFragment extends Fragment {

    private BdmsRepository repository;
    private PurokAdapter adapter;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyState;
    private LoadingOverlay loadingOverlay;

    private Call<List<Purok>> listCall;
    private Call<Purok> createCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s14_purok_management, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        swipeRefresh = view.findViewById(R.id.swipePuroks);
        emptyState = view.findViewById(R.id.emptyPuroks);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        view.findViewById(R.id.btnBackPuroks).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());
        view.findViewById(R.id.btnAddPurok).setOnClickListener(v -> showAddPurokBottomSheet());

        RecyclerView rv = view.findViewById(R.id.rvPuroks);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new PurokAdapter();
        rv.setAdapter(adapter);
        emptyState.setMessage("No Puroks configured yet.");

        swipeRefresh.setOnRefreshListener(() -> fetchPuroks(false));
        fetchPuroks(true);
    }

    private void fetchPuroks(boolean showBlockingOverlay) {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        if (listCall != null) {
            listCall.cancel();
        }
        if (showBlockingOverlay) {
            loadingOverlay.show();
        }

        listCall = repository.getPuroks();
        listCall.enqueue(new Callback<List<Purok>>() {
            @Override
            public void onResponse(@NonNull Call<List<Purok>> call, @NonNull Response<List<Purok>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<Purok> list = response.body();
                    adapter.setItems(list);
                    emptyState.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                } else {
                    adapter.setItems(Collections.emptyList());
                    emptyState.setVisibility(View.VISIBLE);
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load Puroks."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Purok>> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error loading Puroks.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showAddPurokBottomSheet() {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View sheet = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_sheet_add_purok, null);
        dialog.setContentView(sheet);

        TextInputLayout tilName = sheet.findViewById(R.id.tilPurokName);
        TextInputEditText etName = sheet.findViewById(R.id.etPurokName);
        TextInputEditText etDescription = sheet.findViewById(R.id.etPurokDescription);
        MaterialButton btnCancel = sheet.findViewById(R.id.btnCancelAddPurok);
        MaterialButton btnSave = sheet.findViewById(R.id.btnSavePurok);

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnSave.setOnClickListener(v -> {
            String name = etName.getText() != null ? etName.getText().toString().trim() : "";
            String description = etDescription.getText() != null ? etDescription.getText().toString().trim() : "";

            if (name.isEmpty()) {
                tilName.setError("Purok name is required");
                return;
            }
            tilName.setError(null);
            btnSave.setEnabled(false);

            Map<String, String> body = new HashMap<>();
            body.put("name", name);
            if (!description.isEmpty()) {
                body.put("description", description);
            }

            createCall = repository.createPurok(body);
            createCall.enqueue(new Callback<Purok>() {
                @Override
                public void onResponse(@NonNull Call<Purok> call, @NonNull Response<Purok> response) {
                    if (!isAdded()) return;
                    btnSave.setEnabled(true);

                    if (response.isSuccessful()) {
                        dialog.dismiss();
                        Toast.makeText(requireContext(), "Purok \"" + name + "\" added.", Toast.LENGTH_SHORT).show();
                        fetchPuroks(false);
                    } else if (response.code() == 409) {
                        // Keep sheet open and render inline duplicate error
                        tilName.setError("A Purok with this name already exists");
                    } else {
                        tilName.setError(ApiErrorUtils.parseErrorMessage(response, "Unable to save Purok."));
                    }
                }

                @Override
                public void onFailure(@NonNull Call<Purok> call, @NonNull Throwable t) {
                    if (!isAdded() || call.isCanceled()) return;
                    btnSave.setEnabled(true);
                    Toast.makeText(requireContext(), "Network error adding Purok.", Toast.LENGTH_SHORT).show();
                }
            });
        });

        dialog.show();
    }

    @Override
    public void onDestroyView() {
        if (listCall != null) listCall.cancel();
        if (createCall != null) createCall.cancel();
        super.onDestroyView();
    }
}
