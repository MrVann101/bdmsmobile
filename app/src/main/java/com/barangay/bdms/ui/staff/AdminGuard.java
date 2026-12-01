package com.barangay.bdms.ui.staff;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.barangay.bdms.R;
import com.barangay.bdms.network.SessionManager;

/**
 * Second line of defense for Admin-only destinations (S8, S9, S11, S12, S13, S14).
 * Always enforces role == "admin" on the client in addition to the server's 403 check
 * and the omitted Admin tab for staff accounts.
 */
public final class AdminGuard {

    private AdminGuard() {
    }

    public static boolean isAdminRole(@Nullable String role) {
        return role != null && "admin".equalsIgnoreCase(role.trim());
    }

    public static boolean isAdmin(@NonNull Context context) {
        SessionManager session = SessionManager.getInstance(context);
        return session.isLoggedIn() && isAdminRole(session.getRole());
    }

    /**
     * Verifies the currently authenticated user is an admin.
     * If not, displays "Not authorized", pops the back stack immediately, and returns false.
     */
    public static boolean requireAdmin(@NonNull Fragment fragment) {
        Context context = fragment.getContext();
        if (context == null) {
            return false;
        }
        if (isAdmin(context)) {
            return true;
        }
        Toast.makeText(context, "Not authorized", Toast.LENGTH_SHORT).show();
        try {
            NavController navController = NavHostFragment.findNavController(fragment);
            if (!navController.popBackStack()) {
                NavOptions options = new NavOptions.Builder()
                        .setLaunchSingleTop(true)
                        .setPopUpTo(navController.getGraph().getStartDestinationId(), true)
                        .build();
                navController.navigate(R.id.staffDashboardFragment, null, options);
            }
        } catch (IllegalStateException ignored) {
            if (fragment.getActivity() != null) {
                fragment.getActivity().finish();
            }
        }
        return false;
    }
}
