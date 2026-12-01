package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.barangay.bdms.model.Complaint;
import com.barangay.bdms.model.DocumentRequest;
import com.barangay.bdms.model.EmergencyReport;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.network.NotificationSocketManager;
import com.barangay.bdms.network.SessionManager;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.NotificationBellView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S1 — Staff Dashboard.
 * Aggregates live KPI counts from GET /api/document-requests, GET /api/complaints,
 * GET /api/emergency-reports, and GET /api/notifications/me.
 */
public class StaffDashboardFragment extends Fragment {

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private LoadingOverlay loadingOverlay;
    private NotificationBellView notificationBell;

    private TextView tvGreeting, tvRoleSubtitle;
    private TextView tvKpiPendingDocs, tvKpiUnverifiedClearances;
    private TextView tvKpiPendingComplaints, tvKpiOverdueComplaints;
    private TextView tvKpiOpenEmergencies, tvKpiUnverifiedEmergencies;
    private EmptyStateView emptyRecent;
    private StaffDocumentRequestAdapter recentAdapter;

    private final List<Notification> latestNotifications = new ArrayList<>();
    private final NotificationSocketManager.Listener socketListener = payload -> {
        if (isAdded()) {
            fetchNotifications();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s1_staff_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        tvGreeting = view.findViewById(R.id.tvStaffGreeting);
        tvRoleSubtitle = view.findViewById(R.id.tvStaffRoleSubtitle);
        notificationBell = view.findViewById(R.id.notificationBell);
        swipeRefresh = view.findViewById(R.id.swipeRefreshStaffDashboard);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        tvKpiPendingDocs = view.findViewById(R.id.tvKpiPendingDocs);
        tvKpiUnverifiedClearances = view.findViewById(R.id.tvKpiUnverifiedClearances);
        tvKpiPendingComplaints = view.findViewById(R.id.tvKpiPendingComplaints);
        tvKpiOverdueComplaints = view.findViewById(R.id.tvKpiOverdueComplaints);
        tvKpiOpenEmergencies = view.findViewById(R.id.tvKpiOpenEmergencies);
        tvKpiUnverifiedEmergencies = view.findViewById(R.id.tvKpiUnverifiedEmergencies);
        emptyRecent = view.findViewById(R.id.emptyDashboardRequests);

        SessionManager session = SessionManager.getInstance(requireContext());
        String fullName = session.getFullName();
        tvGreeting.setText(fullName != null && !fullName.trim().isEmpty()
                ? "Welcome, " + fullName.trim()
                : "Staff Dashboard");
        String role = session.getRole() != null ? session.getRole().toUpperCase(Locale.US) : "STAFF";
        tvRoleSubtitle.setText(role + " • Barangay Operations");

        MaterialButton btnWalkIn = view.findViewById(R.id.btnWalkIn);
        btnWalkIn.setOnClickListener(v -> NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_walkInSearch));

        MaterialButton btnLogout = view.findViewById(R.id.btnStaffLogout);
        btnLogout.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle("Log Out")
                .setMessage("Sign out of your staff account?")
                .setPositiveButton("Log Out", (d, w) -> {
                    if (getActivity() instanceof StaffMainActivity) {
                        ((StaffMainActivity) getActivity()).performLogout();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show());

        notificationBell.setOnBellClickListener(v -> showStaffNotificationsDialog());

        MaterialCardView cardDocs = view.findViewById(R.id.cardKpiDocuments);
        cardDocs.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString(StaffRequestQueueFragment.ARG_INITIAL_STATUS, "pending");
            NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_requestQueue, args);
        });

