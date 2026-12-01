package com.barangay.bdms.ui.staff;

import android.os.Bundle;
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
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.google.android.material.tabs.TabLayout;

import java.util.Collections;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S11 — Admin Notification Center (Admin-only).
 * Filterable by deliveryStatus (All, Pending, Sent, Failed, Cancelled)
 * with state-bound Retry and Cancel actions (rows are never deleted).
 */
public class NotificationCenterFragment extends Fragment {

    private static final String[][] STATUS_TABS = new String[][]{
            {"All", null},
            {"Pending", "pending"},
            {"Sent", "sent"},
            {"Failed", "failed"},
            {"Cancelled", "cancelled"}
    };

    private BdmsRepository repository;
    private NotificationCenterAdapter adapter;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyState;
    private LoadingOverlay loadingOverlay;

    @Nullable
    private String selectedStatus = null;
    private Call<List<Notification>> listCall;
    private Call<Notification> actionCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s11_notification_center, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        swipeRefresh = view.findViewById(R.id.swipeNotifCenter);
        emptyState = view.findViewById(R.id.emptyNotifCenter);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        view.findViewById(R.id.btnBackNotifCenter).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        RecyclerView rv = view.findViewById(R.id.rvAdminNotifications);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NotificationCenterAdapter(new NotificationCenterAdapter.ActionListener() {
            @Override
            public void onRetry(@NonNull Notification notification) {
                retryNotification(notification);
            }

            @Override
            public void onCancel(@NonNull Notification notification) {
                confirmCancelNotification(notification);
            }
        });
        rv.setAdapter(adapter);
        emptyState.setMessage("No notifications in this delivery status.");

        TabLayout tabLayout = view.findViewById(R.id.tabLayoutDeliveryStatus);
        tabLayout.removeAllTabs();
        for (String[] tabDef : STATUS_TABS) {
            tabLayout.addTab(tabLayout.newTab().setText(tabDef[0]).setTag(tabDef[1]));
        }
        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                selectedStatus = tab.getTag() instanceof String ? (String) tab.getTag() : null;
                fetchNotifications(true);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        swipeRefresh.setOnRefreshListener(() -> fetchNotifications(false));
        fetchNotifications(true);
    }

    private void fetchNotifications(boolean showBlockingOverlay) {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        if (listCall != null) {
            listCall.cancel();
        }
        if (showBlockingOverlay) {
            loadingOverlay.show();
        }

        listCall = repository.getAllNotifications(selectedStatus);
        listCall.enqueue(new Callback<List<Notification>>() {
            @Override
            public void onResponse(
                    @NonNull Call<List<Notification>> call,
                    @NonNull Response<List<Notification>> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);

                if (response.isSuccessful() && response.body() != null) {
                    List<Notification> list = response.body();
                    adapter.setItems(list);
                    emptyState.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                } else {
                    adapter.setItems(Collections.emptyList());
                    emptyState.setVisibility(View.VISIBLE);
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load notifications."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Notification>> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error loading notifications.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void retryNotification(@NonNull Notification notification) {
        if (!AdminGuard.requireAdmin(this) || notification.getNotificationId() == null) {
            return;
        }
        if (!"failed".equalsIgnoreCase(notification.getDeliveryStatus())) {
            Toast.makeText(requireContext(), "Only failed notifications can be retried.", Toast.LENGTH_SHORT).show();
            return;
        }

        loadingOverlay.show();
        actionCall = repository.retryNotification(notification.getNotificationId().toString());
        actionCall.enqueue(new Callback<Notification>() {
            @Override
            public void onResponse(
                    @NonNull Call<Notification> call,
                    @NonNull Response<Notification> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    Notification updated = response.body();
                    String msg = "sent".equalsIgnoreCase(updated.getDeliveryStatus())
                            ? "Email retried and sent successfully."
                            : "Retry attempted; delivery status is " + updated.getDeliveryStatus() + ".";
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
                    fetchNotifications(false);
                } else {
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Retry failed."),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Notification> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error retrying email.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmCancelNotification(@NonNull Notification notification) {
        if (!AdminGuard.requireAdmin(this) || notification.getNotificationId() == null) {
            return;
        }
        if (!"pending".equalsIgnoreCase(notification.getDeliveryStatus())) {
            Toast.makeText(requireContext(), "Only pending notifications can be cancelled.", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Cancel Pending Notification")
                .setMessage("Mark \"" + notification.getTitle() + "\" as cancelled? The record will remain in the delivery log.")
                .setNegativeButton("Keep Pending", null)
                .setPositiveButton("Cancel Delivery", (d, which) -> cancelNotification(notification))
                .show();
    }

    private void cancelNotification(@NonNull Notification notification) {
        loadingOverlay.show();
        actionCall = repository.cancelNotification(notification.getNotificationId().toString());
        actionCall.enqueue(new Callback<Notification>() {
            @Override
            public void onResponse(
                    @NonNull Call<Notification> call,
                    @NonNull Response<Notification> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful()) {
                    Toast.makeText(requireContext(), "Notification marked as cancelled.", Toast.LENGTH_SHORT).show();
                    fetchNotifications(false);
                } else {
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to cancel notification."),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Notification> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error cancelling notification.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (listCall != null) listCall.cancel();
        if (actionCall != null) actionCall.cancel();
        super.onDestroyView();
    }
}
