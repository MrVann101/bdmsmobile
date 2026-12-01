package com.barangay.bdms.ui.staff;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.util.Patterns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.barangay.bdms.R;
import com.barangay.bdms.model.AdminUserCreateResponse;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S12 (Create) — Create Staff / Admin Account (Admin-only).
 * Loads Puroks live from GET /api/puroks and displays the returned temporary password
 * ONCE on a Credential Slip without persisting or re-fetching it.
 */
public class UserCreateFragment extends Fragment {

    private static final String[] CREATABLE_ROLES = new String[]{"staff", "admin"};

    private BdmsRepository repository;
    private MaterialCardView cardForm;
    private MaterialCardView cardCredentialSlip;
    private TextInputLayout tilFullName;
    private TextInputLayout tilEmail;
    private TextInputEditText etFullName;
    private TextInputEditText etEmail;
    private TextInputEditText etUsername;
    private TextInputEditText etMobile;
    private AutoCompleteTextView actvPurok;
    private AutoCompleteTextView actvRole;
    private MaterialButton btnSubmit;
    private LoadingOverlay loadingOverlay;

    private TextView tvSlipTitle;
    private TextView tvSlipEmail;
    private TextView tvSlipPassword;

    private String selectedRole = "staff";
    @Nullable
    private String selectedPurok = null;
    private Call<List<Purok>> puroksCall;
    private Call<AdminUserCreateResponse> createCall;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_user_create, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        repository = new BdmsRepository(requireContext());
        cardForm = view.findViewById(R.id.cardUserCreateForm);
        cardCredentialSlip = view.findViewById(R.id.cardCredentialSlip);
        tilFullName = view.findViewById(R.id.tilCreateFullName);
        tilEmail = view.findViewById(R.id.tilCreateEmail);
        etFullName = view.findViewById(R.id.etCreateFullName);
        etEmail = view.findViewById(R.id.etCreateEmail);
        etUsername = view.findViewById(R.id.etCreateUsername);
        etMobile = view.findViewById(R.id.etCreateMobile);
        actvPurok = view.findViewById(R.id.actvCreatePurok);
        actvRole = view.findViewById(R.id.actvCreateRole);
        btnSubmit = view.findViewById(R.id.btnSubmitCreateUser);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);

        tvSlipTitle = view.findViewById(R.id.tvSlipTitle);
        tvSlipEmail = view.findViewById(R.id.tvSlipEmail);
        tvSlipPassword = view.findViewById(R.id.tvSlipPassword);

        view.findViewById(R.id.btnBackUserCreate).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());
        view.findViewById(R.id.btnSlipDone).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        ArrayAdapter<String> roleAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                new String[]{"Staff", "Admin"}
        );
        actvRole.setAdapter(roleAdapter);
        actvRole.setText("Staff", false);
        actvRole.setOnItemClickListener((parent, itemView, position, id) -> {
            if (position >= 0 && position < CREATABLE_ROLES.length) {
                selectedRole = CREATABLE_ROLES[position];
            }
        });

        btnSubmit.setOnClickListener(v -> submitCreateUser());
        loadPuroks();
    }

    private void loadPuroks() {
        puroksCall = repository.getPuroks();
        puroksCall.enqueue(new Callback<List<Purok>>() {
            @Override
            public void onResponse(@NonNull Call<List<Purok>> call, @NonNull Response<List<Purok>> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<String> names = new ArrayList<>();
                    names.add("None");
                    for (Purok p : response.body()) {
                        if (p.getName() != null && !p.getName().trim().isEmpty()) {
                            names.add(p.getName().trim());
                        }
                    }
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(
                            requireContext(),
                            android.R.layout.simple_dropdown_item_1line,
                            names
                    );
                    actvPurok.setAdapter(adapter);
                    actvPurok.setOnItemClickListener((parent, itemView, position, id) -> {
                        if (position == 0) {
                            selectedPurok = null;
                        } else if (position > 0 && position < names.size()) {
                            selectedPurok = names.get(position);
                        }
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Purok>> call, @NonNull Throwable t) {
                // Purok is optional for staff/admin accounts
            }
        });
    }

    private void submitCreateUser() {
        if (!AdminGuard.requireAdmin(this)) {
            return;
        }

        String fullName = etFullName.getText() != null ? etFullName.getText().toString().trim() : "";
        String email = etEmail.getText() != null ? etEmail.getText().toString().trim().toLowerCase(Locale.US) : "";
        String username = etUsername.getText() != null ? etUsername.getText().toString().trim() : "";
        String mobile = etMobile.getText() != null ? etMobile.getText().toString().trim() : "";

        boolean valid = true;
        if (fullName.isEmpty()) {
            tilFullName.setError("Full name is required");
            valid = false;
        } else {
            tilFullName.setError(null);
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError("Valid email address is required");
            valid = false;
        } else {
            tilEmail.setError(null);
        }
        if (!valid) {
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("fullName", fullName);
        body.put("email", email);
        body.put("role", selectedRole);
        if (!username.isEmpty()) {
            body.put("username", username);
        }
        if (!mobile.isEmpty()) {
            body.put("mobileNumber", mobile);
        }
        if (selectedPurok != null && !selectedPurok.isEmpty()) {
            body.put("purok", selectedPurok);
        }

        loadingOverlay.show();
        btnSubmit.setEnabled(false);

        createCall = repository.createAdminUser(body);
        createCall.enqueue(new Callback<AdminUserCreateResponse>() {
            @Override
            public void onResponse(
                    @NonNull Call<AdminUserCreateResponse> call,
                    @NonNull Response<AdminUserCreateResponse> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSubmit.setEnabled(true);

                if (response.isSuccessful() && response.body() != null) {
                    showOneTimeCredentialSlip(response.body());
                } else {
                    String err = ApiErrorUtils.parseErrorMessage(response, "Unable to create account.");
                    if (response.code() == 409) {
                        tilEmail.setError(err);
                    } else {
                        Toast.makeText(requireContext(), err, Toast.LENGTH_LONG).show();
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<AdminUserCreateResponse> call, @NonNull Throwable t) {
                if (!isAdded() || call.isCanceled()) return;
                loadingOverlay.hide();
                btnSubmit.setEnabled(true);
                Toast.makeText(requireContext(), "Network error creating account.", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showOneTimeCredentialSlip(@NonNull AdminUserCreateResponse response) {
        Profile user = response.getUser();
        String email = user != null && user.getEmail() != null ? user.getEmail() : "";
        String role = user != null && user.getRole() != null ? user.getRole().toUpperCase(Locale.US) : "STAFF";
        String fullName = user != null && user.getFullName() != null ? user.getFullName() : "Account";
        String tempPassword = response.getTemporaryPassword() != null ? response.getTemporaryPassword() : "";

        cardForm.setVisibility(View.GONE);
        cardCredentialSlip.setVisibility(View.VISIBLE);

        tvSlipTitle.setText(fullName + " (" + role + ")");
        tvSlipEmail.setText(email);
        tvSlipPassword.setText(tempPassword);

        View root = getView();
        if (root != null) {
            root.findViewById(R.id.btnCopySlipEmail).setOnClickListener(v ->
                    copyToClipboard("Login Email", email));
            root.findViewById(R.id.btnCopySlipPassword).setOnClickListener(v ->
                    copyToClipboard("Temporary Password", tempPassword));
            root.findViewById(R.id.btnCopySlipAll).setOnClickListener(v ->
                    copyToClipboard("BDMS Credential Slip",
                            "BDMS Mobile Account Credentials\nName: " + fullName
                                    + "\nRole: " + role
                                    + "\nEmail: " + email
                                    + "\nTemporary Password: " + tempPassword));
        }
    }

    private void copyToClipboard(@NonNull String label, @NonNull String value) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
            Toast.makeText(requireContext(), label + " copied to clipboard.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        if (puroksCall != null) puroksCall.cancel();
        if (createCall != null) createCall.cancel();
        super.onDestroyView();
    }
}