        MaterialCardView cardComplaints = view.findViewById(R.id.cardKpiComplaints);
        cardComplaints.setOnClickListener(v -> {
            if (getActivity() instanceof StaffMainActivity) {
                ((StaffMainActivity) getActivity()).selectBottomTab(R.id.staffComplaintQueueFragment, null);
            } else {
                NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_complaintQueue);
            }
        });

        MaterialCardView cardEmergencies = view.findViewById(R.id.cardKpiEmergencies);
        cardEmergencies.setOnClickListener(v -> {
            if (getActivity() instanceof StaffMainActivity) {
                ((StaffMainActivity) getActivity()).selectBottomTab(R.id.emergencyResponseDashboardFragment, null);
            } else {
                NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_emergencyDashboard);
            }
        });

        MaterialButton btnViewAll = view.findViewById(R.id.btnViewAllRequests);
        btnViewAll.setOnClickListener(v -> NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_requestQueue));

        RecyclerView rvRecent = view.findViewById(R.id.rvDashboardRequests);
        rvRecent.setLayoutManager(new LinearLayoutManager(requireContext()));
        recentAdapter = new StaffDocumentRequestAdapter(request -> {
            if (request.getRequestId() == null) return;
            Bundle args = new Bundle();
            args.putString(StaffRequestDetailFragment.ARG_REQUEST_ID, request.getRequestId().toString());
            NavUtils.safeNavigate(this, R.id.action_staffDashboard_to_requestDetail, args);
        });
        rvRecent.setAdapter(recentAdapter);

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::loadDashboardData);
    }

    @Override
    public void onStart() {
        super.onStart();
        NotificationSocketManager.getInstance().addListener(socketListener);
        loadDashboardData();
    }

    @Override
    public void onStop() {
        NotificationSocketManager.getInstance().removeListener(socketListener);
        super.onStop();
    }

    private void loadDashboardData() {
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        AtomicInteger remaining = new AtomicInteger(4);
        Runnable onOneDone = () -> {
            if (remaining.decrementAndGet() == 0 && isAdded()) {
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
            }
        };

        repository.getDocumentRequests(null).enqueue(new Callback<List<DocumentRequest>>() {
            @Override
            public void onResponse(@NonNull Call<List<DocumentRequest>> call, @NonNull Response<List<DocumentRequest>> response) {
                if (isAdded() && response.isSuccessful() && response.body() != null) {
                    bindDocumentStats(response.body());
                } else if (isAdded() && !response.isSuccessful()) {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load document requests."),
                            Toast.LENGTH_SHORT).show();
                }
                onOneDone.run();
            }

            @Override
            public void onFailure(@NonNull Call<List<DocumentRequest>> call, @NonNull Throwable t) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), "Network error loading requests.", Toast.LENGTH_SHORT).show();
                }
                onOneDone.run();
            }
        });

        repository.getComplaints().enqueue(new Callback<List<Complaint>>() {
            @Override
            public void onResponse(@NonNull Call<List<Complaint>> call, @NonNull Response<List<Complaint>> response) {
                if (isAdded() && response.isSuccessful() && response.body() != null) {
                    bindComplaintStats(response.body());
                }
                onOneDone.run();
            }

            @Override
            public void onFailure(@NonNull Call<List<Complaint>> call, @NonNull Throwable t) {
                onOneDone.run();
            }
        });

        repository.getEmergencyReports().enqueue(new Callback<List<EmergencyReport>>() {
            @Override
            public void onResponse(@NonNull Call<List<EmergencyReport>> call, @NonNull Response<List<EmergencyReport>> response) {
                if (isAdded() && response.isSuccessful() && response.body() != null) {
                    bindEmergencyStats(response.body());
                }
                onOneDone.run();
            }

            @Override
            public void onFailure(@NonNull Call<List<EmergencyReport>> call, @NonNull Throwable t) {
                onOneDone.run();
            }
        });

        fetchNotifications(onOneDone);
    }

    private void fetchNotifications() {
        fetchNotifications(null);
    }

    private void fetchNotifications(@Nullable Runnable onDone) {
        repository.getMyNotifications().enqueue(new Callback<List<Notification>>() {
            @Override
            public void onResponse(@NonNull Call<List<Notification>> call, @NonNull Response<List<Notification>> response) {
                if (isAdded() && response.isSuccessful() && response.body() != null) {
                    latestNotifications.clear();
                    latestNotifications.addAll(response.body());
                    int unread = 0;
                    for (Notification n : latestNotifications) {
                        if (!n.isRead()) unread++;
                    }
                    notificationBell.setUnreadCount(unread);
                }
                if (onDone != null) onDone.run();
            }

            @Override
            public void onFailure(@NonNull Call<List<Notification>> call, @NonNull Throwable t) {
                if (onDone != null) onDone.run();
            }
        });
    }

    private void bindDocumentStats(@NonNull List<DocumentRequest> list) {
        int pendingCount = 0;
        int unverifiedCount = 0;
        for (DocumentRequest req : list) {
            if ("pending".equalsIgnoreCase(req.getStatus())) {
                pendingCount++;
                if (!req.isWalkIn() && !req.isPurokClearanceVerified()) {
                    unverifiedCount++;
                }
            }
        }
        tvKpiPendingDocs.setText(String.valueOf(pendingCount));
        tvKpiUnverifiedClearances.setText(unverifiedCount + " awaiting clearance verification");

        List<DocumentRequest> preview = list.size() > 5 ? list.subList(0, 5) : list;
        recentAdapter.setItems(preview);
        if (preview.isEmpty()) {
            emptyRecent.setMessage("No document requests submitted yet.");
            emptyRecent.setVisibility(View.VISIBLE);
        } else {
            emptyRecent.setVisibility(View.GONE);
        }
    }

    private void bindComplaintStats(@NonNull List<Complaint> list) {
        int openCount = 0;
        int urgentCount = 0;
        for (Complaint c : list) {
            String st = c.getStatus() != null ? c.getStatus().toLowerCase(Locale.US) : "";
            if ("pending".equals(st) || "reviewing".equals(st)) {
                openCount++;
                if ("high".equalsIgnoreCase(c.getPriority()) || c.isOverdue()) {
                    urgentCount++;
                }
            }
        }
        tvKpiPendingComplaints.setText(String.valueOf(openCount));
        tvKpiOverdueComplaints.setText(urgentCount + " high / overdue");
    }

    private void bindEmergencyStats(@NonNull List<EmergencyReport> list) {
        int openCount = 0;
        int unverifiedCount = 0;
        for (EmergencyReport r : list) {
            if (r.isOpen()) {
                openCount++;
                if ("reported".equalsIgnoreCase(r.getStatus())) {
                    unverifiedCount++;
                }
            }
        }
        tvKpiOpenEmergencies.setText(String.valueOf(openCount));
        tvKpiUnverifiedEmergencies.setText(unverifiedCount + " awaiting verification");
    }

    private void showStaffNotificationsDialog() {
        if (!isAdded()) return;
        if (latestNotifications.isEmpty()) {
            Toast.makeText(requireContext(), "No notifications yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] items = new CharSequence[Math.min(latestNotifications.size(), 10)];
        for (int i = 0; i < items.length; i++) {
            Notification n = latestNotifications.get(i);
            String prefix = n.isRead() ? "" : "[NEW] ";
            items[i] = prefix + (n.getTitle() != null ? n.getTitle() : "Notification")
                    + "\n" + (n.getMessage() != null ? n.getMessage() : "");
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Staff Notifications")
                .setItems(items, (dialog, which) -> {
                    Notification selected = latestNotifications.get(which);
                    if (!selected.isRead() && selected.getNotificationId() != null) {
                        repository.markNotificationRead(selected.getNotificationId().toString())
                                .enqueue(new Callback<Notification>() {
                                    @Override
                                    public void onResponse(@NonNull Call<Notification> call, @NonNull Response<Notification> response) {
                                        if (isAdded()) fetchNotifications();
                                    }

                                    @Override
                                    public void onFailure(@NonNull Call<Notification> call, @NonNull Throwable t) {
                                    }
                                });
                    }
                })
                .setPositiveButton("Close", null)
                .show();
    }
}
