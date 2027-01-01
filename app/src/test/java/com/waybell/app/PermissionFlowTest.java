package com.waybell.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PermissionFlowTest {

    @Test
    public void nextCoversEveryPermissionCombination() {
        for (int mask = 0; mask < 16; mask++) {
            boolean disclosed = (mask & 1) != 0;
            boolean fineLocationGranted = (mask & 2) != 0;
            boolean notificationsRequired = (mask & 4) != 0;
            boolean notificationsGranted = (mask & 8) != 0;

            PermissionFlow.Step expected;
            if (!disclosed) {
                expected = PermissionFlow.Step.SHOW_DISCLOSURE;
            } else if (!fineLocationGranted) {
                expected = PermissionFlow.Step.REQUEST_LOCATION;
            } else if (notificationsRequired && !notificationsGranted) {
                expected = PermissionFlow.Step.REQUEST_NOTIFICATIONS;
            } else {
                expected = PermissionFlow.Step.START;
            }

            assertEquals(
                    "combination mask " + mask,
                    expected,
                    PermissionFlow.next(
                            disclosed,
                            fineLocationGranted,
                            notificationsRequired,
                            notificationsGranted));
        }
    }

    @Test
    public void denialAndRetryContinueAtTheFirstMissingPermission() {
        assertEquals(
                PermissionFlow.Step.REQUEST_LOCATION,
                PermissionFlow.next(true, false, true, false));

        // After location is granted, a denied required notification permission is requested.
        assertEquals(
                PermissionFlow.Step.REQUEST_NOTIFICATIONS,
                PermissionFlow.next(true, true, true, false));

        // Retrying after notification permission is granted allows startup.
        assertEquals(PermissionFlow.Step.START, PermissionFlow.next(true, true, true, true));
    }
}
