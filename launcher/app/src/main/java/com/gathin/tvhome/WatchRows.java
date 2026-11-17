package com.gathin.tvhome;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * "Keep watching": what the installed apps themselves say you are part way through, read from
 * Android's TV provider (the same rows the stock Google TV home shows). Read only, no network, no
 * account. Two sources, merged into one list:
 *
 * - Watch Next rows (Shahid and any app that publishes them): only what has been started and still
 *   has time left.
 * - SmartTube's "History" channel: the last videos played.
 *
 * A second list, "Recommended", comes from the apps' preview channels: SmartTube's "Recommended" channel and
 * every channel of any other app. Apps are found by themselves, see {@link #launcherApps}.
 *
 * Needs READ_TV_LISTINGS, a runtime permission the TV owner grants once from a computer
 * (`pm grant com.gathin.tvhome android.permission.READ_TV_LISTINGS`). Without it, or on a TV
 * with no TV provider, the list is empty and nothing else changes.
 *
 * Provider rows are other apps' data, so everything read here is bounded and every row is dropped,
 * not trusted, when it looks wrong. The deep link a row carries is only ever opened inside the
 * app that published it, see {@link #launchIntent}.
 */
final class WatchRows {

    static final String TAG = "TvHomeWatch";
    static final String PERMISSION = "android.permission.READ_TV_LISTINGS";

    /** Rows kept per source and in total, so a chatty app cannot fill the shelf. */
    static final int MAX_PER_SOURCE = 8;
    static final int MAX_TOTAL = 14;
    /** A title longer than this is cut; a row without a title is dropped. */
    static final int TITLE_MAX = 80;
    /** Less than this left of a video, or a video past this share played, counts as finished. */
    static final long MIN_LEFT_MS = 2 * 60 * 1000L;
    static final float DONE_SHARE = 0.95f;

    /** SmartTube (stable and beta builds) and the name of the channel that holds what was watched. */
    static final String[] SMARTTUBE_PACKAGES = {"org.smarttube.stable", "org.smarttube.beta"};
    static final String HISTORY_CHANNEL = "History";
    static final String RECOMMENDED_CHANNEL = "Recommended";

    // Plain strings, parsed where used: nothing in a static initialiser may touch Android (see Cards).
    private static final String WATCH_NEXT = "content://android.media.tv/watch_next_program";
    private static final String PREVIEW = "content://android.media.tv/preview_program";
    private static final String CHANNEL = "content://android.media.tv/channel";

    /** One card on the shelf. */
    static final class Row {
        final String pkg;
        final String title;
        /** "S1 E12" and the like, or null (a film, a video). */
        final String subtitle;
        /** https URL of the picture, or null. */
        final String poster;
        /** The row's own deep link, as the app wrote it. */
        final String intentUri;
        /** 0..1 how far through it is, or -1 when the app does not say. */
        final float progress;

        Row(String pkg, String title, String subtitle, String poster, String intentUri, float progress) {
            this.pkg = pkg;
            this.title = title;
            this.subtitle = subtitle;
            this.poster = poster;
            this.intentUri = intentUri;
            this.progress = progress;
        }
    }

    private WatchRows() {
    }

    // ---- which apps -----------------------------------------------------------------------------

    /** Decides whether an app's rows are shown. */
    interface PackageFilter {
        boolean allows(String pkg);
    }

    /**
     * Every app that is installed and enabled, has an entry on Home, is not hidden there and is not on the
     * exclude list: nothing has to be listed per TV, an app that is installed later and publishes rows shows
     * up by itself. Answers are remembered for the one load.
     */
    static PackageFilter launcherApps(Context context, java.util.Set<String> hidden, String[] excluded) {
        final android.content.pm.PackageManager pm = context.getPackageManager();
        final String self = context.getPackageName();
        final java.util.Set<String> skip = new java.util.HashSet<>();
        if (excluded != null) for (String e : excluded) if (e != null && !e.trim().isEmpty()) skip.add(e.trim());
        final java.util.Map<String, Boolean> known = new java.util.HashMap<>();
        final java.util.Set<String> hiddenApps = hidden == null ? new java.util.HashSet<>() : hidden;
        return pkg -> {
            Boolean b = known.get(pkg);
            if (b == null) {
                boolean launchable;
                try {
                    launchable = pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null;
                } catch (Throwable t) {
                    launchable = false;
                }
                b = allowedPackage(pkg, self, launchable, hiddenApps, skip);
                known.put(pkg, b);
            }
            return b;
        };
    }

    /** The rule behind {@link #launcherApps}, with no Android types so it can be tested. */
    static boolean allowedPackage(String pkg, String self, boolean launchable, java.util.Set<String> hidden,
                                  java.util.Set<String> excluded) {
        if (!validPackage(pkg) || pkg.equals(self) || !launchable) return false;
        return !hidden.contains(pkg) && !excluded.contains(pkg);
    }

    /** Which page a preview channel feeds: SmartTube's History is "keep watching", its Recommended and every channel of any other app is "recommended". */
    static final int PAGE_NONE = 0, PAGE_WATCH = 1, PAGE_RECO = 2;

    static int channelPage(String pkg, String channelName) {
        if (isSmartTube(pkg)) {
            if (HISTORY_CHANNEL.equals(channelName)) return PAGE_WATCH;
            return RECOMMENDED_CHANNEL.equals(channelName) ? PAGE_RECO : PAGE_NONE;   // Subscriptions: not used
        }
        return PAGE_RECO;
    }

    // ---- reading -------------------------------------------------------------------------------

    private static boolean readable(Context context) {
        return context.checkSelfPermission(PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Keep watching: started things from every app that publishes Watch Next rows, and SmartTube's history. Call off the main thread. Never throws. */
    static List<Row> load(Context context, PackageFilter filter) {
        try {
            if (!readable(context)) return new ArrayList<>();
            ContentResolver cr = context.getContentResolver();
            List<List<Row>> sources = groupByPackage(readWatchNext(cr, filter));
            sources.addAll(readPreview(cr, filter, PAGE_WATCH).values());
            return mix(sources, MAX_PER_SOURCE, MAX_TOTAL);
        } catch (Throwable t) {
            Log.w(TAG, "shelf unreadable: " + t);
            return new ArrayList<>();
        }
    }

    /** Recommended: the preview channels of every app that publishes them (SmartTube's Recommended among them). Call off the main thread. Never throws. */
    static List<Row> loadRecommended(Context context, PackageFilter filter) {
        try {
            if (!readable(context)) return new ArrayList<>();
            ContentResolver cr = context.getContentResolver();
            return mix(new ArrayList<>(readPreview(cr, filter, PAGE_RECO).values()), MAX_PER_SOURCE, MAX_TOTAL);
        } catch (Throwable t) {
            Log.w(TAG, "recommended unreadable: " + t);
            return new ArrayList<>();
        }
    }

    /** True when the permission is missing, so the settings screen can say what to do. */
    static boolean needsPermission(Context context) {
        return !readable(context);
    }

    private static List<Row> readWatchNext(ContentResolver cr, PackageFilter filter) {
        List<Row> out = new ArrayList<>();
        String[] cols = {"package_name", "title", "season_display_number", "episode_display_number",
                "poster_art_uri", "intent_uri", "duration_millis", "last_playback_position_millis"};
        try (Cursor c = cr.query(Uri.parse(WATCH_NEXT), cols, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext() && out.size() < 300) {
                String pkg = c.getString(0);
                if (pkg == null || !filter.allows(pkg)) continue;
                Row r = watchNextRow(pkg, c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4), c.getString(5), c.getLong(6), c.getLong(7));
                if (r != null) out.add(r);
            }
        } catch (Throwable t) {
            Log.w(TAG, "watch next unreadable: " + t);
        }
        return out;
    }

    /**
     * The newest rows of the preview channels that feed one page, per app (so one chatty app cannot fill the
     * row). The provider refuses a selection for callers like us, so the rows are filtered here. Apps write
     * newest first (SmartTube's "weight" falls as the rows get older, which is also the order the rows come
     * back in), so the order is the weight, highest first, and the provider's own order where there is none.
     */
    private static java.util.Map<String, List<Row>> readPreview(ContentResolver cr, PackageFilter filter, int page) {
        java.util.Map<String, List<Row>> out = new java.util.LinkedHashMap<>();
        try {
            java.util.Set<Long> ids = new java.util.HashSet<>();
            try (Cursor ch = cr.query(Uri.parse(CHANNEL), new String[]{"_id", "package_name", "display_name"}, null, null, null)) {
                if (ch != null) while (ch.moveToNext()) {
                    String pkg = ch.getString(1);
                    if (pkg != null && filter.allows(pkg) && channelPage(pkg, ch.getString(2)) == page) ids.add(ch.getLong(0));
                }
            }
            if (ids.isEmpty()) return out;
            String[] cols = {"channel_id", "package_name", "title", "poster_art_uri", "intent_uri", "weight"};
            java.util.Map<String, List<long[]>> order = new java.util.LinkedHashMap<>();   // per app: {weight, index}
            List<Row> rows = new ArrayList<>();
            try (Cursor c = cr.query(Uri.parse(PREVIEW), cols, null, null, null)) {
                if (c == null) return out;
                while (c.moveToNext() && rows.size() < 600) {
                    if (!ids.contains(c.getLong(0))) continue;
                    Row r = previewRow(c.getString(1), c.getString(2), c.getString(3), c.getString(4));
                    if (r == null) continue;
                    List<long[]> l = order.get(r.pkg);
                    if (l == null) order.put(r.pkg, l = new ArrayList<>());
                    l.add(new long[]{c.getLong(5), rows.size()});
                    rows.add(r);
                }
            }
            for (java.util.Map.Entry<String, List<long[]>> e : order.entrySet()) {
                java.util.Collections.sort(e.getValue(), (a, b) -> Long.compare(b[0], a[0]));
                List<Row> mine = new ArrayList<>();
                for (long[] o : e.getValue()) {
                    if (mine.size() >= MAX_PER_SOURCE) break;
                    mine.add(rows.get((int) o[1]));
                }
                out.put(e.getKey(), mine);
            }
        } catch (Throwable t) {
            Log.w(TAG, "preview channels unreadable: " + t);
        }
        return out;
    }

    /** One list per app, in the order the apps first appear. */
    static List<List<Row>> groupByPackage(List<Row> rows) {
        java.util.Map<String, List<Row>> by = new java.util.LinkedHashMap<>();
        for (Row r : rows) {
            List<Row> l = by.get(r.pkg);
            if (l == null) by.put(r.pkg, l = new ArrayList<>());
            l.add(r);
        }
        return new ArrayList<>(by.values());
    }

    // ---- turning a provider row into a card (pure: unit tested) -----------------------------------

    /** A watch next row, or null when it is not something to continue (not started, nearly done, no title). */
    static Row watchNextRow(String pkg, String title, String season, String episode, String poster,
                            String intentUri, long durationMs, long positionMs) {
        String t = cleanTitle(title);
        if (t == null || !validPackage(pkg) || isSmartTube(pkg) || intentUri == null || intentUri.isEmpty()) return null;
        if (positionMs <= 0) return null;                       // suggested, not started
        float progress = -1f;
        if (durationMs > 0) {
            if (durationMs - positionMs < MIN_LEFT_MS) return null;
            progress = (float) positionMs / (float) durationMs;
            if (progress >= DONE_SHARE) return null;
        }
        return new Row(pkg, t, subtitle(season, episode), httpsOnly(poster), intentUri, progress);
    }

    /** A SmartTube history row (a video: no season, no progress). */
    static Row historyRow(String pkg, String title, String poster, String intentUri) {
        return isSmartTube(pkg) ? previewRow(pkg, title, poster, intentUri) : null;
    }

    /** A card from a preview channel: a title, a picture and a link, no season and no progress. */
    static Row previewRow(String pkg, String title, String poster, String intentUri) {
        String t = cleanTitle(title);
        if (t == null || !validPackage(pkg) || intentUri == null || intentUri.isEmpty()) return null;
        return new Row(pkg, t, null, httpsOnly(poster), intentUri, -1f);
    }

    /**
     * Shahid and others number a film "season 2026, episode 1". A season that is a year, or a zero, is
     * not a season: the card shows no number then.
     */
    static String subtitle(String season, String episode) {
        int s = number(season), e = number(episode);
        if (e <= 0 || s <= 0 || s > 99) return null;
        return "S" + s + " E" + e;
    }

    /**
     * Watch Next rows first, then SmartTube's, taken in turns so the shelf is a mix, not two blocks. Within a
     * source the order is the provider's. The same (package, title, subtitle) appears once.
     */
    static List<Row> merge(List<Row> watchNext, List<Row> history) {
        List<List<Row>> sources = new ArrayList<>();
        sources.add(watchNext);
        sources.add(history);
        return mix(sources, MAX_PER_SOURCE, MAX_TOTAL);
    }

    /** Any number of sources, one card from each in turn, each capped, the whole capped. */
    static List<Row> mix(List<List<Row>> sources, int perSource, int total) {
        List<List<Row>> lists = new ArrayList<>();
        for (List<Row> src : sources) lists.add(cap(dedupe(src), perSource));
        List<Row> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; out.size() < total; i++) {
            boolean any = false;
            for (List<Row> l : lists) {
                if (i >= l.size()) continue;
                any = true;
                Row r = l.get(i);
                if (out.size() < total && seen.add(r.pkg + "\u0000" + r.title + "\u0000" + r.subtitle)) out.add(r);
            }
            if (!any) break;
        }
        return out;
    }

    private static List<Row> dedupe(List<Row> in) {
        List<Row> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Row r : in) if (seen.add(r.pkg + "\u0000" + r.title + "\u0000" + r.subtitle)) out.add(r);
        return out;
    }

    private static List<Row> cap(List<Row> in, int max) {
        return in.size() <= max ? in : new ArrayList<>(in.subList(0, max));
    }

    static boolean isSmartTube(String pkg) {
        if (pkg == null) return false;
        for (String p : SMARTTUBE_PACKAGES) if (p.equals(pkg)) return true;
        return false;
    }

    private static boolean validPackage(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.length() > 200) return false;
        for (int i = 0; i < pkg.length(); i++) {
            char ch = pkg.charAt(i);
            if (!(ch >= 'a' && ch <= 'z') && !(ch >= 'A' && ch <= 'Z') && !(ch >= '0' && ch <= '9') && ch != '.' && ch != '_') return false;
        }
        return true;
    }

    private static String cleanTitle(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        return t.length() > TITLE_MAX ? t.substring(0, TITLE_MAX - 1) + "…" : t;
    }

    private static String httpsOnly(String url) {
        return url != null && url.startsWith("https://") && url.length() < 2048 ? url : null;
    }

    private static int number(String s) {
        if (s == null) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- opening a card ----------------------------------------------------------------------------

    /**
     * The rule for another app's link, with no Android types so it can be tested: a plain view, no
     * selector, and nothing that names a different app than the one that published the row.
     */
    static boolean linkAllowed(String rowPkg, String action, String componentPkg, String intentPkg, boolean hasSelector) {
        if (hasSelector) return false;
        if (action != null && !"android.intent.action.VIEW".equals(action)) return false;
        if (componentPkg != null && !rowPkg.equals(componentPkg)) return false;
        return intentPkg == null || rowPkg.equals(intentPkg);
    }

    /**
     * The intent for a card, or null when its link is not safe to open. The link is another app's data,
     * so it is only used to open that same app: it is parsed, stripped of anything that is not a plain
     * view of a link, and pinned to the row's package. A link that names another app's component, carries
     * a selector or an unusual action is refused.
     */
    static Intent launchIntent(Row r) {
        try {
            Intent i;
            if (r.intentUri.startsWith("intent:")) {
                i = Intent.parseUri(r.intentUri, Intent.URI_INTENT_SCHEME);
            } else {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(r.intentUri));
            }
            if (!linkAllowed(r.pkg, i.getAction(), i.getComponent() == null ? null : i.getComponent().getPackageName(),
                    i.getPackage(), i.getSelector() != null)) return null;
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.getComponent() == null) i.setPackage(r.pkg);
            return i;
        } catch (Throwable t) {
            Log.w(TAG, "bad link for " + r.pkg + ": " + t);
            return null;
        }
    }
}
