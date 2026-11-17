package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Two long presses on the remote. Holding Back goes back to what was playing: from Home the last app (or the
 * last HDMI input), from an app the one before it, so two holds swap between two apps. Holding Home opens
 * Recent apps, wherever you are. The key services (InputKeyService, HomeKeyService) see the keys and the window
 * changes, so they know which apps were in front. The first press of either key still reaches the system as
 * usual; only the hold is taken, with its release. Switch off with {@code back_long_press_last_app} and
 * {@code home_long_press_recent} in config.xml.
 */
final class LastApp {
    private static final String TAG = "LastApp";
    private static final String PREFS = "last_app";
    private static final String KEY = "package";
    private static final String TV_APP = "com.tcl.tv";
    private static final long HOLD_MS = 600;

    /** System surfaces and helpers that are not "an app that was running". */
    private static final Set<String> IGNORED = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller", "com.tcl.settings", "com.tcl.suspension",
            "com.android.tv.settings", "com.google.android.inputmethod.latin", "com.tcl.inputmethod.international",
            "com.google.android.gms", "com.google.android.tungsten.setupwraith"));

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static String last;
    private static String previous;
    private static boolean launcherVisible;
    /** The key being held (0 for none), when it went down, whether the hold already fired, and its timer. */
    private static int holdKey;
    private static long holdDownTime;
    private static boolean fired;
    private static Runnable pending;

    private LastApp() { }

    /** Home on screen or not, set by MainActivity: the services cannot read windows, only hear about them. */
    static void setLauncherVisible(boolean visible) {
        launcherVisible = visible;
    }

    static boolean isLauncherVisible() {
        return launcherVisible;
    }

    /** Window changes: remembers the last real app. */
    static void onWindow(Context ctx, CharSequence pkg) {
        if (pkg == null || !UnlockWait.unlocked(ctx)) return;
        String p = pkg.toString();
        if (p.isEmpty() || p.equals(ctx.getPackageName()) || IGNORED.contains(p)) return;
        if (p.equals(last)) return;
        previous = last;
        last = p;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, p).apply();
    }

    /** Called first from both key services. Returns true when the key is taken. */
    static boolean onKey(AccessibilityService service, KeyEvent event) {
        final int code = event.getKeyCode();
        boolean wanted = code == KeyEvent.KEYCODE_BACK
                ? service.getResources().getBoolean(R.bool.back_long_press_last_app)
                : code == KeyEvent.KEYCODE_HOME && service.getResources().getBoolean(R.bool.home_long_press_recent);
        if (!wanted) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (code == holdKey && event.getDownTime() == holdDownTime) {
                // Repeats, or the same press seen again by the other key service.
                return fired;
            }
            cancel();
            holdKey = code;
            holdDownTime = event.getDownTime();
            // A key held to leave Recent apps itself must not act again (Back would jump to another app, Home reopen it).
            if (RecentAppsActivity.visible) return false;
            // Where the press started: the first press is passed on and may itself take us to Home before the hold fires.
            final boolean fromHome = launcherVisible;
            pending = () -> {
                fired = true;
                if (code == KeyEvent.KEYCODE_HOME) {
                    service.startActivity(new Intent(service, RecentAppsActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else {
                    open(service, fromHome);
                }
            };
            HANDLER.postDelayed(pending, HOLD_MS);
            return false;   // the first press still goes through, as it always did
        }
        if (code != holdKey) return false;
        boolean was = fired;
        cancel();
        return was;
    }

    private static void cancel() {
        if (pending != null) HANDLER.removeCallbacks(pending);
        pending = null;
        holdKey = 0;
        fired = false;
    }

    private static void open(Context ctx, boolean fromHome) {
        // On Home the app that was in front before it; in an app, the one before that.
        String pkg = fromHome ? last : previous;
        if (pkg == null && fromHome) pkg = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
        if (pkg == null) {
            Log.i(TAG, "nothing to go back to yet");
            return;
        }
        Log.i(TAG, "Back held: going back to " + pkg);
        if (TV_APP.equals(pkg) && openLastInput(ctx)) return;
        RemoteKeys.launch(ctx, pkg);
    }

    /** The HDMI input the TV was last on, through the same channel URI the Inputs menu uses. */
    private static boolean openLastInput(Context ctx) {
        try {
            Class<?> props = Class.forName("android.os.SystemProperties");
            Method get = props.getMethod("get", String.class);
            String id = (String) get.invoke(null, "persist.sys.curInput");
            if (id == null || id.isEmpty()) return false;
            Uri uri = TvContract.buildChannelUriForPassthroughInput(id);
            ctx.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.cursor.item/channel")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Log.i(TAG, "last input " + id);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "last input unavailable: " + t);
            return false;
        }
    }
}
