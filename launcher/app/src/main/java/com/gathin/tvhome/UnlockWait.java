package com.gathin.tvhome;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.UserManager;

/**
 * The key services are direct-boot aware, so Android binds them at boot, before the user unlocks. Anything that
 * reads credential-protected storage (the config, preferences) has to wait for the unlock. Ported from upstream
 * (#644): on TCL G03 firmware a service that is not direct-boot aware is skipped at boot and is never bound.
 */
final class UnlockWait {
    private UnlockWait() {
    }

    /** True once the user is unlocked and storage can be read. */
    static boolean unlocked(Context context) {
        UserManager users = context.getSystemService(UserManager.class);
        return users == null || users.isUserUnlocked();
    }

    /**
     * Runs the task now when unlocked, otherwise at the unlock. Returns the receiver to hand to {@link #cancel},
     * or null when it already ran.
     */
    static BroadcastReceiver run(final Service service, final Runnable task) {
        if (unlocked(service)) {
            task.run();
            return null;
        }
        final BroadcastReceiver[] holder = new BroadcastReceiver[1];
        holder[0] = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                cancel(service, holder[0]);
                task.run();
            }
        };
        service.registerReceiver(holder[0], new IntentFilter(Intent.ACTION_USER_UNLOCKED));
        // The unlock may have happened between the check and the registration.
        if (unlocked(service)) {
            cancel(service, holder[0]);
            task.run();
            return null;
        }
        return holder[0];
    }

    static void cancel(Service service, BroadcastReceiver receiver) {
        if (receiver == null) return;
        try {
            service.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
            // already unregistered
        }
    }
}
