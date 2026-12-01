package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.network.SessionManager;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S13 — Admin Hub. Start destination of the admin-only 5th bottom tab.
 * Navigates to S12 (Users), S8 (Audit Log), S9 (Certificate Templates),
 * S11 (Notification Center), and S14 (Purok Management).
 */
public class AdminHubFragment extends Fragment {

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private StatusBadge badgeFailedEmails;
    private Call<List<Notification>> failedCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s13_admin_hub, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        swipeRefresh = view.findViewById(R.id.swipeAdminHub);
        badgeFailedEmails = view.findViewById(R.id.badgeFailedEmails);

        SessionManager session = SessionManager.getInstance(requireContext());
        TextView tvFullName = view.findViewById(R.id.tvAdminFullName);
        TextView tvEmail = view.findViewById(R.id.tvAdminEmail);
        TextView tvRoleChip = view.findViewById(R.id.tvAdminRoleChip);

        String fullName = session.getFullName();
        tvFullName.setText(fullName != null && !fullName.trim().isEmpty() ? fullName : "Barangay Administrator");
        String email = session.getEmail();
        tvEmail.setText(email != null && !email.trim().isEmpty() ? email : "");
        tvRoleChip.setText("ADMIN");

        MaterialButton btnLogout = view.findViewById(R.id.btnAdminLogout);
        btnLogout.setOnClickListener(v -> confirmLogout());

        // Exact spec order: S12 -> S8 -> S9 -> S11 -> S14
        view.findViewById(R.id.cardUserManagement).setOnClickListener(v ->
                navigateIfAdmin(R.id.action_adminHub_to_userManagement));
        view.findViewById(R.id.cardAuditLog).setOnClickListener(v ->
                navigateIfAdmin(R.id.action_adminHub_to_auditLog));
        view.findViewById(R.id.cardCertTemplates).setOnClickListener(v ->
                navigateIfAdmin(R.id.action_adminHub_to_certificateTemplate));
        view.findViewById(R.id.cardNotifCenter).setOnClickListener(v ->
                navigateIfAdmin(R.id.action_adminHub_to_notificationCenter));
        view.findViewById(R.id.cardManagePuroks).setOnClickListener(v ->
                navigateIfAdmin(R.id.action_adminHub_to_purokManagement));

        swipeRefresh.setOnRefreshListener(this::loadFailedEmailCount);
        loadFailedEmailCount();
    }

    private void navigateIfAdmin(int actionId) {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        try {
            NavController nav = NavHostFragment.findNavController(this);
            nav.navigate(actionId);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // Avoid double-tap crash
        }
    }

    private void loadFailedEmailCount() {
        if (failedCall != null) {
            failedCall.cancel();
        }
        failedCall = repository.getAllNotifications("failed");
        failedCall.enqueue(new Callback<List<Notification>>() {
            @Override
            public void onResponse(
                    @NonNull Call<List<Notification>> call,
                    @NonNull Response<List<Notification>> response
            ) {
                if (!isAdded()) return;
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    int failedCount = response.body().size();
                    if (failedCount > 0) {
                        badgeFailedEmails.setStatus("failed", failedCount + " failed");
                        badgeFailedEmails.setVisibility(View.VISIBLE);
                    } else {
                        badgeFailedEmails.setVisibility(View.GONE);
                    }
                } else {
                    badgeFailedEmails.setVisibility(View.GONE);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Notification>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void confirmLogout() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Log Out")
                .setMessage("Are you sure you want to log out of your admin session?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log Out", (d, which) -> {
                    if (getActivity() instanceof StaffMainActivity) {
                        ((StaffMainActivity) getActivity()).performLogout();
                    }
                })
                .show();
    }

    @Override
    public void onDestroyView() {
        if (failedCall != null) {
            failedCall.cancel();
        }
        super.onDestroyView();
    }
}
