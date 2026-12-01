package com.barangay.bdms.ui.staff;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.barangay.bdms.R;
import com.barangay.bdms.model.DocumentRequest;
import com.barangay.bdms.model.DocumentTypeInfo;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S10 Step 3 — Walk-In Document Request Creation (Staff/Admin).
 * Loads document types and fees live from GET /api/document-types.
 * Displays "Exempted — Walk-In" badge with NO Purok Clearance upload input.
 * Submits POST /api/document-requests/walk-in and returns to S1 Dashboard.
 */
public class WalkInRequestFragment extends Fragment {

    public static final String ARG_RESIDENT_ID = "residentId";
    public static final String ARG_RESIDENT_NAME = "residentName";
    public static final String ARG_RESIDENT_EMAIL = "residentEmail";
    public static final String ARG_RESIDENT_PUROK = "residentPurok";

    private static final String[] PAYMENT_METHODS = {
            "cash", "debit_card", "credit_card", "waived", "demo"
    };

    private BdmsRepository repository;
    private LoadingOverlay loadingOverlay;

    private TextView tvResidentName, tvResidentMeta, tvFeePreview;
    private TextInputLayout tilDocType, tilPurpose;
    private AutoCompleteTextView actvDocType, actvPaymentMethod;
    private TextInputEditText etPurpose, etBizName, etBizType, etBizAddress, etPaymentOr, etStaffNotes;
    private RadioGroup rgDelivery;
    private LinearLayout layoutBusiness;
    private MaterialButton btnSubmit;

    @Nullable
    private String residentId;
    @Nullable
    private String residentName;
    @Nullable
    private String residentEmail;
    @Nullable
    private String residentPurok;

    private final List<DocumentTypeInfo> documentTypes = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_walkin_request, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        if (getArguments() != null) {
            residentId = getArguments().getString(ARG_RESIDENT_ID);
            residentName = getArguments().getString(ARG_RESIDENT_NAME);
            residentEmail = getArguments().getString(ARG_RESIDENT_EMAIL);
            residentPurok = getArguments().getString(ARG_RESIDENT_PUROK);
        }

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        tvResidentName = view.findViewById(R.id.tvWalkInResidentName);
        tvResidentMeta = view.findViewById(R.id.tvWalkInResidentMeta);
        StatusBadge badgeExempted = view.findViewById(R.id.badgeWalkInRequestExempted);
        badgeExempted.setStatus("completed", "EXEMPTED — WALK-IN");

        tilDocType = view.findViewById(R.id.tilWalkInDocType);
        tilPurpose = view.findViewById(R.id.tilWalkInPurpose);
        actvDocType = view.findViewById(R.id.actvWalkInDocType);
        tvFeePreview = view.findViewById(R.id.tvWalkInFeePreview);
        etPurpose = view.findViewById(R.id.etWalkInPurpose);
        rgDelivery = view.findViewById(R.id.rgWalkInDelivery);
        layoutBusiness = view.findViewById(R.id.layoutWalkInBusiness);
        etBizName = view.findViewById(R.id.etWalkInBusinessName);
        etBizType = view.findViewById(R.id.etWalkInBusinessType);
        etBizAddress = view.findViewById(R.id.etWalkInBusinessAddress);
        actvPaymentMethod = view.findViewById(R.id.actvWalkInPaymentMethod);
        etPaymentOr = view.findViewById(R.id.etWalkInPaymentOr);
        etStaffNotes = view.findViewById(R.id.etWalkInStaffNotes);
        btnSubmit = view.findViewById(R.id.btnSubmitWalkInRequest);

        tvResidentName.setText(residentName != null ? residentName : "Walk-In Resident");
        tvResidentMeta.setText((residentPurok != null ? residentPurok : "Unassigned Purok")
                + (residentEmail != null ? " • " + residentEmail : ""));

