package com.example.emoscope;

/**
 * Maps bottom navigation selections to stable screen destinations without Android dependencies.
 */
public final class MainNavigationPolicy {

    static boolean canNavigate(boolean saved, boolean finishing, boolean destroyed) {
        return !saved && !finishing && !destroyed;
    }

    static int restoredIndex(int index, boolean privacy) {
        return privacy || index < 0 || index > 3 ? 0 : index;
    }

    static int returnTab(int index, boolean privacy) {
        return index == 3 ? 0 : restoredIndex(index, privacy);
    }

    public enum Destination {
        HOME,
        GROWTH,
        HISTORY,
        SETTINGS
    }

    private MainNavigationPolicy() {
    }

    public static Destination destinationFor(int selectedItemId, int homeItemId,
                                             int growthItemId, int historyItemId,
                                             int settingsItemId) {
        if (selectedItemId == homeItemId) {
            return Destination.HOME;
        }
        if (selectedItemId == growthItemId) {
            return Destination.GROWTH;
        }
        if (selectedItemId == historyItemId) {
            return Destination.HISTORY;
        }
        return Destination.SETTINGS;
    }
}
