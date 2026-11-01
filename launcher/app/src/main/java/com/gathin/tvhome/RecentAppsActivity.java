package com.gathin.tvhome;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Recent apps: the TV apps that were in front lately, newest first, as big cards over a dimmed screen,
 * with the free memory on top. OK opens one. There is no "close": on this TV's firmware the system ignores
 * killBackgroundProcesses from an ordinary app ("Invalid packageName"), so a close button freed nothing.
 *
 * The list comes from usage statistics, which an ordinary app may read only after
 * {@code appops set com.gathin.tvhome GET_USAGE_STATS allow}; without it the screen says so. Nothing
 * runs in the background and there are no screenshots of the apps, only their banner.
 */
public final class RecentAppsActivity extends Activity {

    private static final int MAX_CARDS = 8;
    private static final long LOOKBACK_MS = 3L * 24 * 60 * 60 * 1000;

    /** True while the cards are on screen, so a Back held to close them does not open them again. */
    static boolean visible;

    private float density;
    private LinearLayout cards;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_recent_apps);
        density = getResources().getDisplayMetrics().density;
        cards = findViewById(R.id.cards);
        findViewById(R.id.scrim).setOnClickListener(v -> finish());
        MemoryMeter.show(this);

        if (!hasUsageAccess()) {
            message(R.string.recent_no_access);
            return;
        }
        List<String> recent = recentPackages();
        PackageManager pm = getPackageManager();
        for (String pkg : recent) addCard(pm, pkg);
        if (cards.getChildCount() == 0) {
            message(R.string.recent_empty);
            return;
        }
        // The newest is the app that was in front before this screen, so start on the one before it.
        cards.getChildAt(Math.min(1, cards.getChildCount() - 1)).requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
    }

    /** Anything else taking the screen closes it. */
    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        finish();
        overridePendingTransition(0, 0);
    }

    private boolean hasUsageAccess() {
        AppOpsManager ops = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    /** Packages with a TV launch entry, by the last time one of their screens came to the front. */
    private List<String> recentPackages() {
        UsageStatsManager usage = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        long now = System.currentTimeMillis();
        UsageEvents events = usage.queryEvents(now - LOOKBACK_MS, now);
        UsageEvents.Event event = new UsageEvents.Event();
        final Map<String, Long> last = new HashMap<>();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            if (event.getEventType() != UsageEvents.Event.MOVE_TO_FOREGROUND) continue;
            last.put(event.getPackageName(), event.getTimeStamp());
        }
        List<String> hidden = Config.load(this).hiddenApps;
        PackageManager pm = getPackageManager();
        List<String> out = new ArrayList<>();
        for (String pkg : last.keySet()) {
            if (pkg.equals(getPackageName()) || hidden.contains(pkg)) continue;
            if (pm.getLeanbackLaunchIntentForPackage(pkg) == null) continue;
            out.add(pkg);
        }
        Collections.sort(out, (a, b) -> Long.compare(last.get(b), last.get(a)));
        return out.size() > MAX_CARDS ? out.subList(0, MAX_CARDS) : out;
    }

    private void addCard(PackageManager pm, String pkg) {
        Intent launch = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (launch == null || launch.getComponent() == null) return;
        CharSequence label;
        Drawable banner;
        try {
            ComponentName component = launch.getComponent();
            ActivityInfo info = pm.getActivityInfo(component, 0);
            label = info.loadLabel(pm);
            banner = info.loadBanner(pm);
            if (banner == null) banner = info.loadIcon(pm);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackgroundResource(R.drawable.card_bg);
        card.setFocusable(true);
        card.setClickable(true);
        card.setTag(pkg);

        ImageView image = new ImageView(this);
        image.setImageDrawable(banner);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(image, new LinearLayout.LayoutParams(dp(224), dp(126)));

        TextView name = new TextView(this);
        name.setText(label);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        name.setTextSize(15);
        name.setTextColor(0xFFFFFFFF);
        name.setTypeface(getResources().getFont(R.font.outfit_medium));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(dp(224),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(10);
        card.addView(name, nameParams);

        card.setOnClickListener(v -> {
            RemoteKeys.launch(this, pkg);
            finish();
        });
        card.setOnFocusChangeListener((v, focused) ->
                v.animate().scaleX(focused ? 1.07f : 1f).scaleY(focused ? 1.07f : 1f).setDuration(120).start());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (cards.getChildCount() > 0) p.setMarginStart(dp(18));
        cards.addView(card, p);
    }

    private void message(int text) {
        cards.removeAllViews();
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(18);
        view.setTextColor(0xB3FFFFFF);
        view.setTypeface(getResources().getFont(R.font.outfit_regular));
        view.setPadding(dp(8), dp(40), 0, dp(40));
        cards.addView(view);
        findViewById(R.id.hint).setVisibility(View.GONE);
    }

    private int dp(int value) {
        return (int) (value * density);
    }
}
