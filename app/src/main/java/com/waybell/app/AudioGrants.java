package com.waybell.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;

/** Releases persisted read access to audio documents no longer in use. */
public final class AudioGrants {
    private AudioGrants() {}

    public static void retainOnly(Context context, String selected, String active) {
        if (context == null) return;
        ContentResolver resolver = context.getContentResolver();
        for (UriPermission permission : resolver.getPersistedUriPermissions()) {
            if (!permission.isReadPermission()) continue;

            Uri uri = permission.getUri();
            String value = uri == null ? null : uri.toString();
            if (!GrantPolicy.shouldRelease(value, selected, active)) continue;

            try {
                resolver.releasePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException | IllegalArgumentException ignored) {
                // The grant may have been revoked or changed since the snapshot.
            }
        }
    }
}
