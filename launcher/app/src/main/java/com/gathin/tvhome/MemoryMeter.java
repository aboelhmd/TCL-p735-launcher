package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The free-memory line and bar of the Control Center and Recent apps. One read of
 * {@link ActivityManager#getMemoryInfo}, when it is called; nothing runs in the background.
 * The layout needs views with the ids ram, ramUsed and ramFree.
 */
final class MemoryMeter {

    private MemoryMeter() {
    }

    /** "Memory  1.1 GB free of 1.9 GB" and a bar of what is in use. */
    static void show(Activity activity) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        ((ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(info);
        if (info.totalMem <= 0) return;
        double gb = 1024d * 1024d * 1024d;
        ((TextView) activity.findViewById(R.id.ram)).setText(String.format(Locale.US, "%s  %.1f GB free of %.1f GB",
                activity.getString(R.string.quick_ram), info.availMem / gb, info.totalMem / gb));
        float used = Math.max(0f, Math.min(1f, 1f - (float) info.availMem / info.totalMem));
        setWeight(activity.findViewById(R.id.ramUsed), used);
        setWeight(activity.findViewById(R.id.ramFree), 1f - used);
    }

    private static void setWeight(View view, float weight) {
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) view.getLayoutParams();
        p.weight = weight;
        view.setLayoutParams(p);
    }
}
