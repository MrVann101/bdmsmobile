package com.barangay.bdms.ui.staff;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.barangay.bdms.R;
import com.google.android.material.button.MaterialButton;

// === MEMBER 2: Staff Dashboard (S1) host Fragment — expand with live S1 dashboard & S2/S10 navigation ===
public class StaffDashboardFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.screen_staff_s1_staff_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        StaffNavHelper.hideLegacyBottomBar(view);

        MaterialButton btnWalkIn = view.findViewById(R.id.btnWalkIn);
        if (btnWalkIn != null) {
            btnWalkIn.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), WalkInSearchActivity.class)));
        }
    }
}
