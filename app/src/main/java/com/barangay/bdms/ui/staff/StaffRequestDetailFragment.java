package com.barangay.bdms.ui.staff;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.barangay.bdms.R;
import com.barangay.bdms.model.DocumentRequest;
import com.barangay.bdms.network.AuthenticatedImageLoader;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S2 — Document Request Detail & Processing (Staff/Admin).
 * Enforces walk-in clearance exemption, online Purok Clearance review, lifecycle progression,
 * manual payment recording, internal staff notes, and PDF certificate download.
 */
public class StaffRequestDetailFragment extends Fragment {

    public static final String ARG_REQUEST_ID = "requestId";

    private static final String[] PAYMENT_METHODS = {
            "cash", "debit_card", "credit_card", "waived", "demo"
    };

    private BdmsRepository repository;
    private SwipeRefreshLayout swipeRefresh;
    private LoadingOverlay loadingOverlay;

    private TextView tvDocType, tvControlNumber, tvResident, tvPurpose, tvMeta, tvCreatedAt;
    private TextView tvBusinessInfo, tvRejectionReason, tvLifecycleHint;
    private LinearLayout layoutBusiness, layoutRejection;
    private StatusBadge badgeDetailStatus, badgeWalkInExempted, badgeClearanceState, badgePaymentState;
    private MaterialCardView cardWalkInExemption, cardClearanceVerification;
    private ImageView ivClearancePreview;
    private MaterialButton btnVerifyClearance, btnRejectClearance;
    private MaterialButton btnAdvanceStatus, btnRejectRequest, btnDownloadCertificate;
    private AutoCompleteTextView actvPaymentMethod;
    private TextInputEditText etPaymentOrNumber, etStaffNotes;
    private MaterialButton btnConfirmPayment, btnSaveStaffNotes;

