package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class WatchRowsTest {

    private static final String SHAHID = "net.mbc.shahidTV";
    private static final String ST = "org.smarttube.stable";
    private static final long MIN = 60_000L;

    private static WatchRows.Row wn(String title, long durMin, long posMin) {
        return WatchRows.watchNextRow(SHAHID, title, "1", "2", "https://cdn.example/p.jpg",
                "shahid://player?id=1&progress=" + posMin * 60, durMin * MIN, posMin * MIN,
                WatchRows.TYPE_CONTINUE);
    }

    @Test
    public void startedAndUnfinishedIsKept() {
        WatchRows.Row r = wn("Series", 40, 10);
        assertNotNull(r);
        assertEquals(0.25f, r.progress, 0.001f);
        assertEquals("S1 E2", r.subtitle);
    }

    @Test
    public void notStartedIsDropped() {
        assertNull(wn("Series", 40, 0));
    }

    private static WatchRows.Row unstarted(int type) {
        return WatchRows.watchNextRow(SHAHID, "Series", "1", "3", "https://cdn.example/p.jpg",
                "shahid://player?id=3", 40 * MIN, 0, type);
    }

    @Test
    public void theNextEpisodeShowsWithoutProgress() {
        WatchRows.Row r = unstarted(WatchRows.TYPE_NEXT);
        assertNotNull(r);
        assertEquals(-1f, r.progress, 0f);
        assertEquals("S1 E3", r.subtitle);
    }

    @Test
    public void otherUnstartedRowsAreStillDropped() {
        assertNull(unstarted(WatchRows.TYPE_CONTINUE));
        assertNull(unstarted(2));       // new
        assertNull(unstarted(3));       // watchlist
    }

    @Test
    public void aNewerRowPushesOutTheOldestOne() {
        List<WatchRows.Row> rows = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {          // provider order: oldest first
            WatchRows.Row r = wn("Film " + i, 40, 10);
            r.lastUsed = i;
            rows.add(r);
        }
        List<WatchRows.Row> out = WatchRows.byRecency(rows, 8, 14);
        assertEquals(8, out.size());
        assertEquals("Film 10", out.get(0).title);
        assertEquals("Film 3", out.get(7).title);
    }

    @Test
    public void rowsWithoutATimeComeAfterDatedOnesInProviderOrder() {
        WatchRows.Row a = wn("A", 40, 10), b = wn("B", 40, 10), c = wn("C", 40, 10);
        c.lastUsed = 5;
        List<WatchRows.Row> out = WatchRows.newestFirst(java.util.Arrays.asList(a, b, c));
        assertEquals("C", out.get(0).title);
        assertEquals("A", out.get(1).title);
        assertEquals("B", out.get(2).title);
    }

    private static WatchRows.Row at(String pkg, String title, long time) {
        WatchRows.Row r = WatchRows.watchNextRow(pkg, title, null, null, null, "x://" + title, 40 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE);
        r.lastUsed = time;
        return r;
    }

    @Test
    public void allAppsShareOneClockMostRecentFirst() {
        String player = "com.example.player";
        List<WatchRows.Row> rows = new ArrayList<>();
        for (int i = 0; i < 3; i++) rows.add(at(SHAHID, "S" + i, 0));           // Shahid: no time of its own
        rows.add(at(player, "I1", 300));
        rows.add(at(player, "I2", 200));
        for (int i = 0; i < 3; i++) rows.add(WatchRows.historyRow(ST, "H" + i, null, "x://h" + i));
        java.util.Map<String, Long> apps = new java.util.HashMap<>();
        apps.put(SHAHID, 100L);
        apps.put(ST, 250L);
        WatchRows.stampTimes(rows, new java.util.HashMap<>(), apps, 1000L);
        List<WatchRows.Row> out = WatchRows.byRecency(rows, 8, 14);
        StringBuilder sb = new StringBuilder();
        for (WatchRows.Row r : out) sb.append(r.title).append(' ');
        // the player app's newest, SmartTube (opened after the player app's older card), the player app's older card, Shahid last.
        assertEquals("I1 H0 H1 H2 I2 S0 S1 S2 ", sb.toString());
    }

    private static long timeOf(WatchRows.Row r, java.util.Map<String, long[]> store, long app, long now) {
        List<WatchRows.Row> l = new ArrayList<>();
        l.add(r);
        java.util.Map<String, Long> apps = new java.util.HashMap<>();
        if (app > 0) apps.put(r.pkg, app);
        WatchRows.stampTimes(l, store, apps, now);
        return r.lastUsed;
    }

    @Test
    public void aCardKeepsTheTimeItWasFirstSeenNotWhenItsAppWasOpenedLast() {
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        assertEquals(100, timeOf(wn("Series", 40, 10), store, 100, 5000));
        assertEquals(100, timeOf(wn("Series", 40, 10), store, 900, 9000));    // app opened again, same card
    }

    @Test
    public void aNewCardOfAnAppWithoutUsageInfoGetsTheCurrentTime() {
        assertEquals(5000, timeOf(wn("Series", 40, 10), new java.util.HashMap<>(), 0, 5000));
    }

    @Test
    public void watchingAnEpisodeFurtherMovesItsCardUp() {
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        timeOf(wn("Series", 40, 10), store, 100, 5000);
        assertEquals(700, timeOf(wn("Series", 40, 20), store, 700, 8000));    // progress moved
        assertEquals(700, timeOf(wn("Series", 40, 20), store, 900, 9000));    // unchanged since
    }

    @Test
    public void aCardWithItsOwnTimeIsNotTouchedOrStored() {
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        WatchRows.Row r = at("com.example.player", "X", 42);
        assertEquals(42, timeOf(r, store, 900, 9000));
        assertTrue(store.isEmpty());
    }

    @Test
    public void aSmartTubeVideoWatchedAgainMovesAboveTheOnesThatWereBeforeIt() {
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        java.util.Map<String, Long> apps = new java.util.HashMap<>();
        List<WatchRows.Row> first = new ArrayList<>();
        for (String t : new String[]{"A", "B", "C"}) first.add(WatchRows.historyRow(ST, t, null, "x://" + t));
        apps.put(ST, 100L);
        WatchRows.stampTimes(first, store, apps, 1000);                      // all three seen together
        // B then A were watched later: History is now B, A, C... new card N on top, then C moved to the top
        List<WatchRows.Row> second = new ArrayList<>();
        for (String t : new String[]{"C", "N", "A", "B"}) second.add(WatchRows.historyRow(ST, t, null, "x://" + t));
        apps.put(ST, 400L);
        WatchRows.stampTimes(second, store, apps, 2000);
        assertEquals(400, second.get(0).lastUsed);       // C: watched again
        assertEquals(400, second.get(1).lastUsed);       // N: new
        assertEquals(100, second.get(2).lastUsed);
        List<WatchRows.Row> out = WatchRows.byRecency(second, 8, 14);
        assertEquals("C", out.get(0).title);             // equal times keep SmartTube's own order
        assertEquals("N", out.get(1).title);
    }

    private static WatchRows.Row rec(String pkg, String title) {
        return WatchRows.previewRow(pkg, title, null, "x://" + title);
    }

    @Test
    public void recommendedCardsAreOrderedByTheirOwnTimeNotOneFromEachApp() {
        String player = "com.example.player";
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        java.util.Map<String, Long> apps = new java.util.HashMap<>();
        apps.put(SHAHID, 100L);
        apps.put(player, 200L);
        List<WatchRows.Row> first = new ArrayList<>();
        for (String t : new String[]{"S1", "S2"}) first.add(rec(SHAHID, t));
        for (String t : new String[]{"P1", "P2"}) first.add(rec(player, t));
        WatchRows.stampTimes(first, store, apps, 1000, WatchRows.RECO_SCOPE, true);
        // the player app adds two new titles in front of its list, later
        apps.put(player, 300L);
        List<WatchRows.Row> second = new ArrayList<>();
        for (String t : new String[]{"S1", "S2"}) second.add(rec(SHAHID, t));
        for (String t : new String[]{"P3", "P4", "P1", "P2"}) second.add(rec(player, t));
        WatchRows.stampTimes(second, store, apps, 2000, WatchRows.RECO_SCOPE, true);
        StringBuilder sb = new StringBuilder();
        for (WatchRows.Row r : WatchRows.byRecency(second, 8, 14)) sb.append(r.title).append(' ');
        assertEquals("P3 P4 P1 P2 S1 S2 ", sb.toString());      // not S1 P3 S2 P4 ...
    }

    @Test
    public void theSameCardOnBothPagesHasItsOwnTime() {
        java.util.Map<String, long[]> store = new java.util.HashMap<>();
        java.util.Map<String, Long> apps = new java.util.HashMap<>();
        apps.put(ST, 100L);
        List<WatchRows.Row> watch = new ArrayList<>();
        watch.add(WatchRows.historyRow(ST, "V", null, "x://v"));
        WatchRows.stampTimes(watch, store, apps, 1000);
        apps.put(ST, 500L);
        List<WatchRows.Row> reco = new ArrayList<>();
        reco.add(rec(ST, "V"));
        WatchRows.stampTimes(reco, store, apps, 2000, WatchRows.RECO_SCOPE, true);
        assertEquals(100, watch.get(0).lastUsed);
        assertEquals(500, reco.get(0).lastUsed);
    }

    @Test
    public void theTimeStoreSurvivesOddTitlesAndBadLines() {
        java.util.Map<String, long[]> m = new java.util.HashMap<>();
        m.put("pkg\u0000a b\tc\nd\u0000S1 E2", new long[]{123, 450});
        java.util.Map<String, long[]> back = WatchRows.parseTimes(WatchRows.formatTimes(m) + "garbage\n\nx y\n");
        assertEquals(1, back.size());
        assertEquals(123, back.get("pkg\u0000a b\tc\nd\u0000S1 E2")[0]);
        assertEquals(450, back.get("pkg\u0000a b\tc\nd\u0000S1 E2")[1]);
        assertTrue(WatchRows.parseTimes(null).isEmpty());
    }

    @Test
    public void aNewCardPushesTheOldestOutOfTheWholeShelf() {
        List<WatchRows.Row> rows = new ArrayList<>();
        for (int i = 1; i <= 14; i++) rows.add(at(i % 2 == 0 ? SHAHID : "com.example.player", "T" + i, i));
        rows.add(at("com.example.player", "New", 99));
        List<WatchRows.Row> out = WatchRows.byRecency(rows, 8, 14);
        assertEquals(14, out.size());
        assertEquals("New", out.get(0).title);
        for (WatchRows.Row r : out) assertFalse(r.title.equals("T1"));
    }

    @Test
    public void oneAppCannotFillTheShelfAndTheSameTitleShowsOnce() {
        List<WatchRows.Row> rows = new ArrayList<>();
        for (int i = 1; i <= 12; i++) rows.add(at(SHAHID, "T" + i, 100 + i));
        rows.add(at(SHAHID, "T12", 50));                                         // the same title again, older
        rows.add(at("com.example.player", "Old", 1));
        List<WatchRows.Row> out = WatchRows.byRecency(rows, 8, 14);
        assertEquals(9, out.size());                                             // 8 from Shahid, then the older card of the other app
        assertEquals("Old", out.get(8).title);
    }

    @Test
    public void nearlyFinishedIsDropped() {
        assertNull(wn("Series", 40, 39));       // under two minutes left
        assertNull(wn("Series", 200, 195));     // 97.5 % played
    }

    @Test
    public void unknownDurationStillShowsWithoutProgress() {
        WatchRows.Row r = WatchRows.watchNextRow(SHAHID, "Film", null, null, null, "shahid://x", 0, 5 * MIN, WatchRows.TYPE_CONTINUE);
        assertNotNull(r);
        assertEquals(-1f, r.progress, 0f);
        assertNull(r.subtitle);
    }

    @Test
    public void filmNumberedWithAYearHasNoSeasonLabel() {
        assertNull(WatchRows.subtitle("2026", "1"));
        assertNull(WatchRows.subtitle("0", "5"));
        assertNull(WatchRows.subtitle("1", "0"));
        assertNull(WatchRows.subtitle(null, null));
        assertEquals("S3 E9", WatchRows.subtitle("3", "9"));
    }

    @Test
    public void rowsWithoutATitleOrLinkAreDropped() {
        assertNull(WatchRows.watchNextRow(SHAHID, "  ", "1", "1", null, "shahid://x", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNull(WatchRows.watchNextRow(SHAHID, null, "1", "1", null, "shahid://x", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNull(WatchRows.watchNextRow(SHAHID, "T", "1", "1", null, null, 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNull(WatchRows.watchNextRow(SHAHID, "T", "1", "1", null, "", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
    }

    @Test
    public void aBadPackageNameIsDropped() {
        assertNull(WatchRows.watchNextRow("a b", "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNull(WatchRows.watchNextRow(null, "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNull(WatchRows.watchNextRow("a;b", "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
    }

    @Test
    public void smartTubeWatchNextRowsAreNotUsedHistoryIsInstead() {
        assertNull(WatchRows.watchNextRow(ST, "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN, WatchRows.TYPE_CONTINUE));
        assertNotNull(WatchRows.historyRow(ST, "T", null, "https://www.youtube.com/watch?v=a"));
        assertNull(WatchRows.historyRow(SHAHID, "T", null, "x://y"));
    }

    @Test
    public void onlyWebPicturesAreKept() {
        assertEquals("https://a/b.jpg", WatchRows.historyRow(ST, "T", "https://a/b.jpg", "x://y").poster);
        assertEquals("http://a/b.jpg", WatchRows.historyRow(ST, "T", "http://a/b.jpg", "x://y").poster);
        assertNull(WatchRows.historyRow(ST, "T", "file:///sdcard/a.jpg", "x://y").poster);
        assertNull(WatchRows.historyRow(ST, "T", "content://x/y", "x://y").poster);
    }

    @Test
    public void longTitlesAreCut() {
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < 300; i++) t.append('a');
        WatchRows.Row r = WatchRows.historyRow(ST, t.toString(), null, "x://y");
        assertEquals(WatchRows.TITLE_MAX, r.title.length());
        assertTrue(r.title.endsWith("\u2026"));
    }

    @Test
    public void mergeTakesTurnsAndStartsWithWatchNext() {
        List<WatchRows.Row> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 3; i++) a.add(wn("A" + i, 40, 10));
        for (int i = 0; i < 3; i++) b.add(WatchRows.historyRow(ST, "B" + i, null, "x://y" + i));
        List<WatchRows.Row> m = WatchRows.merge(a, b);
        assertEquals(6, m.size());
        assertEquals("A0", m.get(0).title);
        assertEquals("B0", m.get(1).title);
        assertEquals("A1", m.get(2).title);
        assertEquals("B2", m.get(5).title);
    }

    @Test
    public void mergeWithOneEmptySourceKeepsTheOther() {
        List<WatchRows.Row> b = new ArrayList<>();
        for (int i = 0; i < 3; i++) b.add(WatchRows.historyRow(ST, "B" + i, null, "x://y" + i));
        assertEquals(3, WatchRows.merge(new ArrayList<>(), b).size());
        assertEquals(0, WatchRows.merge(new ArrayList<>(), new ArrayList<>()).size());
    }

    @Test
    public void mergeIsCappedPerSourceAndInTotal() {
        List<WatchRows.Row> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 30; i++) a.add(wn("A" + i, 40, 10));
        for (int i = 0; i < 30; i++) b.add(WatchRows.historyRow(ST, "B" + i, null, "x://y" + i));
        List<WatchRows.Row> m = WatchRows.merge(a, b);
        assertEquals(WatchRows.MAX_TOTAL, m.size());
        int fromA = 0;
        for (WatchRows.Row r : m) if (r.pkg.equals(SHAHID)) fromA++;
        assertTrue(fromA <= WatchRows.MAX_PER_SOURCE);
    }

    @Test
    public void mergeDropsTheSameTitleTwice() {
        List<WatchRows.Row> a = new ArrayList<>();
        a.add(wn("Same", 40, 10));
        a.add(wn("Same", 40, 20));
        assertEquals(1, WatchRows.merge(a, new ArrayList<>()).size());
    }

    // ---- links from other apps ------------------------------------------------------------------

    @Test
    public void aPlainViewOfItsOwnAppIsAllowed() {
        assertTrue(WatchRows.linkAllowed(SHAHID, "android.intent.action.VIEW", null, null, false));
        assertTrue(WatchRows.linkAllowed(SHAHID, null, SHAHID, null, false));
        assertTrue(WatchRows.linkAllowed(SHAHID, "android.intent.action.VIEW", SHAHID, SHAHID, false));
    }

    @Test
    public void aLinkAimedAtAnotherAppIsRefused() {
        assertFalse(WatchRows.linkAllowed(SHAHID, null, "com.evil.app", null, false));
        assertFalse(WatchRows.linkAllowed(SHAHID, null, null, "com.evil.app", false));
    }

    @Test
    public void otherActionsAndSelectorsAreRefused() {
        assertFalse(WatchRows.linkAllowed(SHAHID, "android.intent.action.DELETE", null, null, false));
        assertFalse(WatchRows.linkAllowed(SHAHID, "android.intent.action.CALL", null, null, false));
        assertFalse(WatchRows.linkAllowed(SHAHID, "android.intent.action.VIEW", null, null, true));
    }
    // ---- the Recommended page --------------------------------------------------------------------

    private static WatchRows.Row pv(String pkg, String title) {
        return WatchRows.previewRow(pkg, title, "https://cdn.example/p.jpg", "x://show?id=" + title);
    }

    @Test
    public void previewRowsHaveNoProgressOrSeasonLabel() {
        WatchRows.Row r = pv(SHAHID, "Show");
        assertNotNull(r);
        assertEquals(-1f, r.progress, 0f);
        assertNull(r.subtitle);
    }

    @Test
    public void previewRowsNeedATitleALinkAndAValidPackage() {
        assertNull(WatchRows.previewRow(SHAHID, "", null, "x://y"));
        assertNull(WatchRows.previewRow(SHAHID, "T", null, null));
        assertNull(WatchRows.previewRow("bad pkg", "T", null, "x://y"));
    }

    @Test
    public void mixTakesOneCardFromEachSourceInTurn() {
        List<List<WatchRows.Row>> sources = new ArrayList<>();
        List<WatchRows.Row> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < 3; i++) a.add(pv(SHAHID, "A" + i));
        for (int i = 0; i < 2; i++) b.add(pv(ST, "B" + i));
        sources.add(a);
        sources.add(b);
        List<WatchRows.Row> m = WatchRows.mix(sources, 8, 14);
        assertEquals(5, m.size());
        assertEquals("A0", m.get(0).title);
        assertEquals("B0", m.get(1).title);
        assertEquals("A1", m.get(2).title);
        assertEquals("B1", m.get(3).title);
        assertEquals("A2", m.get(4).title);
    }

    @Test
    public void mixCapsEachSourceAndTheTotal() {
        List<List<WatchRows.Row>> sources = new ArrayList<>();
        for (int s = 0; s < 3; s++) {
            List<WatchRows.Row> l = new ArrayList<>();
            for (int i = 0; i < 20; i++) l.add(pv("app.p" + s, "T" + s + "_" + i));
            sources.add(l);
        }
        assertEquals(14, WatchRows.mix(sources, 8, 14).size());
        assertEquals(6, WatchRows.mix(sources, 2, 14).size());
    }

    @Test
    public void mixOfNothingIsNothing() {
        assertEquals(0, WatchRows.mix(new ArrayList<>(), 8, 14).size());
        List<List<WatchRows.Row>> empties = new ArrayList<>();
        empties.add(new ArrayList<>());
        assertEquals(0, WatchRows.mix(empties, 8, 14).size());
    }
    // ---- finding the apps by itself ----------------------------------------------------------------

    private static java.util.Set<String> set(String... a) {
        return new java.util.HashSet<>(java.util.Arrays.asList(a));
    }

    @Test
    public void anInstalledAppWithAnEntryOnHomeIsAllowed() {
        assertTrue(WatchRows.allowedPackage(SHAHID, "com.gathin.tvhome", true, set(), set()));
    }

    @Test
    public void hiddenExcludedOwnAndUnlaunchableAppsAreNot() {
        assertFalse(WatchRows.allowedPackage(SHAHID, "com.gathin.tvhome", true, set(SHAHID), set()));
        assertFalse(WatchRows.allowedPackage(SHAHID, "com.gathin.tvhome", true, set(), set(SHAHID)));
        assertFalse(WatchRows.allowedPackage("com.gathin.tvhome", "com.gathin.tvhome", true, set(), set()));
        assertFalse(WatchRows.allowedPackage(SHAHID, "com.gathin.tvhome", false, set(), set()));
        assertFalse(WatchRows.allowedPackage("bad pkg", "com.gathin.tvhome", true, set(), set()));
    }

    @Test
    public void smartTubeChannelsFeedTheRightPage() {
        assertEquals(WatchRows.PAGE_WATCH, WatchRows.channelPage(ST, "History"));
        assertEquals(WatchRows.PAGE_RECO, WatchRows.channelPage(ST, "Recommended"));
        assertEquals(WatchRows.PAGE_NONE, WatchRows.channelPage(ST, "Subscriptions"));
        assertEquals(WatchRows.PAGE_NONE, WatchRows.channelPage("org.smarttube.beta", null));
    }

    @Test
    public void everyChannelOfAnyOtherAppIsRecommended() {
        assertEquals(WatchRows.PAGE_RECO, WatchRows.channelPage(SHAHID, "any name at all"));
        assertEquals(WatchRows.PAGE_RECO, WatchRows.channelPage("some.new.app", null));
    }

    @Test
    public void groupByPackageKeepsOrderOfFirstAppearance() {
        List<WatchRows.Row> rows = new ArrayList<>();
        rows.add(pv("a.one", "1"));
        rows.add(pv("b.two", "2"));
        rows.add(pv("a.one", "3"));
        List<List<WatchRows.Row>> g = WatchRows.groupByPackage(rows);
        assertEquals(2, g.size());
        assertEquals("a.one", g.get(0).get(0).pkg);
        assertEquals(2, g.get(0).size());
        assertEquals("b.two", g.get(1).get(0).pkg);
    }
}
