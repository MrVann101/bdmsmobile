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
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.network.SessionManager;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S12 — User Management (Admin-only).
 * Searches accounts without sensitive fields, toggles active/inactive,
 * requires confirmation dialog before role changes, and opens UserCreateFragment.
 */
public class UserManagementFragment extends Fragment {

    private static final String[] ROLES = new String[]{"resident", "staff", "admin"};

    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    private BdmsRepository repository;
    private UserManagementAdapter adapter;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyState;
    private LoadingOverlay loadingOverlay;

    private String currentQuery = "";
    private Call<List<Profile>> searchCall;
    private Call<Profile> updateCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s12_user_management, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        swipeRefresh = view.findViewById(R.id.swipeUserMgmt);
        emptyState = view.findViewById(R.id.emptyUserMgmt);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        view.findViewById(R.id.btnBackUserMgmt).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        view.findViewById(R.id.btnCreateUser).setOnClickListener(v -> {
            if (!AdminGuard.requireAdmin(this)) return;
            try {
                NavHostFragment.findNavController(this).navigate(R.id.action_userManagement_to_userCreate);
            } catch (IllegalArgumentException | IllegalStateException ignored) {
                // ignore double-tap
            }
        });

        String currentAdminId = SessionManager.getInstance(requireContext()).getUserId();
        RecyclerView rv = view.findViewById(R.id.rvAdminUsers);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new UserManagementAdapter(currentAdminId, new UserManagementAdapter.UserActionListener() {
            @Override
            public void onToggleActive(@NonNull Profile user, boolean newActive, @NonNull SwitchMaterial toggleView) {
                updateUserActive(user, newActive, toggleView);
            }

            @Override
            public void onRequestRoleChange(@NonNull Profile user) {
                showRolePickerDialog(user);
            }
        });
        rv.setAdapter(adapter);
        emptyState.setMessage("No matching accounts found.");

        TextInputEditText etSearch = view.findViewById(R.id.etUserSearch);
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
                pendingSearch = () -> fetchUsers(false);
                debounceHandler.postDelayed(pendingSearch, 300);
            }
        });

        swipeRefresh.setOnRefreshListener(() -> fetchUsers(false));
        fetchUsers(true);
    }

    private void fetchUsers(boolean showBlockingOverlay) {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        if (searchCall != null) {
            searchCall.cancel();
        }
        if (showBlockingOverlay) {
            loadingOverlay.show();
        }

        searchCall = repository.searchAdminUsers(currentQuery.isEmpty() ? null : currentQuery);
        searchCall.enqueue(new Callback<List<Profile>>() {
            @Override
            public void onResponse(
                    @NonNull Call<List<Profile>> call,
                    @NonNull Response<List<Profile>> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<Profile> users = response.body();
                    adapter.setItems(users);
                    emptyState.setVisibility(users.isEmpty() ? View.VISIBLE : View.GONE);
                } else {
                    adapter.setItems(Collections.emptyList());
                    emptyState.setVisibility(View.VISIBLE);
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load users."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Profile>> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error loading users.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showRolePickerDialog(@NonNull Profile user) {
        String currentRole = user.getRole() != null ? user.getRole().trim().toLowerCase(Locale.US) : "resident";
        int checkedIndex = 0;
        for (int i = 0; i < ROLES.length; i++) {
            if (ROLES[i].equals(currentRole)) {
                checkedIndex = i;
                break;
            }
        }
        final int[] selectedIndex = {checkedIndex};
        String[] labels = new String[]{"Resident", "Staff", "Admin"};

        new AlertDialog.Builder(requireContext())
                .setTitle("Select Role for " + (user.getFullName() != null ? user.getFullName() : user.getEmail()))
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> selectedIndex[0] = which)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> {
                    String nextRole = ROLES[selectedIndex[0]];
                    if (nextRole.equals(currentRole)) {
                        return;
                    }
                    showRoleChangeConfirmation(user, currentRole, nextRole);
                })
                .show();
    }

    private void showRoleChangeConfirmation(@NonNull Profile user, @NonNull String oldRole, @NonNull String newRole) {
        String displayName = user.getFullName() != null ? user.getFullName() : user.getEmail();
        new AlertDialog.Builder(requireContext())
                .setTitle("Confirm Role Change")
                .setMessage("Change " + displayName + "'s role from " + oldRole.toUpperCase(Locale.US)
                        + " to " + newRole.toUpperCase(Locale.US) + "?\n\nThis change will be recorded in the audit log.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Confirm", (d, which) -> performRoleUpdate(user, newRole))
                .show();
    }

    private void performRoleUpdate(@NonNull Profile user, @NonNull String newRole) {
        if (!AdminGuard.requireAdmin(this) || user.getId() == null) {
            return;
        }
        loadingOverlay.show();
        Map<String, String> body = new HashMap<>();
        body.put("role", newRole);

        updateCall = repository.updateUserRole(user.getId().toString(), body);
        updateCall.enqueue(new Callback<Profile>() {
            @Override
            public void onResponse(@NonNull Call<Profile> call, @NonNull Response<Profile> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful()) {
                    Toast.makeText(requireContext(), "Role updated to " + newRole.toUpperCase(Locale.US) + ".", Toast.LENGTH_SHORT).show();
                    fetchUsers(false);
                } else {
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to update user role."),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Profile> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error updating role.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateUserActive(@NonNull Profile user, boolean newActive, @NonNull SwitchMaterial toggleView) {
        if (!AdminGuard.requireAdmin(this) || user.getId() == null) {
            toggleView.setChecked(!newActive);
            return;
        }
        loadingOverlay.show();
        Map<String, Boolean> body = new HashMap<>();
        body.put("isActive", newActive);

        updateCall = repository.updateUserActiveStatus(user.getId().toString(), body);
        updateCall.enqueue(new Callback<Profile>() {
            @Override
            public void onResponse(@NonNull Call<Profile> call, @NonNull Response<Profile> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful()) {
                    Toast.makeText(
                            requireContext(),
                            newActive ? "Account activated." : "Account deactivated.",
                            Toast.LENGTH_SHORT
                    ).show();
                    fetchUsers(false);
                } else {
                    toggleView.setChecked(!newActive);
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to update account status."),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Profile> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                toggleView.setChecked(!newActive);
                Toast.makeText(requireContext(), "Network error updating account status.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (pendingSearch != null) {
            debounceHandler.removeCallbacks(pendingSearch);
        }
        if (searchCall != null) searchCall.cancel();
        if (updateCall != null) updateCall.cancel();
        super.onDestroyView();
    }
}