    @Nullable
    private String requestId;
    @Nullable
    private DocumentRequest currentRequest;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_request_detail, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());
        requestId = getArguments() != null ? getArguments().getString(ARG_REQUEST_ID) : null;

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        swipeRefresh = view.findViewById(R.id.swipeRefreshStaffDetail);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        tvDocType = view.findViewById(R.id.tvDetailDocType);
        badgeDetailStatus = view.findViewById(R.id.badgeDetailStatus);
        tvControlNumber = view.findViewById(R.id.tvDetailControlNumber);
        tvResident = view.findViewById(R.id.tvDetailResident);
        tvPurpose = view.findViewById(R.id.tvDetailPurpose);
        tvMeta = view.findViewById(R.id.tvDetailMeta);
        tvCreatedAt = view.findViewById(R.id.tvDetailCreatedAt);
        layoutBusiness = view.findViewById(R.id.layoutDetailBusiness);
        tvBusinessInfo = view.findViewById(R.id.tvDetailBusinessInfo);
        layoutRejection = view.findViewById(R.id.layoutRejectionBanner);
        tvRejectionReason = view.findViewById(R.id.tvDetailRejectionReason);

        cardWalkInExemption = view.findViewById(R.id.cardWalkInExemption);
        badgeWalkInExempted = view.findViewById(R.id.badgeWalkInExempted);
        cardClearanceVerification = view.findViewById(R.id.cardClearanceVerification);
        badgeClearanceState = view.findViewById(R.id.badgeClearanceState);
        ivClearancePreview = view.findViewById(R.id.ivClearancePreview);
        btnVerifyClearance = view.findViewById(R.id.btnVerifyClearance);
        btnRejectClearance = view.findViewById(R.id.btnRejectClearance);

        tvLifecycleHint = view.findViewById(R.id.tvLifecycleHint);
        btnAdvanceStatus = view.findViewById(R.id.btnAdvanceStatus);
        btnRejectRequest = view.findViewById(R.id.btnRejectRequest);
        btnDownloadCertificate = view.findViewById(R.id.btnDownloadCertificate);

        badgePaymentState = view.findViewById(R.id.badgePaymentState);
        actvPaymentMethod = view.findViewById(R.id.actvPaymentMethod);
        etPaymentOrNumber = view.findViewById(R.id.etPaymentOrNumber);
        etStaffNotes = view.findViewById(R.id.etStaffNotes);
        btnConfirmPayment = view.findViewById(R.id.btnConfirmPayment);
        btnSaveStaffNotes = view.findViewById(R.id.btnSaveStaffNotes);

        ArrayAdapter<String> methodAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                PAYMENT_METHODS
        );
        actvPaymentMethod.setAdapter(methodAdapter);

        ivClearancePreview.setOnClickListener(v -> {
            if (currentRequest != null && currentRequest.getPurokClearanceUrl() != null) {
                NavUtils.showAuthenticatedImageDialog(
                        requireContext(),
                        "Purok Clearance Endorsement",
                        currentRequest.getPurokClearanceUrl()
                );
            }
        });

        btnVerifyClearance.setOnClickListener(v -> submitClearanceVerification(true, null));
        btnRejectClearance.setOnClickListener(v -> promptClearanceRejection());

        btnAdvanceStatus.setOnClickListener(v -> advanceRequestStatus());
        btnRejectRequest.setOnClickListener(v -> promptRequestRejection());
        btnDownloadCertificate.setOnClickListener(v -> downloadCertificatePdf());

        btnConfirmPayment.setOnClickListener(v -> confirmPayment());
        btnSaveStaffNotes.setOnClickListener(v -> saveStaffNotes());

        swipeRefresh.setColorSchemeResources(R.color.colorPrimary);
        swipeRefresh.setOnRefreshListener(this::fetchDetail);

        if (requestId == null || requestId.trim().isEmpty()) {
            Toast.makeText(requireContext(), "Missing document request ID.", Toast.LENGTH_SHORT).show();
            NavUtils.safeNavigateUp(this);
            return;
        }
        fetchDetail();
    }

    private void fetchDetail() {
        if (requestId == null) return;
        if (!swipeRefresh.isRefreshing()) {
            loadingOverlay.show();
        }
        repository.getDocumentRequestDetail(requestId).enqueue(new Callback<DocumentRequest>() {
            @Override
            public void onResponse(@NonNull Call<DocumentRequest> call, @NonNull Response<DocumentRequest> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null) {
                    currentRequest = response.body();
                    bindRequest(currentRequest);
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load request detail."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<DocumentRequest> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                swipeRefresh.setRefreshing(false);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void bindRequest(@NonNull DocumentRequest req) {
        tvDocType.setText(req.getDocumentType() != null ? req.getDocumentType() : "Document Request");
        badgeDetailStatus.setStatus(req.getStatus());
        tvControlNumber.setText("Control #: " + (req.getControlNumber() != null ? req.getControlNumber() : "Pending"));

        String residentName = req.getResidentName() != null ? req.getResidentName() : "Resident";
        String residentPurok = req.getResidentPurok() != null ? " • " + req.getResidentPurok() : "";
        String residentMobile = req.getResidentMobile() != null && !req.getResidentMobile().isEmpty()
                ? " • " + req.getResidentMobile()
                : "";
        tvResident.setText("Resident: " + residentName + residentPurok + residentMobile);

        tvPurpose.setText("Purpose: " + (req.getPurpose() != null ? req.getPurpose() : "—"));
        BigDecimal fee = req.getFee() != null ? req.getFee() : BigDecimal.ZERO;
        String delivery = req.getDeliveryMethod() != null ? req.getDeliveryMethod().toUpperCase(Locale.US) : "PICKUP";
        tvMeta.setText(String.format(Locale.US, "Delivery: %s • Fee: PHP %.2f", delivery, fee.doubleValue()));
        tvCreatedAt.setText("Submitted: " + DateFormatUtils.formatDateTime(req.getCreatedAt()));

        if (req.getBusinessName() != null && !req.getBusinessName().isEmpty()) {
            layoutBusiness.setVisibility(View.VISIBLE);
            tvBusinessInfo.setText(
                    req.getBusinessName()
                            + "\nType: " + (req.getBusinessType() != null ? req.getBusinessType() : "—")
                            + "\nAddress: " + (req.getBusinessAddress() != null ? req.getBusinessAddress() : "—")
            );
        } else {
            layoutBusiness.setVisibility(View.GONE);
        }

        if ("rejected".equalsIgnoreCase(req.getStatus()) && req.getRejectionReason() != null) {
            layoutRejection.setVisibility(View.VISIBLE);
            tvRejectionReason.setText(req.getRejectionReason());
        } else {
            layoutRejection.setVisibility(View.GONE);
        }

        // HARD RULE: Walk-in requests hide clearance photo & Verify/Reject buttons, show "Exempted (Walk-In)"
        if (req.isWalkIn()) {
            cardWalkInExemption.setVisibility(View.VISIBLE);
            badgeWalkInExempted.setStatus("completed", "EXEMPTED (WALK-IN)");
            cardClearanceVerification.setVisibility(View.GONE);
        } else {
            cardWalkInExemption.setVisibility(View.GONE);
            cardClearanceVerification.setVisibility(View.VISIBLE);
            if (req.isPurokClearanceVerified()) {
                badgeClearanceState.setStatus("completed", "VERIFIED");
                btnVerifyClearance.setEnabled(false);
            } else {
                badgeClearanceState.setStatus("pending", "UNVERIFIED");
                btnVerifyClearance.setEnabled(true);
            }
            boolean isTerminal = "completed".equalsIgnoreCase(req.getStatus()) || "rejected".equalsIgnoreCase(req.getStatus());
            btnRejectClearance.setEnabled(!isTerminal);
            AuthenticatedImageLoader.load(
                    requireContext(),
                    req.getPurokClearanceUrl(),
                    ivClearancePreview,
                    R.drawable.ic_bdms_logo,
                    1024
            );
        }

        // Lifecycle progression controls
        String status = req.getStatus() != null ? req.getStatus().toLowerCase(Locale.US) : "pending";
        if ("pending".equals(status)) {
            btnAdvanceStatus.setVisibility(View.VISIBLE);
            btnAdvanceStatus.setText("Move to Processing");
            boolean canLeavePending = req.isWalkIn() || req.isPurokClearanceVerified();
            btnAdvanceStatus.setEnabled(canLeavePending);
            tvLifecycleHint.setText(canLeavePending
                    ? "Ready to begin processing this request."
                    : "Verify the uploaded Purok Clearance before moving past pending.");
            btnRejectRequest.setVisibility(View.VISIBLE);
        } else if ("processing".equals(status)) {
            btnAdvanceStatus.setVisibility(View.VISIBLE);
            btnAdvanceStatus.setEnabled(true);
            btnAdvanceStatus.setText("Mark Ready & Generate PDF");
            tvLifecycleHint.setText("Moving to Ready generates the official PDF certificate and notifies the resident.");
            btnRejectRequest.setVisibility(View.VISIBLE);
        } else if ("ready".equals(status)) {
            btnAdvanceStatus.setVisibility(View.VISIBLE);
            btnAdvanceStatus.setEnabled(true);
            btnAdvanceStatus.setText("Mark Completed (Handed Over)");
            tvLifecycleHint.setText("Certificate is ready for pickup/delivery. Mark Completed once handed over.");
            btnRejectRequest.setVisibility(View.GONE);
        } else {
            btnAdvanceStatus.setVisibility(View.GONE);
            btnRejectRequest.setVisibility(View.GONE);
            tvLifecycleHint.setText("completed".equals(status)
                    ? "Completed on " + DateFormatUtils.formatDateTime(req.getCompletedAt())
                    : "This request was rejected.");
        }

        boolean hasPdf = ("ready".equals(status) || "completed".equals(status))
                && req.getCertificateUrl() != null && !req.getCertificateUrl().isEmpty();
        btnDownloadCertificate.setVisibility(hasPdf ? View.VISIBLE : View.GONE);

        // Payment & notes binding
        boolean paid = "confirmed".equalsIgnoreCase(req.getPaymentStatus());
        badgePaymentState.setStatus(paid ? "completed" : "pending", paid ? "CONFIRMED" : "PENDING");
        if (req.getPaymentMethod() != null && !req.getPaymentMethod().isEmpty()) {
            actvPaymentMethod.setText(req.getPaymentMethod(), false);
        }
        etPaymentOrNumber.setText(req.getPaymentOrNumber() != null ? req.getPaymentOrNumber() : "");
        etStaffNotes.setText(req.getStaffNotes() != null ? req.getStaffNotes() : "");
    }

    private void submitClearanceVerification(boolean verified, @Nullable String reason) {
        if (requestId == null) return;
        Map<String, Object> body = new HashMap<>();
        body.put("verified", verified);
        if (reason != null && !reason.trim().isEmpty()) {
            body.put("rejectionReason", reason.trim());
        }

        loadingOverlay.show();
        repository.verifyClearance(requestId, body).enqueue(new Callback<DocumentRequest>() {
            @Override
            public void onResponse(@NonNull Call<DocumentRequest> call, @NonNull Response<DocumentRequest> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    currentRequest = response.body();
                    bindRequest(currentRequest);
                    Toast.makeText(requireContext(),
                            verified ? "Purok Clearance verified." : "Clearance rejected; resident notified.",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to update clearance verification."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<DocumentRequest> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void promptClearanceRejection() {
        EditText input = new EditText(requireContext());
        input.setHint("Reason (e.g. Blurry scan, missing Purok leader signature)");
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(requireContext())
                .setTitle("Reject Purok Clearance")
                .setMessage("Resident will be notified to re-upload a valid Purok Clearance.")
                .setView(input)
                .setPositiveButton("Reject Clearance", (d, w) ->
                        submitClearanceVerification(false, input.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void advanceRequestStatus() {
        if (currentRequest == null || requestId == null) return;
        String current = currentRequest.getStatus() != null
                ? currentRequest.getStatus().toLowerCase(Locale.US)
                : "pending";
        String nextStatus;
        if ("pending".equals(current)) {
            if (!currentRequest.isWalkIn() && !currentRequest.isPurokClearanceVerified()) {
                Toast.makeText(requireContext(),
                        "Verify Purok Clearance before moving past pending.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            nextStatus = "processing";
        } else if ("processing".equals(current)) {
            nextStatus = "ready";
        } else if ("ready".equals(current)) {
            nextStatus = "completed";
        } else {
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("status", nextStatus);
        patchRequest(body, "Status updated to " + nextStatus.toUpperCase(Locale.US));
    }

    private void promptRequestRejection() {
        EditText input = new EditText(requireContext());
        input.setHint("Enter rejection reason (required)");
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Reject Document Request")
                .setMessage("Provide a clear reason that will be shown to the resident.")
                .setView(input)
                .setPositiveButton("Reject Request", null)
                .setNegativeButton("Cancel", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = input.getText().toString().trim();
            if (reason.isEmpty()) {
                input.setError("Rejection reason is required");
                return;
            }
            dialog.dismiss();
            Map<String, Object> body = new HashMap<>();
            body.put("status", "rejected");
            body.put("rejectionReason", reason);
            patchRequest(body, "Document request rejected.");
        }));
        dialog.show();
    }

    private void confirmPayment() {
        String method = actvPaymentMethod.getText() != null ? actvPaymentMethod.getText().toString().trim() : "";
        String orNumber = etPaymentOrNumber.getText() != null ? etPaymentOrNumber.getText().toString().trim() : "";
        String notes = etStaffNotes.getText() != null ? etStaffNotes.getText().toString().trim() : "";

        if (method.isEmpty()) {
            Toast.makeText(requireContext(), "Select a payment method first.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("paymentStatus", "confirmed");
        body.put("paymentMethod", method);
        if (!orNumber.isEmpty()) {
            body.put("paymentOrNumber", orNumber);
        }
        if (!notes.isEmpty()) {
            body.put("staffNotes", notes);
        }
        patchRequest(body, "Payment confirmed.");
    }

    private void saveStaffNotes() {
        String notes = etStaffNotes.getText() != null ? etStaffNotes.getText().toString().trim() : "";
        Map<String, Object> body = new HashMap<>();
        body.put("staffNotes", notes);
        patchRequest(body, "Internal staff notes saved.");
    }

    private void patchRequest(@NonNull Map<String, Object> body, @NonNull String successMessage) {
        if (requestId == null) return;
        loadingOverlay.show();
        repository.updateDocumentRequest(requestId, body).enqueue(new Callback<DocumentRequest>() {
            @Override
            public void onResponse(@NonNull Call<DocumentRequest> call, @NonNull Response<DocumentRequest> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    currentRequest = response.body();
                    bindRequest(currentRequest);
                    Toast.makeText(requireContext(), successMessage, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to update request."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<DocumentRequest> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void downloadCertificatePdf() {
        if (requestId == null || !isAdded()) return;
        Context appContext = requireContext().getApplicationContext();
        loadingOverlay.show();
        repository.downloadCertificate(requestId).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    ResponseBody body = response.body();
                    ioExecutor.execute(() -> writeAndOpenPdf(appContext, body));
                } else {
                    loadingOverlay.hide();
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Certificate PDF not available."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Download failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void writeAndOpenPdf(@NonNull Context appContext, @NonNull ResponseBody body) {
        try {
            File certDir = new File(appContext.getCacheDir(), "certificates");
            if (!certDir.exists()) certDir.mkdirs();

            String name = currentRequest != null && currentRequest.getControlNumber() != null
                    ? currentRequest.getControlNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                    : "certificate";
            File outFile = new File(certDir, name + ".pdf");

            try (InputStream is = body.byteStream();
                 FileOutputStream fos = new FileOutputStream(outFile)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    fos.write(buffer, 0, read);
                }
                fos.flush();
            }

            mainHandler.post(() -> {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Uri uri = FileProvider.getUriForFile(
                        requireContext(),
                        requireContext().getPackageName() + ".fileprovider",
                        outFile
                );
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(uri, "application/pdf");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(intent, "Open Certificate PDF"));
                } catch (Exception e) {
                    Toast.makeText(requireContext(),
                            "Certificate saved to " + outFile.getName(),
                            Toast.LENGTH_LONG).show();
                }
            });
        } catch (Exception e) {
            mainHandler.post(() -> {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Error saving PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
            });
        }
    }

    @Override
    public void onDestroy() {
        ioExecutor.shutdownNow();
        super.onDestroy();
    }
}
