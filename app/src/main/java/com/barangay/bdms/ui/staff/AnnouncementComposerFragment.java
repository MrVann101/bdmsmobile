package com.barangay.bdms.ui.staff;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.barangay.bdms.R;
import com.barangay.bdms.model.Announcement;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.repository.BdmsRepository;
import com.barangay.bdms.ui.common.ApiErrorUtils;
import com.barangay.bdms.ui.common.LoadingOverlay;
import com.barangay.bdms.ui.common.NotificationBellView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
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
 * S4 — Announcement Composer (Staff/Admin).
 * Loads Purok multi-select chips live from GET /api/puroks and publishes via POST /api/announcements.
 */
public class AnnouncementComposerFragment extends Fragment {

    private static final String[] CATEGORIES = {"general", "event", "emergency"};

    private BdmsRepository repository;
    private LoadingOverlay loadingOverlay;
    private NotificationBellView notificationBell;

    private TextInputLayout tilTitle, tilBody;
    private TextInputEditText etTitle, etBody, etExpiry;
    private AutoCompleteTextView actvCategory;
    private MaterialButton btnClearExpiry, btnPublish;
    private SwitchMaterial switchBarangayWide;
    private ChipGroup chipGroupPuroks;

    @Nullable
    private String selectedExpiresAtIso = null;
    private boolean updatingSwitch = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.screen_staff_s4_announcement_new, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new BdmsRepository(requireContext());

        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        notificationBell = view.findViewById(R.id.notificationBell);
        tilTitle = view.findViewById(R.id.tilAnnouncementTitle);
        tilBody = view.findViewById(R.id.tilAnnouncementBody);
        etTitle = view.findViewById(R.id.etAnnouncementTitle);
        etBody = view.findViewById(R.id.etAnnouncementBody);
        etExpiry = view.findViewById(R.id.etAnnouncementExpiry);
        actvCategory = view.findViewById(R.id.actvAnnouncementCategory);
        btnClearExpiry = view.findViewById(R.id.btnClearExpiry);
        btnPublish = view.findViewById(R.id.btnPublishAnnouncement);
        switchBarangayWide = view.findViewById(R.id.switchBarangayWide);
        chipGroupPuroks = view.findViewById(R.id.chipGroupAnnouncementPuroks);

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

        ArrayAdapter<String> catAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                CATEGORIES
        );
        actvCategory.setAdapter(catAdapter);
        actvCategory.setText("general", false);

        etExpiry.setOnClickListener(v -> showExpiryDatePicker());
        btnClearExpiry.setOnClickListener(v -> {
            selectedExpiresAtIso = null;
            etExpiry.setText("");
            btnClearExpiry.setVisibility(View.GONE);
        });

        switchBarangayWide.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingSwitch) return;
            if (isChecked) {
                chipGroupPuroks.clearCheck();
            }
        });

        btnPublish.setOnClickListener(v -> submitAnnouncement());

        loadPuroksLive();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshUnreadBadge();
    }

    private void loadPuroksLive() {
        repository.getPuroks().enqueue(new Callback<List<Purok>>() {
            @Override
            public void onResponse(@NonNull Call<List<Purok>> call, @NonNull Response<List<Purok>> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    populatePurokChips(response.body());
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to load Puroks."),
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

    private void populatePurokChips(@NonNull List<Purok> puroks) {
        chipGroupPuroks.removeAllViews();
        for (Purok p : puroks) {
            if (p.getName() == null || p.getName().trim().isEmpty()) continue;
            Chip chip = new Chip(requireContext());
            chip.setText(p.getName().trim());
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked && switchBarangayWide.isChecked()) {
                    updatingSwitch = true;
                    switchBarangayWide.setChecked(false);
                    updatingSwitch = false;
                } else if (!isChecked && getSelectedPuroks().isEmpty()) {
                    updatingSwitch = true;
                    switchBarangayWide.setChecked(true);
                    updatingSwitch = false;
                }
            });
            chipGroupPuroks.addView(chip);
        }
    }

    @NonNull
    private List<String> getSelectedPuroks() {
        List<String> selected = new ArrayList<>();
        for (int i = 0; i < chipGroupPuroks.getChildCount(); i++) {
            View child = chipGroupPuroks.getChildAt(i);
            if (child instanceof Chip && ((Chip) child).isChecked()) {
                selected.add(((Chip) child).getText().toString());
            }
        }
        return selected;
    }

    private void showExpiryDatePicker() {
        Calendar cal = Calendar.getInstance();
        DatePickerDialog dialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    String display = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
                    etExpiry.setText(display);
                    selectedExpiresAtIso = display + "T23:59:59Z";
                    btnClearExpiry.setVisibility(View.VISIBLE);
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        dialog.getDatePicker().setMinDate(System.currentTimeMillis());
        dialog.show();
    }

    private void submitAnnouncement() {
        tilTitle.setError(null);
        tilBody.setError(null);

        String title = etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
        String bodyText = etBody.getText() != null ? etBody.getText().toString().trim() : "";
        String category = actvCategory.getText() != null && !actvCategory.getText().toString().trim().isEmpty()
                ? actvCategory.getText().toString().trim().toLowerCase(Locale.US)
                : "general";

        if (title.isEmpty()) {
            tilTitle.setError("Title is required");
            return;
        }
        if (bodyText.isEmpty()) {
            tilBody.setError("Announcement body is required");
            return;
        }

        List<String> selectedPuroks = switchBarangayWide.isChecked()
                ? new ArrayList<>()
                : getSelectedPuroks();

        Map<String, Object> payload = new HashMap<>();
        payload.put("title", title);
        payload.put("body", bodyText);
        payload.put("category", category);
        if (!selectedPuroks.isEmpty()) {
            payload.put("targetPurok", selectedPuroks);
        }
        if (selectedExpiresAtIso != null) {
            payload.put("expiresAt", selectedExpiresAtIso);
        }

        loadingOverlay.show();
        btnPublish.setEnabled(false);

        repository.createAnnouncement(payload).enqueue(new Callback<Announcement>() {
            @Override
            public void onResponse(@NonNull Call<Announcement> call, @NonNull Response<Announcement> response) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnPublish.setEnabled(true);
                if (response.isSuccessful()) {
                    String scope = selectedPuroks.isEmpty() ? "all active residents" : TextUtils.join(", ", selectedPuroks);
                    Toast.makeText(requireContext(),
                            "Announcement published and queued for " + scope + ".",
                            Toast.LENGTH_LONG).show();
                    resetForm();
                } else {
                    Toast.makeText(requireContext(),
                            ApiErrorUtils.parseErrorMessage(response, "Unable to publish announcement."),
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Announcement> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                loadingOverlay.hide();
                btnPublish.setEnabled(true);
                Toast.makeText(requireContext(), "Network error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void resetForm() {
        etTitle.setText("");
        etBody.setText("");
        actvCategory.setText("general", false);
        selectedExpiresAtIso = null;
        etExpiry.setText("");
        btnClearExpiry.setVisibility(View.GONE);
        chipGroupPuroks.clearCheck();
        updatingSwitch = true;
        switchBarangayWide.setChecked(true);
        updatingSwitch = false;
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
}
