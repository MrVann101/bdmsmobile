package com.barangay.bdms.ui.staff;

import android.app.DatePickerDialog;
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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Profile;
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.model.WalkInRegistrationResponse;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NavUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * S10 Step 2 — Walk-In Resident Registration (Staff/Admin).
 * Loads Puroks live from GET /api/puroks, registers via POST /api/residents/walk-in (no OTP),
 * and displays the server-generated temporary password ONCE on the Credential Slip (never persisted).
 */
public class WalkInRegisterFragment extends Fragment {

    private static final String[] SEX_OPTIONS = {"Male", "Female"};
    private static final String[] CIVIL_STATUS_OPTIONS = {"Single", "Married", "Widowed", "Separated", "Annulled"};
    private static final String[] CITIZENSHIP_OPTIONS = {"Filipino", "Dual Citizen", "Foreign National"};
    private static final String[] RESIDENCY_TYPES = {"Owner", "Renter", "Living with Relatives", "Government Housing", "Others"};
    private static final String[] SECTOR_OPTIONS = {"Youth", "Senior Citizen", "PWD", "Solo Parent", "Student", "Indigent"};

    private BdmsRepository repository;
    private LoadingOverlay loadingOverlay;

    private LinearLayout layoutForm;
    private MaterialCardView cardCredentialSlip;
    private TextView tvSlipResidentName, tvSlipEmail, tvSlipTempPassword;
    private MaterialButton btnCopyCredentials, btnProceedToRequest, btnSubmitRegister;

    private TextInputLayout tilFullName, tilEmail, tilPurok;
    private TextInputEditText etFullName, etEmail, etUsername, etMobile, etAddress;
    private TextInputEditText etBirthdate, etBirthplace, etResidencyPeriod;
    private AutoCompleteTextView actvPurok, actvSex, actvCivilStatus, actvCitizenship, actvResidencyType;
    private ChipGroup chipGroupSector;

