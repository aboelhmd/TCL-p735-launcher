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
                "shahid://player?id=1&progress=" + posMin * 60, durMin * MIN, posMin * MIN);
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

    @Test
    public void nearlyFinishedIsDropped() {
        assertNull(wn("Series", 40, 39));       // under two minutes left
        assertNull(wn("Series", 200, 195));     // 97.5 % played
    }

    @Test
    public void unknownDurationStillShowsWithoutProgress() {
        WatchRows.Row r = WatchRows.watchNextRow(SHAHID, "Film", null, null, null, "shahid://x", 0, 5 * MIN);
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
        assertNull(WatchRows.watchNextRow(SHAHID, "  ", "1", "1", null, "shahid://x", 100 * MIN, 10 * MIN));
        assertNull(WatchRows.watchNextRow(SHAHID, null, "1", "1", null, "shahid://x", 100 * MIN, 10 * MIN));
        assertNull(WatchRows.watchNextRow(SHAHID, "T", "1", "1", null, null, 100 * MIN, 10 * MIN));
        assertNull(WatchRows.watchNextRow(SHAHID, "T", "1", "1", null, "", 100 * MIN, 10 * MIN));
    }

    @Test
    public void aBadPackageNameIsDropped() {
        assertNull(WatchRows.watchNextRow("a b", "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN));
        assertNull(WatchRows.watchNextRow(null, "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN));
        assertNull(WatchRows.watchNextRow("a;b", "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN));
    }

    @Test
    public void smartTubeWatchNextRowsAreNotUsedHistoryIsInstead() {
        assertNull(WatchRows.watchNextRow(ST, "T", "1", "1", null, "x://y", 100 * MIN, 10 * MIN));
        assertNotNull(WatchRows.historyRow(ST, "T", null, "https://www.youtube.com/watch?v=a"));
        assertNull(WatchRows.historyRow(SHAHID, "T", null, "x://y"));
    }

    @Test
    public void onlyHttpsPicturesAreKept() {
        assertEquals("https://a/b.jpg", WatchRows.historyRow(ST, "T", "https://a/b.jpg", "x://y").poster);
        assertNull(WatchRows.historyRow(ST, "T", "http://a/b.jpg", "x://y").poster);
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
