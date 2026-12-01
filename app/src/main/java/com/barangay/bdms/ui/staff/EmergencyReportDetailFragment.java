package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.EmergencyReport;
import com.barangay.bdms.network.AuthenticatedImageLoader;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S6 — Emergency Report Detail (Staff/Admin).
 * Hard Rule: "Dispatch Relief" remains disabled until status == "verified" (or "relief_dispatched").
 */
public class EmergencyReportDetailFragment extends Fragment {

    public static final String ARG_REPORT_ID = "reportId";

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private LoadingOverlay loadingOverlay;

    private TextView tvDisasterType, tvPurok, tvReporter, tvAffected, tvCreatedAt, tvDispatchHint;
    private StatusBadge badgeStatus;
    private ChipGroup chipGroupNeeds;
    private MaterialCardView cardPhoto;
    private ImageView ivPhoto;
    private MaterialButton btnVerify, btnDispatchRelief;

    @Nullable
    private String reportId;
    @Nullable
    private EmergencyReport currentReport;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s6_emergency_detail, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());
        reportId = getArguments() != null ? getArguments().getString(ARG_REPORT_ID) : null;

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        swipeRefresh = view.findViewById(R.id.swipeRefreshEmergencyDetail);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        tvDisasterType = view.findViewById(R.id.tvEmergencyDisasterType);
        badgeStatus = view.findViewById(R.id.badgeEmergencyStatus);
        tvPurok = view.findViewById(R.id.tvEmergencyPurok);
        tvReporter = view.findViewById(R.id.tvEmergencyReporter);
        tvAffected = view.findViewById(R.id.tvEmergencyAffected);
        tvCreatedAt = view.findViewById(R.id.tvEmergencyCreatedAt);
        chipGroupNeeds = view.findViewById(R.id.chipGroupEmergencyNeeds);
        cardPhoto = view.findViewById(R.id.cardEmergencyPhoto);
        ivPhoto = view.findViewById(R.id.ivEmergencyPhoto);
        tvDispatchHint = view.findViewById(R.id.tvDispatchEligibilityHint);
        btnVerify = view.findViewById(R.id.btnVerify);
        btnDispatchRelief = view.findViewById(R.id.btnDispatchRelief);

        // Disabled by default until report status is verified
        btnDispatchRelief.setEnabled(false);

        ivPhoto.setOnClickListener(v -> {
            if (currentReport != null && currentReport.getPhotoUrl() != null) {
                NavUtils.showAuthenticatedImageDialog(
                        requireContext(),
                        "Emergency Report Photo",
                        currentReport.getPhotoUrl()
                );
            }
        });

        btnVerify.setOnClickListener(v -> verifyReport());
        btnDispatchRelief.setOnClickListener(v -> openReliefDispatch());

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::fetchDetail);

        if (reportId == null || reportId.trim().isEmpty()) {
            Toast.makeText(requireContext(), "Missing emergency report ID.", Toast.LENGTH_SHORT).show();
            NavUtils.safeNavigateUp(this);
            return;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (reportId != null && !reportId.trim().isEmpty()) {
            fetchDetail();
        }
    }

    private void fetchDetail() {
        if (reportId == null) return;
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getEmergencyReportDetail(reportId).enqueue(new Callback<EmergencyReport>() {
            @Override
            public void onResponse(@NonNull Call<EmergencyReport> call, @NonNull Response<EmergencyReport> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    currentReport = response.body();
                    bindReport(currentReport);
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load emergency report."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<EmergencyReport> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void bindReport(@NonNull EmergencyReport report) {
        String disaster = report.getDisasterType() != null
                ? report.getDisasterType().toUpperCase(Locale.US)
                : "EMERGENCY";
        tvDisasterType.setText(disaster);
        badgeStatus.setStatus(report.getStatus());
        tvPurok.setText("Purok: " + (report.getPurok() != null ? report.getPurok() : "Unassigned"));

        String reporter = report.getResidentName() != null ? report.getResidentName() : "Resident";
        String mobile = report.getResidentMobile() != null && !report.getResidentMobile().isEmpty()
                ? " (" + report.getResidentMobile() + ")"
                : "";
        tvReporter.setText("Reported by: " + reporter + mobile);
        tvAffected.setText("Household members affected: " + report.getHouseholdMembersAffected());
        tvCreatedAt.setText("Reported at: " + DateFormatUtils.formatDateTime(report.getCreatedAt()));

        chipGroupNeeds.removeAllViews();
        if (report.getNeeds() != null && !report.getNeeds().isEmpty()) {
            for (String need : report.getNeeds()) {
                Chip chip = new Chip(requireContext());
                chip.setText(need.toUpperCase(Locale.US));
                chip.setClickable(false);
                chip.setCheckable(false);
                chipGroupNeeds.addView(chip);
            }
        } else {
            Chip chip = new Chip(requireContext());
            chip.setText("No specific needs listed");
            chip.setClickable(false);
            chip.setCheckable(false);
            chipGroupNeeds.addView(chip);
        }

        if (report.getPhotoUrl() != null && !report.getPhotoUrl().trim().isEmpty()) {
            cardPhoto.setVisibility(View.VISIBLE);
            AuthenticatedImageLoader.load(
                    requireContext(),
                    report.getPhotoUrl(),
                    ivPhoto,
                    R.drawable.ic_bdms_logo,
                    1024
            );
        } else {
            cardPhoto.setVisibility(View.GONE);
        }

        String status = report.getStatus() != null ? report.getStatus().toLowerCase(Locale.US) : "reported";
        boolean isReported = "reported".equals(status);
        boolean canDispatch = "verified".equals(status) || "relief_dispatched".equals(status);

        btnVerify.setVisibility(isReported ? View.VISIBLE : View.GONE);
        btnVerify.setEnabled(isReported);

        // HARD RULE: Dispatch Relief stays disabled until status == verified (or relief_dispatched)
        btnDispatchRelief.setEnabled(canDispatch);

        if (isReported) {
            tvDispatchHint.setText("Verify this emergency report before dispatching relief goods.");
        } else if ("verified".equals(status)) {
            tvDispatchHint.setText("Report verified. You may now dispatch relief goods to residents in " + report.getPurok() + ".");
        } else if ("relief_dispatched".equals(status)) {
            tvDispatchHint.setText("Relief dispatch in progress. Open Relief Dispatch to serve remaining unserved residents.");
        } else {
            tvDispatchHint.setText("This emergency report is resolved.");
        }
    }

    private void verifyReport() {
        if (reportId == null) return;
        loadingOverlay.show();
        btnVerify.setEnabled(false);
        repository.verifyEmergencyReport(reportId).enqueue(new Callback<EmergencyReport>() {
            @Override
            public void onResponse(@NonNull Call<EmergencyReport> call, @NonNull Response<EmergencyReport> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    currentReport = response.body();
                    bindReport(currentReport);
                    Toast.makeText(requireContext(),
                            "Emergency report verified. Relief Dispatch is now unlocked.",
                            Toast.LENGTH_SHORT).show();
                } else {
                    btnVerify.setEnabled(true);
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to verify report."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<EmergencyReport> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnVerify.setEnabled(true);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openReliefDispatch() {
        if (currentReport == null || currentReport.getReportId() == null) return;
        String status = currentReport.getStatus() != null ? currentReport.getStatus().toLowerCase(Locale.US) : "";
        if (!"verified".equals(status) && !"relief_dispatched".equals(status)) {
            Toast.makeText(requireContext(), "Verify the report before dispatching relief.", Toast.LENGTH_SHORT).show();
            return;
        }
        Bundle args = new Bundle();
        args.putString(ReliefDispatchFragment.ARG_REPORT_ID, currentReport.getReportId().toString());
        args.putString(ReliefDispatchFragment.ARG_PUROK, currentReport.getPurok());
        args.putString(ReliefDispatchFragment.ARG_DISASTER_TYPE, currentReport.getDisasterType());
        NavUtils.safeNavigate(this, R.id.action_emergencyDetail_to_reliefDispatch, args);
    }
}
