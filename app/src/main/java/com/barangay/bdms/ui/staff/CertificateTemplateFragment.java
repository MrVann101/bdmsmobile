package com.barangay.bdms.ui.staff;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.barangay.bdms.R;
import com.barangay.bdms.model.CertificateTemplate;
import com.barangay.bdms.model.DocumentTypeInfo;
import com.barangay.bdms.network.AuthenticatedImageLoader;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.DateFormatUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.PhotoPickerHelper;
import com.barangay.bdms.ui.common.StatusBadge;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S9 — Certificate Template Settings (Admin-only).
 * Replaces the drifted Evacuee Registration mockup.
 */
public class CertificateTemplateFragment extends Fragment {

    private static final String STATE_SEAL_PICKER = "state_seal_picker";
    private static final String STATE_SIG_PICKER = "state_sig_picker";

    private static final ExecutorService UPLOAD_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private BdmsRepository repository;
    private PhotoPickerHelper sealPicker;
    private PhotoPickerHelper signaturePicker;

    private AutoCompleteTextView actvDocType;
    private StatusBadge badgeStatus;
    private TextView tvUpdatedAt;
    private TextView tvSealHint;
    private TextView tvSignatureHint;
    private ImageView ivSealPreview;
    private ImageView ivSignaturePreview;
    private TextInputLayout tilOfficialName;
    private TextInputLayout tilOfficialTitle;
    private TextInputEditText etOfficialName;
    private TextInputEditText etOfficialTitle;
    private MaterialButton btnSave;
    private LoadingOverlay loadingOverlay;

    private final List<String> documentTypes = new ArrayList<>();
    @Nullable
    private String selectedDocType;
    @Nullable
    private CertificateTemplate currentTemplate;
    @Nullable
    private Uri pendingSealUri;
    @Nullable
    private Uri pendingSignatureUri;

