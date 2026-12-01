package com.barangay.bdms.ui.staff;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.barangay.bdms.R;

/**
 * Compatibility helper for legacy Member 2 Staff Activities and Fragment hosts.
 * Enforces role-based gating so non-admin staff never see an Admin/More tab,
 * and hides inline mockup bottom bars when hosted inside StaffMainActivity.
 */
public class StaffNavHelper {

    public static void hideLegacyBottomBar(View root) {
        if (root == null) return;
        View navDashboard = root.findViewById(R.id.navDashboard);
        if (navDashboard != null && navDashboard.getParent() instanceof View) {
            ((View) navDashboard.getParent()).setVisibility(View.GONE);
            return;
        }
        if (root instanceof CoordinatorLayout) {
            CoordinatorLayout coord = (CoordinatorLayout) root;
            for (int i = coord.getChildCount() - 1; i >= 0; i--) {
                View child = coord.getChildAt(i);
                if (child instanceof LinearLayout
                        && child.getLayoutParams() instanceof CoordinatorLayout.LayoutParams) {
                    CoordinatorLayout.LayoutParams lp = (CoordinatorLayout.LayoutParams) child.getLayoutParams();
                    if ((lp.gravity & Gravity.BOTTOM) == Gravity.BOTTOM) {
                        child.setVisibility(View.GONE);
                    }
                }
            }
        }
    }

    public static void setupBottomNav(Activity activity) {
        boolean isAdmin = AdminGuard.isAdmin(activity);
        activity.getWindow().getDecorView().post(() ->
                setupNavViews(activity, activity.getWindow().getDecorView().getRootView(), isAdmin));
    }

    private static void setupNavViews(Activity activity, View view, boolean isAdmin) {
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup && isBottomNavItem((ViewGroup) child)) {
                    String label = getNavItemLabel((ViewGroup) child);
                    if (label != null) {
                        if ((label.contains("More") || label.contains("Admin")) && !isAdmin) {
                            child.setVisibility(View.GONE);
                            continue;
                        }
                        child.setClickable(true);
                        child.setFocusable(true);
                        child.setOnClickListener(v -> {
                            if (label.contains("Dashboard")) {
                                if (!(activity instanceof StaffMainActivity)) {
                                    activity.startActivity(new Intent(activity, StaffMainActivity.class));
                                    activity.finish();
                                }
                            } else if (label.contains("Complaint")) {
                                if (!(activity instanceof StaffComplaintQueueActivity)) {
                                    activity.startActivity(new Intent(activity, StaffComplaintQueueActivity.class));
                                    activity.finish();
                                }
                            } else if (label.contains("Emergency")) {
                                if (!(activity instanceof StaffEmergencyDashboardActivity)) {
                                    activity.startActivity(new Intent(activity, StaffEmergencyDashboardActivity.class));
                                    activity.finish();
                                }
                            } else if (label.contains("Broadcast")) {
                                if (!(activity instanceof StaffAnnouncementActivity)) {
                                    activity.startActivity(new Intent(activity, StaffAnnouncementActivity.class));
                                    activity.finish();
                                }
                            } else if ((label.contains("More") || label.contains("Admin")) && isAdmin) {
                                Intent intent = new Intent(activity, StaffMainActivity.class);
                                intent.putExtra(StaffMainActivity.EXTRA_OPEN_ADMIN_TAB, true);
                                activity.startActivity(intent);
                                activity.finish();
                            }
                        });
                    }
                } else {
                    setupNavViews(activity, child, isAdmin);
                }
            }
        }
    }

    private static boolean isBottomNavItem(ViewGroup group) {
        boolean hasImg = false;
        boolean hasTv = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ImageView) hasImg = true;
            if (child instanceof TextView) {
                String text = ((TextView) child).getText().toString();
                if (text.contains("Dashboard") || text.contains("Complaint") || text.contains("Emergency")
                        || text.contains("Broadcast") || text.contains("More") || text.contains("Admin")
                        || text.contains("Blotter")) {
                    hasTv = true;
                }
            }
        }
        return hasImg && hasTv;
    }

    private static String getNavItemLabel(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TextView) {
                String text = ((TextView) child).getText().toString();
                if (text.contains("Dashboard") || text.contains("Complaint") || text.contains("Emergency")
                        || text.contains("Broadcast") || text.contains("More") || text.contains("Admin")
                        || text.contains("Blotter")) {
                    return text;
                }
            }
        }
        return null;
    }
}
