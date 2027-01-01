package com.waybell.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GrantPolicyTest {

    @Test
    public void preservesSelectedGrant() {
        assertFalse(
                GrantPolicy.shouldRelease(
                        "content://audio/selected", "content://audio/selected", null));
    }

    @Test
    public void preservesActiveTripGrant() {
        assertFalse(
                GrantPolicy.shouldRelease(
                        "content://audio/active", null, "content://audio/active"));
    }

    @Test
    public void releasesGrantThatIsNeitherSelectedNorActive() {
        assertTrue(
                GrantPolicy.shouldRelease(
                        "content://audio/stale",
                        "content://audio/selected",
                        "content://audio/active"));
    }

    @Test
    public void doesNotReleaseNullOrEmptyGrantUris() {
        assertFalse(
                GrantPolicy.shouldRelease(
                        null, "content://audio/selected", "content://audio/active"));
        assertFalse(
                GrantPolicy.shouldRelease(
                        "", "content://audio/selected", "content://audio/active"));
    }
}
