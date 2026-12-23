package com.example.emoscope;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MainNavigationPolicyTest {

    @Test
    public void mapsEachBottomNavigationItemToItsDestination() {
        assertEquals(MainNavigationPolicy.Destination.HOME,
                MainNavigationPolicy.destinationFor(10, 10, 20, 30, 40));
        assertEquals(MainNavigationPolicy.Destination.GROWTH,
                MainNavigationPolicy.destinationFor(20, 10, 20, 30, 40));
        assertEquals(MainNavigationPolicy.Destination.HISTORY,
                MainNavigationPolicy.destinationFor(30, 10, 20, 30, 40));
        assertEquals(MainNavigationPolicy.Destination.SETTINGS,
                MainNavigationPolicy.destinationFor(40, 10, 20, 30, 40));
    }

    @Test
    public void treatsAnUnknownDestinationAsSettingsForCompatibility() {
        assertEquals(MainNavigationPolicy.Destination.SETTINGS,
                MainNavigationPolicy.destinationFor(99, 10, 20, 30, 40));
    }

    @Test public void settingsReturnsOnlyToPublicTabs() {
        for (int tab = 0; tab < 3; tab++) {
            assertEquals(tab, MainNavigationPolicy.returnTab(tab, false));
            assertEquals(0, MainNavigationPolicy.returnTab(tab, true));
        }
        assertEquals(0, MainNavigationPolicy.returnTab(3, false));
        assertEquals(0, MainNavigationPolicy.returnTab(-1, false));
    }

    @Test public void restoreSelectionAndDeferUnsafeTransactions() {
        for (int i = 0; i < 4; i++) {
            org.junit.Assert.assertEquals(i, MainNavigationPolicy.restoredIndex(i, false));
            org.junit.Assert.assertEquals(0, MainNavigationPolicy.restoredIndex(i, true));
        }
        org.junit.Assert.assertEquals(0, MainNavigationPolicy.restoredIndex(55, false));
        org.junit.Assert.assertTrue(MainNavigationPolicy.canNavigate(false, false, false));
        org.junit.Assert.assertFalse(MainNavigationPolicy.canNavigate(true, false, false));
        org.junit.Assert.assertFalse(MainNavigationPolicy.canNavigate(false, true, false));
        org.junit.Assert.assertFalse(MainNavigationPolicy.canNavigate(false, false, true));
    }
}
