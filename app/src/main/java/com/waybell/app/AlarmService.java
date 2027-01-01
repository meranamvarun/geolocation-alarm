package com.waybell.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import android.widget.Toast;

import java.util.Locale;

/** User-started foreground trip. Only the pending trip survives process reclamation. */
public final class AlarmService extends Service implements LocationListener {
    private static final String STOP = "stop";
    private static final int ID = 5;
    private static final String CHANNEL = "trip";
    private static boolean running;
    private LocationManager locations;
    private AlarmPlayer player;
    private TripEngine engine;
    private TripStore.Trip trip;
    private long interval;
    private String lastMessage = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean acquiring;
    private final Runnable endAcquisition = this::stopAcquisition;
    private final LocationListener quickFix =
            new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    if (acquiring && engine != null && insideAtStart(location)) ring();
                }

                @Override
                public void onProviderEnabled(String provider) {}

                @Override
                public void onProviderDisabled(String provider) {}

                @Override
                public void onStatusChanged(String provider, int status, Bundle extras) {}
            };

    private final Runnable signalLost =
            () -> {
                if (engine != null) {
                    TripStore.progress(-1);
                    update("GPS signal lost · waiting for location");
                }
            };

    static void start(Context c, double lat, double lon, int radius, String label, String sound) {
        c.startForegroundService(
                new Intent(c, AlarmService.class)
                        .putExtra("lat", lat)
                        .putExtra("lon", lon)
                        .putExtra("radius", radius)
                        .putExtra("label", label)
                        .putExtra("sound", sound));
    }

    static void stop(Context c) {
        TripStore.clear(c);
        c.stopService(new Intent(c, AlarmService.class));
    }

    static boolean isRunning() {
        return running;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        locations = getSystemService(LocationManager.class);
        NotificationChannel channel =
                new NotificationChannel(CHANNEL, "Active trip", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) return finishTrip(null);
        if (running) return START_STICKY;
        TripStore.progress(-1);
        trip =
                intent == null
                        ? TripStore.read(this)
                        : new TripStore.Trip(
                                intent.getDoubleExtra("lat", 0), intent.getDoubleExtra("lon", 0),
                                intent.getIntExtra("radius", 0), intent.getStringExtra("label"),
                                intent.getStringExtra("sound"), false);
        if (trip == null) return finishTrip(null);
        try {
            if (trip.ringing) {
                ring();
            } else {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED)
                    return finishTrip("Allow precise location to start an alarm.");
                if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    return finishTrip("Turn on GPS location and try again.");
                foreground("Waiting for GPS");
                engine =
                        new TripEngine(
                                new TripEngine.Config(
                                        trip.lat,
                                        trip.lon,
                                        trip.radius,
                                        Math.min(75, trip.radius * 0.25),
                                        15000,
                                        30000,
                                        45000,
                                        1000,
                                        45000,
                                        10000,
                                        20,
                                        1,
                                        false));
                if (insideAtStart(latestFix())) {
                    ring();
                } else {
                    sample(1000);
                    TripStore.save(this, trip);
                    startAcquisition();
                }
            }
            running = true;
            return START_STICKY;
        } catch (SecurityException | IllegalArgumentException | IllegalStateException error) {
            return finishTrip("Could not start the trip. Check location and alarm settings.");
        }
    }

    private boolean insideAtStart(Location fix) {
        if (fix == null || !fix.hasAccuracy()) return false;
        double distance =
                TripEngine.haversineMeters(
                        fix.getLatitude(), fix.getLongitude(), trip.lat, trip.lon);
        long age = SystemClock.elapsedRealtime() - fix.getElapsedRealtimeNanos() / 1000000;
        return TripEngine.canRingAtStart(distance, fix.getAccuracy(), age, trip.radius);
    }

    // A newer outside fix must take precedence over an older inside fix.
    @SuppressLint("MissingPermission")
    private Location latestFix() {
        Location best = null;
        for (String provider : locations.getProviders(true)) {
            if (!LocationManager.GPS_PROVIDER.equals(provider)
                    && !LocationManager.NETWORK_PROVIDER.equals(provider)
                    && !"fused".equals(provider)) continue;
            try {
                Location fix = locations.getLastKnownLocation(provider);
                if (fix != null
                        && (best == null
                                || fix.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos()
                                || (fix.getElapsedRealtimeNanos() == best.getElapsedRealtimeNanos()
                                        && fix.getAccuracy() < best.getAccuracy()))) best = fix;
            } catch (IllegalArgumentException | SecurityException ignored) {
                // Optional providers may be disabled or restricted by the device.
            }
        }
        return best;
    }

    @SuppressLint("MissingPermission")
    private void startAcquisition() {
        try {
            if (!locations.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return;
            acquiring = true;
            locations.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000, 0, quickFix);
            handler.postDelayed(endAcquisition, 12000);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            acquiring = false; // GPS continues independently.
        }
    }

    private void stopAcquisition() {
        if (!acquiring) return;
        acquiring = false;
        handler.removeCallbacks(endAcquisition);
        locations.removeUpdates(quickFix);
    }

    private int finishTrip(String message) {
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        TripStore.clear(this);
        stopSelf();
        return START_NOT_STICKY;
    }

    @SuppressLint("MissingPermission")
    private void sample(long millis) {
        if (interval == millis) return;
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, millis, 0, this);
        interval = millis;
    }

    @Override
    public void onLocationChanged(Location location) {
        if (engine == null || !location.hasAccuracy()) return;
        engine.setLowBattery(getSystemService(PowerManager.class).isPowerSaveMode());
        TripEngine.Decision d =
                engine.onLocation(
                        new TripEngine.Fix(
                                location.getLatitude(),
                                location.getLongitude(),
                                location.getAccuracy(),
                                location.getElapsedRealtimeNanos() / 1000000),
                        SystemClock.elapsedRealtime());
        try {
            if (!d.accepted) {
                TripStore.progress(-1);
                update("Waiting for accurate GPS");
                sample(1000);
                return;
            }
            handler.removeCallbacks(signalLost);
            stopAcquisition();
            handler.postDelayed(signalLost, d.nextIntervalMillis + 20000);
            TripStore.progress(d.distanceMeters);
            if (d.shouldAlert) {
                ring();
                return;
            }
            update(
                    String.format(
                            Locale.getDefault(),
                            "%.1f km away · alert at %d m",
                            d.distanceMeters / 1000,
                            trip.radius));
            // Quantize to avoid constantly re-registering the receiver.
            sample(Math.max(1, d.nextIntervalMillis / 1000) * 1000);
        } catch (SecurityException | IllegalStateException error) {
            finishTrip("Trip interrupted. Check location and alarm permissions.");
        }
    }

    private void ring() {
        stopAcquisition();
        engine = null;
        locations.removeUpdates(this);
        trip = new TripStore.Trip(trip.lat, trip.lon, trip.radius, trip.label, trip.sound, true);
        foreground("Within alert range · dismiss alarm");
        TripStore.save(this, trip);
        player = new AlarmPlayer(this);
        player.play(trip.sound);
    }

    private void foreground(String message) {
        Notification n = notification(message);
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(
                    ID,
                    n,
                    trip.ringing
                            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                            : ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(ID, n);
    }

    private void update(String message) {
        if (message.equals(lastMessage)) return;
        lastMessage = message;
        getSystemService(NotificationManager.class).notify(ID, notification(message));
    }

    private Notification notification(String message) {
        PendingIntent open =
                PendingIntent.getActivity(
                        this,
                        0,
                        new Intent(this, MainActivity.class)
                                .addFlags(
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop =
                PendingIntent.getService(
                        this,
                        1,
                        new Intent(this, AlarmService.class).setAction(STOP),
                        PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(trip.ringing ? "Waybell alarm" : "Waybell trip active")
                .setContentText(message)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(
                        new Notification.Action.Builder(
                                        null, trip.ringing ? "Dismiss" : "Cancel trip", stop)
                                .build())
                .build();
    }

    @Override
    public void onProviderDisabled(String provider) {
        if (engine != null) {
            TripStore.progress(-1);
            handler.removeCallbacks(signalLost);
            update("Tracking paused · turn location back on");
        }
    }

    @Override
    public void onProviderEnabled(String provider) {
        if (engine == null) return;
        try {
            // Resume at the acquisition rate even if the last fix was far away.
            sample(1000);
            handler.removeCallbacks(signalLost);
            handler.postDelayed(signalLost, 21000);
            update("Waiting for GPS");
        } catch (SecurityException | IllegalArgumentException | IllegalStateException error) {
            finishTrip("Could not resume GPS. Check location and alarm permissions.");
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {}

    @Override
    public void onDestroy() {
        handler.removeCallbacks(signalLost);
        stopAcquisition();
        running = false;
        engine = null;
        locations.removeUpdates(this);
        if (player != null) player.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
