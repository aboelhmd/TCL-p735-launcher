package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;

/**
 * Some apps finish their splash screen and keep a different activity as the root of their task. The TV
 * entry intent then no longer matches that task, so every launch runs the splash again and starts a fresh
 * copy of the app's home screen instead of resuming it. config.xml's {@code resume_components} names the
 * activity to start for such an app instead ("package/.Activity"), which Android treats as a plain return
 * to the existing task, or a normal start when there is none. Only for exported activities that start
 * fine on their own; see the comment in config.xml.
 */
final class LaunchTarget {
    private LaunchTarget() { }

    /** The configured activity for {@code pkg}, or null to use the app's normal entry. */
    static ComponentName resume(Context ctx, String pkg) {
        if (pkg == null) return null;
        for (String entry : ctx.getResources().getStringArray(R.array.resume_components)) {
            ComponentName c = ComponentName.unflattenFromString(entry.trim());
            if (c != null && pkg.equals(c.getPackageName())) return c;
        }
        return null;
    }
}
