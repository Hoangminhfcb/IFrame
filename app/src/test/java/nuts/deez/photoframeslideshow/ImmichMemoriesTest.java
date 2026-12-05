package nuts.deez.photoframeslideshow;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ImmichMemoriesTest {
    private Calendar day(int year, int month, int day) {
        Calendar c = new GregorianCalendar(TimeZone.getTimeZone("Asia/Bangkok"));
        c.clear(); c.set(year, month - 1, day, 0, 5); return c;
    }
    @Test public void captureDayUsesLocalDateAndExcludesThisYearAndFuture() {
        Calendar now = day(2026, 12, 5);
        assertEquals(4, ImmichMemories.match("2022-12-05T23:59:00-08:00", now, 0).years);
        assertNull(ImmichMemories.match("2026-12-05", now, 0));
        assertNull(ImmichMemories.match("2027-12-05", now, 0));
        assertNull(ImmichMemories.match("2022-12-04", now, 0));
    }
    @Test public void recentAnniversariesCrossYearBoundary() {
        ImmichMemories.Memory m = ImmichMemories.match("2020-12-31", day(2026, 1, 1), 1);
        assertEquals(5, m.years); assertEquals(1, m.daysAgo);
        assertNull(ImmichMemories.match("2020-12-30", day(2026, 1, 1), 1));
    }
    @Test public void leapDayDoesNotBecomeMarchFirst() {
        assertEquals(4, ImmichMemories.match("2020-02-29", day(2024, 2, 29), 0).years);
        assertNull(ImmichMemories.match("2020-02-29", day(2025, 3, 1), 1));
        assertEquals(1, ImmichMemories.match("2020-02-29", day(2024, 3, 1), 1).daysAgo);
    }
    @Test public void invalidAndMissingDatesAreNotMemories() {
        for (String date : Arrays.asList(null, "", "2020-13-05", "2021-02-29", "2020-12-99", "date", "0000-12-05"))
            assertNull(date, ImmichMemories.match(date, day(2026, 12, 5), 30));
    }
    @Test public void mixedPlaylistRepeatsMemoriesAtConfiguredGapAndKeepsEveryNormalPhoto() {
        List<String> result = ImmichMemories.playlist(Arrays.asList("m", "a", "b", "c", "d", "e"), Collections.singleton("m"), "mixed", 2, false);
        assertEquals(Arrays.asList("m", "a", "b", "m", "c", "d", "m", "e"), result);
    }
    @Test public void memoryOnlyFallsBackAndOffKeepsAllPhotos() {
        List<String> files = Arrays.asList("b", "m", "a");
        assertEquals(Collections.singletonList("m"), ImmichMemories.playlist(files, Collections.singleton("m"), "only", 5, false));
        assertEquals(Arrays.asList("a", "b", "m"), ImmichMemories.playlist(files, Collections.emptySet(), "only", 5, false));
        assertEquals(Arrays.asList("a", "b", "m"), ImmichMemories.playlist(files, Collections.singleton("m"), "off", 5, false));
    }
    @Test public void everyMemoryRemainsReachableEvenWithFewNormalPhotos() {
        List<String> result = ImmichMemories.playlist(Arrays.asList("m1", "m2", "m3", "a"), new HashSet<>(Arrays.asList("m1", "m2", "m3")), "mixed", 5, false);
        assertEquals(Arrays.asList("m1", "a", "m2", "m3"), result);
    }
}
