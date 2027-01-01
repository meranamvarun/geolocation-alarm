package com.waybell.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Persist trip transitions only. Progress is transient to avoid writes on every GPS fix. */
final class TripStore {
    private static double remaining = -1;
    // All service and activity events run on the main looper.
    static Runnable observer;

    private static void changed() {
        if (observer != null) observer.run();
    }

    static final class Trip {
        final double lat, lon, distance;
        final int radius;
        final String label, sound;
        final boolean ringing;

        Trip(double lat, double lon, int radius, String label, String sound, boolean ringing) {
            this.lat = lat;
            this.lon = lon;
            this.radius = radius;
            this.label = label;
            this.sound = sound;
            this.ringing = ringing;
            this.distance = remaining;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("trip", Context.MODE_PRIVATE);
    }

    static Trip read(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("radius")) return null;
        return new Trip(
                Double.longBitsToDouble(p.getLong("lat", 0)),
                Double.longBitsToDouble(p.getLong("lon", 0)),
                p.getInt("radius", 0),
                p.getString("label", ""),
                p.getString("sound", ""),
                p.getBoolean("ring", false));
    }

    static void save(Context c, Trip t) {
        prefs(c).edit()
                .putLong("lat", Double.doubleToLongBits(t.lat))
                .putLong("lon", Double.doubleToLongBits(t.lon))
                .putInt("radius", t.radius)
                .putString("label", t.label)
                .putString("sound", t.sound)
                .putBoolean("ring", t.ringing)
                .apply();
        changed();
    }

    static void progress(double meters) {
        remaining = meters;
        changed();
    }

    static void clear(Context c) {
        remaining = -1;
        prefs(c).edit().clear().apply();
        changed();
    }
}
