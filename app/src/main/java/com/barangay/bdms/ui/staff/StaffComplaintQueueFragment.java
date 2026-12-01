package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Complaint;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.EmptyStateView;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.NotificationBellView;
import com.google.android.material.button.MaterialButton;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S3 — Staff Complaint Queue.
 * Fetches server-sorted complaints (priority DESC, slaDueAt ASC), marks high/overdue rows
 * with a red left-edge bar, and allows Reviewing, Resolving, or Dismissing with mandatory staffResponse.
 */
public class StaffComplaintQueueFragment extends Fragment {

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private EmptyStateView emptyStateView;
    private LoadingOverlay loadingOverlay;
    private NotificationBellView notificationBell;
    private StaffComplaintAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s3_complaint_queue, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        swipeRefresh = view.findViewById(R.id.swipeRefreshComplaints);
        emptyStateView = view.findViewById(R.id.emptyStateView);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        notificationBell = view.findViewById(R.id.notificationBell);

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

        RecyclerView rv = view.findViewById(R.id.rvStaffComplaints);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new StaffComplaintAdapter(this::showComplaintActionDialog);
        rv.setAdapter(adapter);

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::fetchComplaints);
    }

    @Override
    public void onResume() {
        super.onResume();
        fetchComplaints();
        refreshUnreadBadge();
    }

    private void fetchComplaints() {
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getComplaints().enqueue(new Callback<List<Complaint>>() {
            @Override
            public void onResponse(@NonNull Call<List<Complaint>> call, @NonNull Response<List<Complaint>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<Complaint> list = response.body();
                    adapter.setItems(list);
                    if (list.isEmpty()) {
                        emptyStateView.setMessage("No complaints in the queue.");
                        emptyStateView.setVisibility(View.VISIBLE);
                    } else {
                        emptyStateView.setVisibility(View.GONE);
                    }
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load complaints."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Complaint>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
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

    private void showComplaintActionDialog(@NonNull Complaint complaint) {
        if (!isAdded() || complaint.getComplaintId() == null) return;

        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        ScrollView scrollView = new ScrollView(requireContext());
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);
        scrollView.addView(container);

        TextView tvMeta = new TextView(requireContext());
        String reporter = complaint.getResidentName() != null ? complaint.getResidentName() : "Resident";
        String purok = complaint.getPurok() != null ? complaint.getPurok() : "Unassigned Purok";
        String priority = complaint.getPriority() != null ? complaint.getPriority().toUpperCase(Locale.US) : "NORMAL";
        tvMeta.setText(reporter + " • " + purok
                + "\nPriority: " + priority + (complaint.isOverdue() ? " (OVERDUE)" : "")
                + "\nSLA Due: " + DateFormatUtils.formatDateTime(complaint.getSlaDueAt()));
        tvMeta.setTextColor(ContextCompat.getColor(requireContext(), R.color.colorTextSecondary));
        container.addView(tvMeta);

        TextView tvDesc = new TextView(requireContext());
        tvDesc.setText("\n" + (complaint.getDescription() != null ? complaint.getDescription() : ""));
        tvDesc.setTextColor(ContextCompat.getColor(requireContext(), R.color.colorTextPrimary));
        container.addView(tvDesc);

        if (complaint.getPhotoUrls() != null && !complaint.getPhotoUrls().isEmpty()) {
            for (int i = 0; i < complaint.getPhotoUrls().size(); i++) {
                final String url = complaint.getPhotoUrls().get(i);
                final int idx = i + 1;
                MaterialButton btnPhoto = new MaterialButton(requireContext());
                btnPhoto.setText("Inspect Attached Photo #" + idx);
                btnPhoto.setOnClickListener(v ->
                        NavUtils.showAuthenticatedImageDialog(requireContext(), "Complaint Photo #" + idx, url));
                container.addView(btnPhoto);
            }
        }

        EditText etResponse = new EditText(requireContext());
        etResponse.setHint("Staff response (required for Resolve or Dismiss)");
        etResponse.setMinLines(3);
        if (complaint.getStaffResponse() != null) {
            etResponse.setText(complaint.getStaffResponse());
        }
        container.addView(etResponse);

        String title = (complaint.getCategory() != null ? complaint.getCategory().toUpperCase(Locale.US) : "COMPLAINT")
                + " • " + (complaint.getStatus() != null ? complaint.getStatus().toUpperCase(Locale.US) : "PENDING");

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(scrollView)
                .setPositiveButton("Resolve", null)
                .setNegativeButton("Dismiss", null)
                .setNeutralButton("Mark Reviewing", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String reply = etResponse.getText().toString().trim();
                if (reply.isEmpty()) {
                    etResponse.setError("Staff response is required to resolve a complaint");
                    return;
                }
                dialog.dismiss();
                submitResolution(complaint.getComplaintId().toString(), "resolved", reply);
            });

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                String reply = etResponse.getText().toString().trim();
                if (reply.isEmpty()) {
                    etResponse.setError("Staff response is required to dismiss a complaint");
                    return;
                }
                dialog.dismiss();
                submitResolution(complaint.getComplaintId().toString(), "dismissed", reply);
            });

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String reply = etResponse.getText().toString().trim();
                dialog.dismiss();
                submitResolution(complaint.getComplaintId().toString(), "reviewing", reply);
            });
        });

        dialog.show();
    }

    private void submitResolution(@NonNull String complaintId, @NonNull String status, @NonNull String responseText) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        if (!responseText.isEmpty()) {
            body.put("staffResponse", responseText);
        }

        loadingOverlay.show();
        repository.resolveComplaint(complaintId, body).enqueue(new Callback<Complaint>() {
            @Override
            public void onResponse(@NonNull Call<Complaint> call, @NonNull Response<Complaint> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful()) {
                    Toast.makeText(requireContext(),
                            "Complaint marked " + status.toUpperCase(Locale.US) + ".",
                            Toast.LENGTH_SHORT).show();
                    fetchComplaints();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to update complaint."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Complaint> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }
}
