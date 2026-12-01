package com.barangay.bdms.ui.staff;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.barangay.bdms.R;

/**
 * Legacy compatibility redirector to StaffMainActivity (S5 EmergencyResponseDashboardFragment).
 */
public class StaffEmergencyDashboardActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = new Intent(this, StaffMainActivity.class);
        intent.putExtra(StaffMainActivity.EXTRA_START_DESTINATION, R.id.emergencyResponseDashboardFragment);
        startActivity(intent);
        finish();
    }
}
