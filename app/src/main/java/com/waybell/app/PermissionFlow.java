package com.waybell.app;

/** Pure permission and disclosure decision flow for arming a trip. */
final class PermissionFlow {
    enum Step {
        SHOW_DISCLOSURE,
        REQUEST_LOCATION,
        REQUEST_NOTIFICATIONS,
        START
    }

    private PermissionFlow() {}

    static Step next(
            boolean disclosed,
            boolean fineLocationGranted,
            boolean notificationsRequired,
            boolean notificationsGranted) {
        if (!disclosed) return Step.SHOW_DISCLOSURE;
        if (!fineLocationGranted) return Step.REQUEST_LOCATION;
        if (notificationsRequired && !notificationsGranted) return Step.REQUEST_NOTIFICATIONS;
        return Step.START;
    }
}
