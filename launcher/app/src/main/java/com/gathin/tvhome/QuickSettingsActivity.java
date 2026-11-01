package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The Control Center the remote's Settings button opens when {@code settings_key_panel} is on
 * (HomeKeyService): a grid of glass tiles at the top right, over Home or whatever app is playing, with
 * the TV's free memory on top. Translucent and in a task of its own, so the app behind keeps running
 * and Back returns to it. Pressing Settings again closes it.
 *
 * Nothing here opens TCL's Options bar or its Picture and Sound pages: those turn Game Master off when
 * they open away from the console.
 */
public final class QuickSettingsActivity extends Activity {

    private float density;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_quick_settings);
        density = getResources().getDisplayMetrics().density;
        findViewById(R.id.scrim).setOnClickListener(v -> finish());
        MemoryMeter.show(this);

        LinearLayout grid = findViewById(R.id.grid);
        // Sleep on the left, as tall as Network and Bluetooth together.
        LinearLayout top = row(grid, 0);
        View sleep = tile(R.drawable.ic_power, R.string.quick_sleep, true, v -> {
            if (HomeKeyService.sleep()) finish();
            else toast();
        });
        top.addView(sleep, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rightParams.setMarginStart(dp(8));
        top.addView(right, rightParams);
        View network = tile(R.drawable.ic_wifi, R.string.quick_network, false,
                v -> start(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        View bluetooth = tile(R.drawable.ic_bluetooth, R.string.quick_bluetooth, false, v -> openBluetooth());
        right.addView(network, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        below.topMargin = dp(8);
        right.addView(bluetooth, below);

        LinearLayout middle = row(grid, 8);
        View inputs = tile(R.drawable.ic_input, R.string.quick_inputs, false,
                v -> start(new Intent("com.android.tv.action.VIEW_INPUTS")));
        View settings = tile(R.drawable.ic_settings, R.string.quick_settings, false,
                v -> start(new Intent(Settings.ACTION_SETTINGS)));
        middle.addView(inputs, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        settingsParams.setMarginStart(dp(8));
        middle.addView(settings, settingsParams);

        LinearLayout small = row(grid, 8);
        small.setGravity(Gravity.CENTER_HORIZONTAL);
        small.getLayoutParams().height = dp(44);
        // Apps: the place to re-enable something disabled. Launcher settings goes through Home so it
        // rebuilds with the new choices when it closes.
        View apps = round(R.drawable.ic_apps, R.string.quick_apps,
                v -> start(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)));
        View launcher = round(R.drawable.ic_home_settings, R.string.launcher_settings,
                v -> start(new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS)));
        View recent = round(R.drawable.ic_recent, R.string.recent_apps,
                v -> start(new Intent(this, RecentAppsActivity.class)));
        small.addView(recent);
        for (View button : new View[]{apps, launcher}) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(44), dp(44));
            gap.setMarginStart(dp(12));
            small.addView(button, gap);
        }

        // The Settings tile, not Sleep, so OK pressed right after the button never turns the TV off.
        settings.requestFocus();
    }

    /** Settings pressed again while the panel is up. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        finish();
    }

    /** Anything else taking the screen (Home, an app, a screensaver) closes the panel. */
    @Override
    protected void onPause() {
        super.onPause();
        finish();
        overridePendingTransition(0, 0);
    }

    private LinearLayout row(LinearLayout grid, int topMarginDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // The first row holds Sleep and the two small tiles beside it: 2 x 52dp plus the gap.
        int height = topMarginDp == 0 ? dp(112) : dp(52);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        p.topMargin = dp(topMarginDp);
        grid.addView(row, p);
        return row;
    }

    /** A rounded glass tile: icon over label (the tall one) or icon beside label. */
    private View tile(int icon, int label, boolean tall, View.OnClickListener click) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(tall ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        tile.setGravity(tall ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(12), 0, dp(12), 0);
        tile.setBackgroundResource(R.drawable.tile_glass_bg);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setOnClickListener(click);

        ImageView image = new ImageView(this);
        image.setImageResource(icon);
        image.setImageTintList(getColorStateList(R.drawable.pill_text));
        image.setDuplicateParentStateEnabled(true);
        tile.addView(image, new LinearLayout.LayoutParams(dp(tall ? 28 : 20), dp(tall ? 28 : 20)));

        TextView text = new TextView(this);
        text.setText(label);
        text.setSingleLine(true);
        text.setTextSize(tall ? 14 : 13);
        text.setTypeface(getResources().getFont(R.font.outfit_medium));
        text.setTextColor(getColorStateList(R.drawable.pill_text));
        text.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (tall) p.topMargin = dp(8);
        else p.setMarginStart(dp(8));
        tile.addView(text, p);
        return tile;
    }

    /** A small round glass button with just an icon. */
    private View round(int icon, int description, View.OnClickListener click) {
        ImageView button = new ImageView(this);
        button.setImageResource(icon);
        button.setImageTintList(getColorStateList(R.drawable.pill_text));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(11), dp(11), dp(11), dp(11));
        button.setBackgroundResource(R.drawable.tile_glass_bg_round);
        button.setContentDescription(getString(description));
        button.setFocusable(true);
        button.setClickable(true);
        button.setOnClickListener(click);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return button;
    }

    private void start(Intent target) {
        try {
            startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            toast();
        }
        finish();
    }

    /** The Bluetooth page: the configured component (TCL's accessories page), else Android's Bluetooth settings. */
    private void openBluetooth() {
        String component = getString(R.string.bluetooth_settings_component).trim();
        ComponentName c = component.isEmpty() ? null : ComponentName.unflattenFromString(component);
        if (c != null) {
            try {
                startActivity(new Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
                return;
            } catch (Exception ignored) {
                // fall through to the standard page
            }
        }
        start(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
    }

    private void toast() {
        Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * density);
    }
}
