package com.barangay.bdms.ui.staff;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.IdRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.barangay.bdms.R;
import com.barangay.bdms.network.ApiClient;
import com.barangay.bdms.network.NotificationSocketManager;
import com.barangay.bdms.network.SessionManager;
import com.barangay.bdms.ui.auth.LoginActivity;
import com.barangay.bdms.ui.resident.ResidentMainActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Single host Activity for Staff/Admin navigation (nav_graph_staff).
 * Member 2 wires the 4 Staff operational tabs (Dashboard, Complaints, Emergency, Announcements)
 * plus S1-S7 and S10 destinations.
 * Member 3 owns the dynamic 5th "Admin" tab (for role == "admin" only) and S8/S9/S11-S14.
 */
public class StaffMainActivity extends AppCompatActivity {

    public static final String EXTRA_START_DESTINATION = "extra_start_destination";

    private static final Set<Integer> TOP_LEVEL_DESTINATIONS = new HashSet<>(Arrays.asList(
            R.id.staffDashboardFragment,
            R.id.staffComplaintQueueFragment,
            R.id.emergencyResponseDashboardFragment,
            R.id.announcementComposerFragment
            // === MEMBER 3 EXTENSION POINT: Add R.id.adminHubFragment here for admin accounts ===
    ));

    private NavController navController;
    private BottomNavigationView bottomNav;
    private boolean redirectingToLogin = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.initToken(this);

        SessionManager session = SessionManager.getInstance(this);
        if (!session.isLoggedIn()) {
            redirectToLogin();
            return;
        }
        if (!session.isStaffOrAdmin()) {
            startActivity(new Intent(this, ResidentMainActivity.class));
            finish();
            return;
        }

        ApiClient.setSessionExpiredListener(reason -> {
            if (!isFinishing() && !isDestroyed() && !redirectingToLogin) {
                redirectingToLogin = true;
                Toast.makeText(StaffMainActivity.this, reason, Toast.LENGTH_LONG).show();
                NotificationSocketManager.getInstance().disconnect();
                redirectToLogin();
            }
        });

        setContentView(R.layout.activity_staff_main);

        bottomNav = findViewById(R.id.staffBottomNav);

        // === MEMBER 3 EXTENSION POINT ===
        // Staff accounts MUST have exactly 4 tabs (Dashboard, Complaints, Emergency, Announcements).
        // Member 3 dynamically adds the 5th "Admin" menu item here ONLY when session.isAdmin() is true.

        NavHostFragment navHost = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.staffNavHost);
        if (navHost == null) {
            return;
        }
        navController = navHost.getNavController();

        bottomNav.setOnItemSelectedListener(item -> navigateTopLevel(item.getItemId(), null));
        bottomNav.setOnItemReselectedListener(item -> {
            // Avoid stacking duplicate destinations when reselecting the current tab
        });

        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            int id = destination.getId();
            boolean isTopLevel = TOP_LEVEL_DESTINATIONS.contains(id);
            bottomNav.setVisibility(isTopLevel ? View.VISIBLE : View.GONE);
            if (isTopLevel && bottomNav.getMenu().findItem(id) != null
                    && bottomNav.getSelectedItemId() != id) {
                bottomNav.getMenu().findItem(id).setChecked(true);
            }
        });

        if (savedInstanceState == null && getIntent() != null) {
            int startDest = getIntent().getIntExtra(EXTRA_START_DESTINATION, 0);
            if (startDest != 0 && startDest != R.id.staffDashboardFragment) {
                if (TOP_LEVEL_DESTINATIONS.contains(startDest)) {
                    navigateTopLevel(startDest, null);
                } else {
                    try {
                        navController.navigate(startDest);
                    } catch (IllegalArgumentException | IllegalStateException ignored) {
                    }
                }
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (SessionManager.getInstance(this).isLoggedIn()) {
            NotificationSocketManager.getInstance().connect(this);
        } else if (!redirectingToLogin) {
            redirectingToLogin = true;
            redirectToLogin();
        }
    }

    @Override
    protected void onDestroy() {
        ApiClient.setSessionExpiredListener(null);
        super.onDestroy();
    }

    public void selectBottomTab(@IdRes int destinationId, @Nullable Bundle args) {
        navigateTopLevel(destinationId, args);
    }

    public void openWalkInFlow() {
        if (navController == null) return;
        try {
            navController.navigate(R.id.walkInSearchFragment);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
    }

    public void openDocumentRequestQueue(@Nullable String initialStatus) {
        if (navController == null) return;
        Bundle args = new Bundle();
        if (initialStatus != null) {
            args.putString(StaffRequestQueueFragment.ARG_INITIAL_STATUS, initialStatus);
        }
        try {
            navController.navigate(R.id.staffRequestQueueFragment, args);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
    }

    private boolean navigateTopLevel(@IdRes int destinationId, @Nullable Bundle args) {
        if (navController == null) return false;
        NavDestination current = navController.getCurrentDestination();
        if (current != null && current.getId() == destinationId) {
            return true;
        }
        NavOptions options = new NavOptions.Builder()
                .setLaunchSingleTop(true)
                .setRestoreState(true)
                .setPopUpTo(navController.getGraph().getStartDestinationId(), false, true)
                .build();
        try {
            navController.navigate(destinationId, args, options);
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }

    public void performLogout() {
        NotificationSocketManager.getInstance().disconnect();
        ApiClient.clearToken(this);
        redirectToLogin();
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
