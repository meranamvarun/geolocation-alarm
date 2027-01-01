package com.waybell.app;

/** Pure policy for deciding whether a persisted audio URI can be released. */
final class GrantPolicy {
    private GrantPolicy() {}

    static boolean shouldRelease(String uri, String selected, String active) {
        if (uri == null || uri.isEmpty()) return false;
        return !uri.equals(selected) && !uri.equals(active);
    }
}
