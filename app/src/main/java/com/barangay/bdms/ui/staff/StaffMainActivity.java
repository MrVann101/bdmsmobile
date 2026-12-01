package com.barangay.bdms.ui.staff;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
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
 * Single host Activity for Staff and Admin roles (nav_graph_staff).
 * Builds BottomNavigationView programmatically from SessionManager.getRole():
 *  - staff: 4 tabs ONLY (Dashboard, Complaints, Emergency, Announcements) — Admin tab omitted completely.
 *  - admin: same 4 tabs PLUS 5th "Admin" tab opening AdminHubFragment (S13).
 */
public class StaffMainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_ADMIN_TAB = "extra_open_admin_tab";
    public static final String EXTRA_START_DESTINATION = "extra_start_destination";

    private static final Set<Integer> STAFF_TOP_LEVEL_DESTINATIONS = new HashSet<>(Arrays.asList(
            R.id.staffDashboardFragment,
            R.id.staffComplaintQueueFragment,
            R.id.emergencyResponseDashboardFragment,
            R.id.announcementComposerFragment
    ));

    private static final Set<Integer> ADMIN_ONLY_DESTINATIONS = new HashSet<>(Arrays.asList(
            R.id.adminHubFragment,
            R.id.userManagementFragment,
            R.id.userCreateFragment,
            R.id.auditLogFragment,
            R.id.certificateTemplateFragment,
            R.id.notificationCenterFragment,
            R.id.purokManagementFragment
    ));

    private NavController navController;
    private BottomNavigationView bottomNav;
    private boolean isAdminSession = false;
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
        if (session.isResident()) {
            startActivity(new Intent(this, ResidentMainActivity.class));
            finish();
            return;
        }
        if (!session.isStaffOrAdmin()) {
            ApiClient.clearToken(this);
            redirectToLogin();
            return;
        }

        isAdminSession = AdminGuard.isAdminRole(session.getRole());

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
        NavHostFragment navHost = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.staffNavHost);
        if (navHost == null) {
            return;
        }
        navController = navHost.getNavController();

        buildRoleBasedBottomMenu(bottomNav, isAdminSession);

        bottomNav.setOnItemSelectedListener(item -> navigateTopLevel(item.getItemId(), null));
        bottomNav.setOnItemReselectedListener(item -> {
            // Avoid stacking duplicate destinations when reselecting the current tab
        });

        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            int id = destination.getId();

            // Defense-in-depth at the host level as well as inside every Admin Fragment
            if (ADMIN_ONLY_DESTINATIONS.contains(id) && !AdminGuard.isAdmin(this)) {
                Toast.makeText(this, "Not authorized", Toast.LENGTH_SHORT).show();
                navigateTopLevel(R.id.staffDashboardFragment, null);
                return;
            }

            boolean isTopLevel = STAFF_TOP_LEVEL_DESTINATIONS.contains(id)
                    || (isAdminSession && id == R.id.adminHubFragment);
            bottomNav.setVisibility(isTopLevel ? View.VISIBLE : View.GONE);

            if (isTopLevel) {
                MenuItem menuItem = bottomNav.getMenu().findItem(id);
                if (menuItem != null && !menuItem.isChecked()) {
                    menuItem.setChecked(true);
                }
            }
        });

        if (savedInstanceState == null && getIntent() != null) {
            if (isAdminSession && getIntent().getBooleanExtra(EXTRA_OPEN_ADMIN_TAB, false)) {
                navigateTopLevel(R.id.adminHubFragment, null);
            } else {
                int startDest = getIntent().getIntExtra(EXTRA_START_DESTINATION, 0);
                if (startDest != 0 && startDest != R.id.staffDashboardFragment) {
                    if (STAFF_TOP_LEVEL_DESTINATIONS.contains(startDest)
                            || (isAdminSession && startDest == R.id.adminHubFragment)) {
                        navigateTopLevel(startDest, null);
                    } else if (!ADMIN_ONLY_DESTINATIONS.contains(startDest) || isAdminSession) {
                        try {
                            navController.navigate(startDest);
                        } catch (IllegalArgumentException | IllegalStateException ignored) {
                        }
                    }
                }
            }
        }
    }

    /**
     * Populates BottomNavigationView with 4 tabs for staff and 5 tabs for admin.
     * The Admin tab is never added to a staff account's menu (never inflate-and-hide).
     */
    private void buildRoleBasedBottomMenu(BottomNavigationView navView, boolean isAdmin) {
        Menu menu = navView.getMenu();
        menu.clear();

        menu.add(Menu.NONE, R.id.staffDashboardFragment, 0, "Dashboard")
                .setIcon(R.drawable.ic_nav_dashboard);
        menu.add(Menu.NONE, R.id.staffComplaintQueueFragment, 1, "Complaints")
                .setIcon(R.drawable.ic_nav_complaints);
        menu.add(Menu.NONE, R.id.emergencyResponseDashboardFragment, 2, "Emergency")
                .setIcon(R.drawable.ic_nav_emergency);
        menu.add(Menu.NONE, R.id.announcementComposerFragment, 3, "Announcements")
                .setIcon(R.drawable.ic_nav_announcements);

        if (isAdmin) {
            menu.add(Menu.NONE, R.id.adminHubFragment, 4, "Admin")
                    .setIcon(R.drawable.ic_nav_admin);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        SessionManager session = SessionManager.getInstance(this);
        if (session.isLoggedIn()) {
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

    public boolean navigateTopLevel(int destinationId, @Nullable Bundle args) {
        if (navController == null) return false;
        if (ADMIN_ONLY_DESTINATIONS.contains(destinationId) && !AdminGuard.isAdmin(this)) {
            Toast.makeText(this, "Not authorized", Toast.LENGTH_SHORT).show();
            return false;
        }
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