        ArrayAdapter<String> payAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                PAYMENT_METHODS
        );
        actvPaymentMethod.setAdapter(payAdapter);

        actvDocType.setOnItemClickListener((parent, v, position, id) -> onDocumentTypeSelected(position));
        btnSubmit.setOnClickListener(v -> submitWalkInRequest());

        if (residentId == null || residentId.trim().isEmpty()) {
            Toast.makeText(requireContext(), "Missing resident selection.", Toast.LENGTH_SHORT).show();
            NavUtils.safeNavigateUp(this);
            return;
        }

        loadDocumentTypesLive();
    }

    private void loadDocumentTypesLive() {
        loadingOverlay.show();
        repository.getDocumentTypes().enqueue(new Callback<List<DocumentTypeInfo>>() {
            @Override
            public void onResponse(@NonNull Call<List<DocumentTypeInfo>> call, @NonNull Response<List<DocumentTypeInfo>> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    documentTypes.clear();
                    documentTypes.addAll(response.body());
                    ArrayAdapter<DocumentTypeInfo> adapter = new ArrayAdapter<>(
                            requireContext(),
                            android.R.layout.simple_dropdown_item_1line,
                            documentTypes
                    );
                    actvDocType.setAdapter(adapter);
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load document types."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<DocumentTypeInfo>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void onDocumentTypeSelected(int position) {
        if (position < 0 || position >= documentTypes.size()) return;
        DocumentTypeInfo info = documentTypes.get(position);
        BigDecimal fee = info.getFee() != null ? info.getFee() : BigDecimal.ZERO;
        tvFeePreview.setText(String.format(Locale.US, "Official Fee: PHP %.2f", fee.doubleValue()));

        boolean isBusiness = "Business Clearance".equalsIgnoreCase(info.getDocumentType());
        layoutBusiness.setVisibility(isBusiness ? View.VISIBLE : View.GONE);
    }

    private void submitWalkInRequest() {
        tilDocType.setError(null);
        tilPurpose.setError(null);

        String docType = actvDocType.getText() != null ? actvDocType.getText().toString().trim() : "";
        String purpose = textOf(etPurpose);

        if (docType.isEmpty()) {
            tilDocType.setError("Select a document type");
            return;
        }
        if (purpose.isEmpty()) {
            tilPurpose.setError("Purpose is required");
            return;
        }

        boolean isBusiness = "Business Clearance".equalsIgnoreCase(docType);
        String bizName = textOf(etBizName);
        String bizType = textOf(etBizType);
        String bizAddress = textOf(etBizAddress);
        if (isBusiness && (bizName.isEmpty() || bizType.isEmpty() || bizAddress.isEmpty())) {
            Toast.makeText(requireContext(),
                    "Business name, type, and address are required for Business Clearance.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String delivery = "pickup";
        int checkedDelivery = rgDelivery.getCheckedRadioButtonId();
        if (checkedDelivery == R.id.rbWalkInEmail) {
            delivery = "email";
        } else if (checkedDelivery == R.id.rbWalkInBoth) {
            delivery = "both";
        }

        Map<String, Object> body = new HashMap<>();
        body.put("userId", residentId);
        body.put("documentType", docType);
        body.put("purpose", purpose);
        body.put("deliveryMethod", delivery);
        if (isBusiness) {
            body.put("businessName", bizName);
            body.put("businessType", bizType);
            body.put("businessAddress", bizAddress);
        }

        String paymentMethod = actvPaymentMethod.getText() != null ? actvPaymentMethod.getText().toString().trim() : "";
        String paymentOr = textOf(etPaymentOr);
        String notes = textOf(etStaffNotes);
        if (!paymentMethod.isEmpty()) {
            body.put("paymentMethod", paymentMethod);
        }
        if (!paymentOr.isEmpty()) {
            body.put("paymentOrNumber", paymentOr);
        }
        if (!notes.isEmpty()) {
            body.put("staffNotes", notes);
        }

        loadingOverlay.show();
        btnSubmit.setEnabled(false);

        repository.createWalkInDocumentRequest(body).enqueue(new Callback<DocumentRequest>() {
            @Override
            public void onResponse(@NonNull Call<DocumentRequest> call, @NonNull Response<DocumentRequest> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSubmit.setEnabled(true);
                if (response.isSuccessful() && response.body() != null) {
                    DocumentRequest created = response.body();
                    String ctrl = created.getControlNumber() != null ? created.getControlNumber() : "Generated";
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Walk-In Request Created")
                            .setMessage("Document: " + created.getDocumentType()
                                    + "\nControl Number: " + ctrl
                                    + "\nClearance: Exempted (Walk-In)")
                            .setCancelable(false)
                            .setPositiveButton("Back to Dashboard", (d, w) -> {
                                if (isAdded()) {
                                    NavHostFragment.findNavController(WalkInRequestFragment.this)
                                            .popBackStack(R.id.staffDashboardFragment, false);
                                }
                            })
                            .show();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to create walk-in request."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<DocumentRequest> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSubmit.setEnabled(true);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private String textOf(@Nullable TextInputEditText editText) {
        return editText != null && editText.getText() != null ? editText.getText().toString().trim() : "";
    }
}
