package nuts.deez.photoframeslideshow;

import java.util.*;

/** Calendar-only rules: usable on Android 5.1 and when the server is unreachable. */
final class ImmichMemories {
    static final class Memory {
        final int years, daysAgo;
        Memory(int years, int daysAgo) { this.years = years; this.daysAgo = daysAgo; }
    }

    static Memory match(String taken, Calendar now, int pastDays) {
        if (taken == null || taken.length() < 10 || !taken.substring(0, 10).matches("\\d{4}-\\d{2}-\\d{2}")) return null;
        try {
            int year = Integer.parseInt(taken.substring(0, 4));
            int month = Integer.parseInt(taken.substring(5, 7)) - 1;
            int day = Integer.parseInt(taken.substring(8, 10));
            Calendar valid = new GregorianCalendar(); valid.clear(); valid.setLenient(false);
            valid.set(year, month, day); valid.getTime();
            Calendar anniversary = (Calendar) now.clone();
            for (int ago = 0; ago <= Math.max(0, Math.min(30, pastDays)); ago++) {
                int years = anniversary.get(Calendar.YEAR) - year;
                if (years > 0 && anniversary.get(Calendar.MONTH) == month && anniversary.get(Calendar.DAY_OF_MONTH) == day)
                    return new Memory(years, ago);
                anniversary.add(Calendar.DAY_OF_MONTH, -1);
            }
        } catch (IllegalArgumentException ignored) {}
        return null;
    }

    static List<String> playlist(List<String> files, Set<String> memories, String mode, int normalBetween, boolean shuffle) {
        List<String> normal = new ArrayList<>(), special = new ArrayList<>();
        for (String file : files) (memories.contains(file) && !"off".equals(mode) ? special : normal).add(file);
        if (shuffle) { Collections.shuffle(normal); Collections.shuffle(special); }
        else { Collections.sort(normal, String::compareToIgnoreCase); Collections.sort(special, String::compareToIgnoreCase); }
        if (special.isEmpty()) return normal; // Keep the frame running on days without cached memories.
        if ("only".equals(mode) || normal.isEmpty()) return special;
        List<String> result = new ArrayList<>(); int m = 0;
        int gap = Math.max(1, Math.min(50, normalBetween));
        for (int i = 0; i < normal.size(); i++) {
            if (i % gap == 0) result.add(special.get(m++ % special.size()));
            result.add(normal.get(i));
        }
        while (m < special.size()) result.add(special.get(m++));
        return result;
    }
}