    private Call<List<DocumentTypeInfo>> docTypesCall;
    private Call<CertificateTemplate> templateCall;
    private Call<CertificateTemplate> saveCall;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sealPicker = new PhotoPickerHelper(this, new PhotoPickerHelper.OnPhotoPickedListener() {
            @Override
            public void onPhotoPicked(@NonNull Uri uri) {
                pendingSealUri = uri;
                if (ivSealPreview != null) {
                    ivSealPreview.setImageURI(uri);
                }
                if (tvSealHint != null) {
                    tvSealHint.setText("New seal image selected (unsaved)");
                }
            }

            @Override
            public void onPhotoError(@NonNull String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                }
            }
        });

        signaturePicker = new PhotoPickerHelper(this, new PhotoPickerHelper.OnPhotoPickedListener() {
            @Override
            public void onPhotoPicked(@NonNull Uri uri) {
                pendingSignatureUri = uri;
                if (ivSignaturePreview != null) {
                    ivSignaturePreview.setImageURI(uri);
                }
                if (tvSignatureHint != null) {
                    tvSignatureHint.setText("New signature image selected (unsaved)");
                }
            }

            @Override
            public void onPhotoError(@NonNull String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                }
            }
        });

        if (savedInstanceState != null) {
            sealPicker.restoreInstanceState(savedInstanceState.getBundle(STATE_SEAL_PICKER));
            signaturePicker.restoreInstanceState(savedInstanceState.getBundle(STATE_SIG_PICKER));
            pendingSealUri = sealPicker.getSelectedUri();
            pendingSignatureUri = signaturePicker.getSelectedUri();
        }
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s9_certificate_template, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        actvDocType = view.findViewById(R.id.actvTemplateDocType);
        badgeStatus = view.findViewById(R.id.badgeTemplateStatus);
        tvUpdatedAt = view.findViewById(R.id.tvTemplateUpdatedAt);
        tvSealHint = view.findViewById(R.id.tvSealHint);
        tvSignatureHint = view.findViewById(R.id.tvSignatureHint);
        ivSealPreview = view.findViewById(R.id.ivSealPreview);
        ivSignaturePreview = view.findViewById(R.id.ivSignaturePreview);
        tilOfficialName = view.findViewById(R.id.tilOfficialName);
        tilOfficialTitle = view.findViewById(R.id.tilOfficialTitle);
        etOfficialName = view.findViewById(R.id.etOfficialName);
        etOfficialTitle = view.findViewById(R.id.etOfficialTitle);
        btnSave = view.findViewById(R.id.btnSaveTemplate);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        badgeStatus.setStatus("pending", "NOT CONFIGURED");

        view.findViewById(R.id.btnBackTemplate).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        view.findViewById(R.id.btnPickSeal).setOnClickListener(v ->
                sealPicker.showPickerDialog(requireContext()));
        view.findViewById(R.id.btnPickSignature).setOnClickListener(v ->
                signaturePicker.showPickerDialog(requireContext()));

        actvDocType.setOnItemClickListener((parent, itemView, position, id) -> {
            if (position >= 0 && position < documentTypes.size()) {
                selectedDocType = documentTypes.get(position);
                pendingSealUri = null;
                pendingSignatureUri = null;
                sealPicker.clearSelection();
                signaturePicker.clearSelection();
                loadTemplate(selectedDocType);
            }
        });

        btnSave.setOnClickListener(v -> saveTemplate());
        loadDocumentTypes();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (sealPicker != null) {
            Bundle b = new Bundle();
            sealPicker.saveInstanceState(b);
            outState.putBundle(STATE_SEAL_PICKER, b);
        }
        if (signaturePicker != null) {
            Bundle b = new Bundle();
            signaturePicker.saveInstanceState(b);
            outState.putBundle(STATE_SIG_PICKER, b);
        }
    }

    private void loadDocumentTypes() {
        loadingOverlay.show();
        docTypesCall = repository.getDocumentTypes();
        docTypesCall.enqueue(new Callback<List<DocumentTypeInfo>>() {
            @Override
            public void onResponse(
                    @NonNull Call<List<DocumentTypeInfo>> call,
                    @NonNull Response<List<DocumentTypeInfo>> response
            ) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    documentTypes.clear();
                    for (DocumentTypeInfo info : response.body()) {
                        if (info.getDocumentType() != null && !info.getDocumentType().trim().isEmpty()) {
                            documentTypes.add(info.getDocumentType().trim());
                        }
                    }
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(
                            requireContext(),
                            android.R.layout.simple_dropdown_item_1line,
                            documentTypes
                    );
                    actvDocType.setAdapter(adapter);

                    if (!documentTypes.isEmpty()) {
                        selectedDocType = documentTypes.get(0);
                        actvDocType.setText(selectedDocType, false);
                        loadTemplate(selectedDocType);
                    } else {
                        loadingOverlay.hide();
                    }
                } else {
                    loadingOverlay.hide();
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load document types."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<DocumentTypeInfo>> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error loading document types.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadTemplate(@NonNull String docType) {
        if (templateCall != null) {
            templateCall.cancel();
        }
        loadingOverlay.show();
        templateCall = repository.getCertificateTemplate(docType);
        templateCall.enqueue(new Callback<CertificateTemplate>() {
            @Override
            public void onResponse(
                    @NonNull Call<CertificateTemplate> call,
                    @NonNull Response<CertificateTemplate> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                if (response.isSuccessful() && response.body() != null) {
                    bindTemplate(response.body());
                } else {
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load certificate template."),
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<CertificateTemplate> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                Toast.makeText(requireContext(), "Network error loading template.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void bindTemplate(@NonNull CertificateTemplate template) {
        currentTemplate = template;
        if (template.isConfigured()) {
            badgeStatus.setStatus("completed", "CONFIGURED");
        } else {
            badgeStatus.setStatus("pending", "INCOMPLETE");
        }

        if (template.getUpdatedAt() != null) {
            tvUpdatedAt.setText("Last updated: " + DateFormatUtils.formatDateTime(template.getUpdatedAt()));
        } else {
            tvUpdatedAt.setText("Last updated: Not saved yet");
        }

        etOfficialName.setText(template.getOfficialName() != null ? template.getOfficialName() : "");
        etOfficialTitle.setText(template.getOfficialTitle() != null ? template.getOfficialTitle() : "");
        tilOfficialName.setError(null);
        tilOfficialTitle.setError(null);

        if (pendingSealUri != null) {
            ivSealPreview.setImageURI(pendingSealUri);
            tvSealHint.setText("New seal image selected (unsaved)");
        } else if (template.getSealUrl() != null && !template.getSealUrl().trim().isEmpty()) {
            AuthenticatedImageLoader.load(requireContext(), template.getSealUrl(), ivSealPreview, R.drawable.ic_admin_template);
            tvSealHint.setText("Current barangay seal loaded");
        } else {
            ivSealPreview.setImageResource(R.drawable.ic_admin_template);
            tvSealHint.setText("No seal uploaded yet (PNG, JPEG, or WebP under 5 MB)");
        }

        if (pendingSignatureUri != null) {
            ivSignaturePreview.setImageURI(pendingSignatureUri);
            tvSignatureHint.setText("New signature image selected (unsaved)");
        } else if (template.getSignatureUrl() != null && !template.getSignatureUrl().trim().isEmpty()) {
            AuthenticatedImageLoader.load(requireContext(), template.getSignatureUrl(), ivSignaturePreview, R.drawable.ic_admin_template);
            tvSignatureHint.setText("Current official signature loaded");
        } else {
            ivSignaturePreview.setImageResource(R.drawable.ic_admin_template);
            tvSignatureHint.setText("No signature uploaded yet (PNG, JPEG, or WebP under 5 MB)");
        }
    }

    private void saveTemplate() {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }
        if (selectedDocType == null || selectedDocType.trim().isEmpty()) {
            Toast.makeText(requireContext(), "Please select a document type first.", Toast.LENGTH_SHORT).show();
            return;
        }

        String officialName = etOfficialName.getText() != null ? etOfficialName.getText().toString().trim() : "";
        String officialTitle = etOfficialTitle.getText() != null ? etOfficialTitle.getText().toString().trim() : "";

        boolean valid = true;
        if (officialName.isEmpty()) {
            tilOfficialName.setError("Signing official's name is required");
            valid = false;
        } else {
            tilOfficialName.setError(null);
        }
        if (officialTitle.isEmpty()) {
            tilOfficialTitle.setError("Signing official's title is required");
            valid = false;
        } else {
            tilOfficialTitle.setError(null);
        }
        if (!valid) {
            return;
        }

        loadingOverlay.show();
        btnSave.setEnabled(false);

        final android.content.Context appCtx = requireContext().getApplicationContext();
        final Uri sealUriCopy = pendingSealUri;
        final Uri sigUriCopy = pendingSignatureUri;
        final String docTypeCopy = selectedDocType;

        UPLOAD_EXECUTOR.execute(() -> {
            try {
                MultipartBody.Part sealPart = sealUriCopy != null
                        ? PhotoPickerHelper.buildMultipartPart(appCtx, "seal", sealUriCopy)
                        : null;
                MultipartBody.Part sigPart = sigUriCopy != null
                        ? PhotoPickerHelper.buildMultipartPart(appCtx, "signature", sigUriCopy)
                        : null;

                MAIN_HANDLER.post(() -> {
                    if (!isAdded()) return;
                    submitTemplateMultipart(docTypeCopy, officialName, officialTitle, sealPart, sigPart);
                });
            } catch (IOException e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Unable to process selected image.";
                MAIN_HANDLER.post(() -> {
                    if (!isAdded()) return;
                    loadingOverlay.hide();
                    btnSave.setEnabled(true);
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void submitTemplateMultipart(
            @NonNull String docType,
            @NonNull String officialName,
            @NonNull String officialTitle,
            @Nullable MultipartBody.Part sealPart,
            @Nullable MultipartBody.Part sigPart
    ) {
        MediaType textPlain = MediaType.parse("text/plain");
        RequestBody nameBody = RequestBody.create(textPlain, officialName);
        RequestBody titleBody = RequestBody.create(textPlain, officialTitle);

        saveCall = repository.updateCertificateTemplateMultipart(docType, nameBody, titleBody, sealPart, sigPart);
        saveCall.enqueue(new Callback<CertificateTemplate>() {
            @Override
            public void onResponse(
                    @NonNull Call<CertificateTemplate> call,
                    @NonNull Response<CertificateTemplate> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSave.setEnabled(true);

                if (response.isSuccessful() && response.body() != null) {
                    if (currentTemplate != null) {
                        AuthenticatedImageLoader.invalidate(currentTemplate.getSealUrl());
                        AuthenticatedImageLoader.invalidate(currentTemplate.getSignatureUrl());
                    }
                    CertificateTemplate saved = response.body();
                    AuthenticatedImageLoader.invalidate(saved.getSealUrl());
                    AuthenticatedImageLoader.invalidate(saved.getSignatureUrl());

                    pendingSealUri = null;
                    pendingSignatureUri = null;
                    sealPicker.clearSelection();
                    signaturePicker.clearSelection();

                    bindTemplate(saved);
                    Toast.makeText(requireContext(), "Certificate template saved.", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(
                            requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to save certificate template."),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<CertificateTemplate> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                btnSave.setEnabled(true);
                Toast.makeText(requireContext(), "Network error saving template.", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (docTypesCall != null) docTypesCall.cancel();
        if (templateCall != null) templateCall.cancel();
        if (saveCall != null) saveCall.cancel();
        super.onDestroyView();
    }
}