    // Held strictly in transient memory for the one-time Credential Slip; never persisted
    @Nullable
    private Profile registeredResident;
    @Nullable
    private String oneTimeTempPassword;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_walkin_register, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        ImageButton btnBack = view.findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> NavUtils.safeNavigateUp(this));

        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        layoutForm = view.findViewById(R.id.layoutWalkInRegisterForm);
        cardCredentialSlip = view.findViewById(R.id.cardCredentialSlip);
        tvSlipResidentName = view.findViewById(R.id.tvSlipResidentName);
        tvSlipEmail = view.findViewById(R.id.tvSlipEmail);
        tvSlipTempPassword = view.findViewById(R.id.tvSlipTempPassword);
        btnCopyCredentials = view.findViewById(R.id.btnCopyCredentials);
        btnProceedToRequest = view.findViewById(R.id.btnProceedToWalkInRequest);
        btnSubmitRegister = view.findViewById(R.id.btnSubmitWalkInRegister);

        tilFullName = view.findViewById(R.id.tilWalkInFullName);
        tilEmail = view.findViewById(R.id.tilWalkInEmail);
        tilPurok = view.findViewById(R.id.tilWalkInPurok);

        etFullName = view.findViewById(R.id.etWalkInFullName);
        etEmail = view.findViewById(R.id.etWalkInEmail);
        etUsername = view.findViewById(R.id.etWalkInUsername);
        etMobile = view.findViewById(R.id.etWalkInMobile);
        etAddress = view.findViewById(R.id.etWalkInAddress);
        etBirthdate = view.findViewById(R.id.etWalkInBirthdate);
        etBirthplace = view.findViewById(R.id.etWalkInBirthplace);
        etResidencyPeriod = view.findViewById(R.id.etWalkInResidencyPeriod);

        actvPurok = view.findViewById(R.id.actvWalkInPurok);
        actvSex = view.findViewById(R.id.actvWalkInSex);
        actvCivilStatus = view.findViewById(R.id.actvWalkInCivilStatus);
        actvCitizenship = view.findViewById(R.id.actvWalkInCitizenship);
        actvResidencyType = view.findViewById(R.id.actvWalkInResidencyType);
        chipGroupSector = view.findViewById(R.id.chipGroupWalkInSector);

        setupDropdown(actvSex, SEX_OPTIONS);
        setupDropdown(actvCivilStatus, CIVIL_STATUS_OPTIONS);
        setupDropdown(actvCitizenship, CITIZENSHIP_OPTIONS);
        setupDropdown(actvResidencyType, RESIDENCY_TYPES);
        actvCitizenship.setText("Filipino", false);

        for (String sector : SECTOR_OPTIONS) {
            Chip chip = new Chip(requireContext());
            chip.setText(sector);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chipGroupSector.addView(chip);
        }

        etBirthdate.setOnClickListener(v -> showBirthdatePicker());
        btnSubmitRegister.setOnClickListener(v -> submitWalkInRegistration());
        btnCopyCredentials.setOnClickListener(v -> copyCredentialSlip());
        btnProceedToRequest.setOnClickListener(v -> proceedToWalkInRequest());

        loadPuroksLive();
    }

    private void setupDropdown(@NonNull AutoCompleteTextView target, @NonNull String[] options) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                options
        );
        target.setAdapter(adapter);
    }

    private void loadPuroksLive() {
        repository.getPuroks().enqueue(new Callback<List<Purok>>() {
            @Override
            public void onResponse(@NonNull Call<List<Purok>> call, @NonNull Response<List<Purok>> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    List<String> names = new ArrayList<>();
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
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load Purok list."),
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Purok>> call, @NonNull Throwable t) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), "Network error loading Puroks.", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void showBirthdatePicker() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.YEAR, -20);
        DatePickerDialog dialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) ->
                        etBirthdate.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)),
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void submitWalkInRegistration() {
        tilFullName.setError(null);
        tilEmail.setError(null);
        tilPurok.setError(null);

        String fullName = textOf(etFullName);
        String email = textOf(etEmail).toLowerCase(Locale.US);
        String purok = actvPurok.getText() != null ? actvPurok.getText().toString().trim() : "";

        if (fullName.isEmpty()) {
            tilFullName.setError("Full name is required");
            return;
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError("Valid email address is required");
            return;
        }
        if (purok.isEmpty()) {
            tilPurok.setError("Select a Purok");
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("fullName", fullName);
        body.put("email", email);
        body.put("purok", purok);
        putIfNotEmpty(body, "username", textOf(etUsername));
        putIfNotEmpty(body, "mobileNumber", textOf(etMobile));
        putIfNotEmpty(body, "address", textOf(etAddress));
        putIfNotEmpty(body, "sex", actvSex.getText() != null ? actvSex.getText().toString().trim() : "");
        putIfNotEmpty(body, "birthdate", textOf(etBirthdate));
        putIfNotEmpty(body, "civilStatus", actvCivilStatus.getText() != null ? actvCivilStatus.getText().toString().trim() : "");
        putIfNotEmpty(body, "citizenship", actvCitizenship.getText() != null ? actvCitizenship.getText().toString().trim() : "");
        putIfNotEmpty(body, "birthplace", textOf(etBirthplace));
        putIfNotEmpty(body, "residencyType", actvResidencyType.getText() != null ? actvResidencyType.getText().toString().trim() : "");
        putIfNotEmpty(body, "residencyPeriod", textOf(etResidencyPeriod));

        List<String> sectors = new ArrayList<>();
        for (int i = 0; i < chipGroupSector.getChildCount(); i++) {
            View child = chipGroupSector.getChildAt(i);
            if (child instanceof Chip && ((Chip) child).isChecked()) {
                sectors.add(((Chip) child).getText().toString());
            }
        }
        if (!sectors.isEmpty()) {
            body.put("sector", sectors);
        }

        loadingOverlay.show();
        btnSubmitRegister.setEnabled(false);

        repository.registerWalkInResident(body).enqueue(new Callback<WalkInRegistrationResponse>() {
            @Override
            public void onResponse(
                    @NonNull Call<WalkInRegistrationResponse> call,
                    @NonNull Response<WalkInRegistrationResponse> response
            ) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSubmitRegister.setEnabled(true);
                if (response.isSuccessful() && response.body() != null && response.body().getUser() != null) {
                    registeredResident = response.body().getUser();
                    oneTimeTempPassword = response.body().getTemporaryPassword();
                    showOneTimeCredentialSlip();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to register walk-in resident."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<WalkInRegistrationResponse> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnSubmitRegister.setEnabled(true);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showOneTimeCredentialSlip() {
        if (registeredResident == null) return;
        layoutForm.setVisibility(View.GONE);
        cardCredentialSlip.setVisibility(View.VISIBLE);
        tvSlipResidentName.setText("Resident: " + registeredResident.getFullName()
                + " (" + registeredResident.getPurok() + ")");
        tvSlipEmail.setText("Email: " + registeredResident.getEmail());
        tvSlipTempPassword.setText("Temporary Password: "
                + (oneTimeTempPassword != null ? oneTimeTempPassword : "—"));
    }

    private void copyCredentialSlip() {
        if (registeredResident == null || oneTimeTempPassword == null) return;
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            String clipText = "BDMS Mobile Login Credentials\n"
                    + "Email: " + registeredResident.getEmail() + "\n"
                    + "Temporary Password: " + oneTimeTempPassword;
            clipboard.setPrimaryClip(ClipData.newPlainText("BDMS Walk-In Credentials", clipText));
            Toast.makeText(requireContext(), "Credentials copied to clipboard.", Toast.LENGTH_SHORT).show();
        }
    }

    private void proceedToWalkInRequest() {
        if (registeredResident == null || registeredResident.getId() == null) return;
        Bundle args = new Bundle();
        args.putString(WalkInRequestFragment.ARG_RESIDENT_ID, registeredResident.getId().toString());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_NAME, registeredResident.getFullName());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_EMAIL, registeredResident.getEmail());
        args.putString(WalkInRequestFragment.ARG_RESIDENT_PUROK, registeredResident.getPurok());
        // Clear one-time password immediately upon leaving the slip
        oneTimeTempPassword = null;
        NavUtils.safeNavigate(this, R.id.action_walkInRegister_to_request, args);
    }

    @Override
    public void onDestroyView() {
        oneTimeTempPassword = null;
        super.onDestroyView();
    }

    private String textOf(@Nullable TextInputEditText editText) {
        return editText != null && editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void putIfNotEmpty(@NonNull Map<String, Object> map, @NonNull String key, @NonNull String value) {
        if (!value.isEmpty()) {
            map.put(key, value);
        }
    }
}
