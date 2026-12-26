package dev.jebol.ios;

public final class CarriedResources {

    public static final int NOT_CARRIED = -1;

    private static Object entry;
    private static int count;
    private static String[] names;
    private static int[] starts;
    private static int[] lengths;

    private CarriedResources() {
    }

    public static boolean isUnread() {
        return names == null;
    }

    public static void fillListWith(Object sameEntry) {
        entry = sameEntry;
    }

    public static Object entry() {
        return entry;
    }

    public static void makeRoomForCounted() {
        String[] room = new String[count];
        starts = new int[count];
        lengths = new int[count];
        count = 0;
        names = room;
    }

    public static void record(String name, int start, int length) {
        if (names != null) {
            names[count] = name;
            starts[count] = start;
            lengths[count] = length;
        }
        count++;
    }

    public static int find(String name) {
        for (int at = 0; at < count; at++) {
            if (names[at].equals(name)) {
                return at;
            }
        }
        return NOT_CARRIED;
    }

    public static int startOf(int resource) {
        return starts[resource];
    }

    public static int lengthOf(int resource) {
        return lengths[resource];
    }
}
