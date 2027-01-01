package com.waybell.app;

/**
 * Platform independent geofence and location sampling policy for a single trip. All coordinates use
 * WGS84 degrees and all distances are metres.
 */
public final class TripEngine {
    private static final double EARTH_RADIUS_METERS = 6_371_008.8;

    private final Config config;
    private Fix previous;
    private boolean alerted;

    /** Only use a recent startup estimate when its entire accuracy circle is inside. */
    public static boolean canRingAtStart(
            double distanceMeters, double accuracyMeters, long ageMillis, int radiusMeters) {
        return ageMillis >= 0
                && ageMillis <= 5000
                && accuracyMeters > 0
                && accuracyMeters <= 75
                && distanceMeters >= 0
                && distanceMeters + accuracyMeters <= radiusMeters;
    }

    public TripEngine(Config config) {
        if (config == null) throw new IllegalArgumentException("config is required");
        this.config = config;
    }

    /** Evaluate a location callback. The fix's timestamp is compared with currentTimeMillis. */
    public synchronized Decision onLocation(Fix fix, long currentTimeMillis) {
        if (fix == null) throw new IllegalArgumentException("fix is required");

        long age = currentTimeMillis - fix.timestampMillis;
        if (age < 0 || age > config.maxFixAgeMillis) {
            return decision(
                    false,
                    false,
                    Reason.STALE_FIX,
                    Double.NaN,
                    Double.NaN,
                    config.lowBattery
                            ? config.lowBatteryIntervalMillis
                            : config.normalIntervalMillis);
        }
        if (previous != null && fix.timestampMillis <= previous.timestampMillis) {
            return decision(
                    false,
                    false,
                    Reason.STALE_FIX,
                    Double.NaN,
                    Double.NaN,
                    config.lowBattery
                            ? config.lowBatteryIntervalMillis
                            : config.normalIntervalMillis);
        }
        if (!validCoordinate(fix.latitude, fix.longitude)
                || !Double.isFinite(fix.accuracyMeters)
                || fix.accuracyMeters < 0
                || fix.accuracyMeters > config.maxAccuracyMeters) {
            return decision(
                    false,
                    false,
                    Reason.INACCURATE_FIX,
                    Double.NaN,
                    Double.NaN,
                    config.lowBattery
                            ? config.lowBatteryIntervalMillis
                            : config.normalIntervalMillis);
        }

        double distance =
                haversineMeters(
                        fix.latitude,
                        fix.longitude,
                        config.destinationLatitude,
                        config.destinationLongitude);
        double speed = speedMetersPerSecond(previous, fix);
        boolean fastTrain = Double.isFinite(speed) && speed >= config.fastTrainSpeedMetersPerSecond;
        boolean crossed =
                previous != null
                        && speed <= 120.0
                        && fix.timestampMillis - previous.timestampMillis <= 60000
                        && segmentDistanceMeters(
                                        previous.latitude,
                                        previous.longitude,
                                        fix.latitude,
                                        fix.longitude,
                                        config.destinationLatitude,
                                        config.destinationLongitude)
                                <= config.radiusMeters + fix.accuracyMeters;

        boolean entered = distance <= config.radiusMeters + fix.accuracyMeters || crossed;
        Reason reason =
                crossed
                        ? Reason.SEGMENT_CROSSED
                        : (entered ? Reason.INSIDE_RADIUS : Reason.OUTSIDE_RADIUS);
        if (fastTrain && crossed) reason = Reason.FAST_TRAIN_CROSSED;

        // A fix with poor uncertainty may be near the boundary without proving entry.
        // The accuracy allowance above makes a practical trigger while avoiding stale/noisy fixes.
        boolean shouldAlert = entered && !alerted;
        if (shouldAlert) alerted = true;
        previous = fix;

        long interval = samplingInterval(distance, speed, fastTrain);
        return decision(true, shouldAlert, reason, distance, speed, interval);
    }

    /** Set after a battery-state change so the next decision reflects the new budget. */
    public synchronized void setLowBattery(boolean lowBattery) {
        config.lowBattery = lowBattery;
    }

    public synchronized boolean isAlerted() {
        return alerted;
    }

    /** Starts a fresh trip, retaining the immutable destination and policy settings. */
    public synchronized void reset() {
        previous = null;
        alerted = false;
    }

    private long samplingInterval(double distance, double speed, boolean fastTrain) {
        long base =
                config.lowBattery ? config.lowBatteryIntervalMillis : config.normalIntervalMillis;
        // Bound the blind interval even when a stopped train starts moving.
        long safetyCap = (long) (Math.max(0, distance - config.radiusMeters) * 1000 / 120);
        base = Math.max(config.minimumIntervalMillis, Math.min(base, safetyCap));
        if (!Double.isFinite(speed) || speed < config.minimumUsefulSpeedMetersPerSecond)
            return base;
        // Aim for several observations across the remaining approach; cap the prediction
        // horizon to prevent sparse samples from skipping a small geofence.
        double secondsToTarget = Math.max(0, distance - config.radiusMeters) / speed;
        long approach =
                (long)
                        Math.max(
                                config.minimumIntervalMillis,
                                Math.min(config.maximumIntervalMillis, secondsToTarget * 200.0));
        long interval = Math.min(base, approach);
        if (fastTrain && secondsToTarget <= 120)
            interval = Math.min(interval, config.fastTrainIntervalMillis);
        return Math.max(config.minimumIntervalMillis, interval);
    }

    private Decision decision(
            boolean accepted,
            boolean shouldAlert,
            Reason reason,
            double distance,
            double speed,
            long interval) {
        return new Decision(accepted, shouldAlert, alerted, reason, distance, speed, interval);
    }

    private static double speedMetersPerSecond(Fix a, Fix b) {
        if (a == null || b.timestampMillis <= a.timestampMillis) return Double.NaN;
        return haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)
                / ((b.timestampMillis - a.timestampMillis) / 1000.0);
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lon2 - lon1);
        double a =
                Math.sin(dp / 2) * Math.sin(dp / 2)
                        + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_METERS * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a)));
    }

    /** Local tangent-plane point-to-segment distance, accurate for city-scale trips. */
    private static double segmentDistanceMeters(
            double latA, double lonA, double latB, double lonB, double latP, double lonP) {
        double refLat = Math.toRadians((latA + latB + latP) / 3.0);
        double ax =
                Math.toRadians(Math.IEEEremainder(lonA - lonP, 360))
                        * Math.cos(refLat)
                        * EARTH_RADIUS_METERS;
        double ay = Math.toRadians(latA - latP) * EARTH_RADIUS_METERS;
        double bx =
                Math.toRadians(Math.IEEEremainder(lonB - lonA, 360))
                                * Math.cos(refLat)
                                * EARTH_RADIUS_METERS
                        + ax;
        double by = Math.toRadians(latB - latP) * EARTH_RADIUS_METERS;
        double dx = bx - ax, dy = by - ay;
        double denom = dx * dx + dy * dy;
        double t = denom == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / denom));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    private static boolean validCoordinate(double latitude, double longitude) {
        return Double.isFinite(latitude)
                && latitude >= -90
                && latitude <= 90
                && Double.isFinite(longitude)
                && longitude >= -180
                && longitude <= 180;
    }

    public enum Reason {
        INSIDE_RADIUS,
        SEGMENT_CROSSED,
        FAST_TRAIN_CROSSED,
        OUTSIDE_RADIUS,
        STALE_FIX,
        INACCURATE_FIX
    }

    public static final class Fix {
        public final double latitude, longitude, accuracyMeters;
        public final long timestampMillis;

        public Fix(double latitude, double longitude, double accuracyMeters, long timestampMillis) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.accuracyMeters = accuracyMeters;
            this.timestampMillis = timestampMillis;
        }
    }

    public static final class Decision {
        public final boolean accepted, shouldAlert, alreadyAlerted;
        public final Reason reason;
        public final double distanceMeters, speedMetersPerSecond;

        /** Recommended delay before requesting the next location, in milliseconds. */
        public final long nextIntervalMillis;

        private Decision(
                boolean accepted,
                boolean shouldAlert,
                boolean alreadyAlerted,
                Reason reason,
                double distanceMeters,
                double speedMetersPerSecond,
                long nextIntervalMillis) {
            this.accepted = accepted;
            this.shouldAlert = shouldAlert;
            this.alreadyAlerted = alreadyAlerted;
            this.reason = reason;
            this.distanceMeters = distanceMeters;
            this.speedMetersPerSecond = speedMetersPerSecond;
            this.nextIntervalMillis = nextIntervalMillis;
        }
    }

    public static final class Config {
        public final double destinationLatitude,
                destinationLongitude,
                radiusMeters,
                maxAccuracyMeters;
        public final long maxFixAgeMillis, normalIntervalMillis, lowBatteryIntervalMillis;
        public final long minimumIntervalMillis, maximumIntervalMillis, fastTrainIntervalMillis;
        public final double fastTrainSpeedMetersPerSecond, minimumUsefulSpeedMetersPerSecond;
        private boolean lowBattery;

        public Config(
                double destinationLatitude,
                double destinationLongitude,
                double radiusMeters,
                double maxAccuracyMeters,
                long maxFixAgeMillis,
                long normalIntervalMillis,
                long lowBatteryIntervalMillis,
                long minimumIntervalMillis,
                long maximumIntervalMillis,
                long fastTrainIntervalMillis,
                double fastTrainSpeedMetersPerSecond,
                double minimumUsefulSpeedMetersPerSecond,
                boolean lowBattery) {
            if (!validCoordinate(destinationLatitude, destinationLongitude)
                    || !Double.isFinite(radiusMeters)
                    || radiusMeters <= 0
                    || !Double.isFinite(maxAccuracyMeters)
                    || maxAccuracyMeters <= 0
                    || !Double.isFinite(fastTrainSpeedMetersPerSecond)
                    || maxFixAgeMillis <= 0
                    || normalIntervalMillis <= 0
                    || lowBatteryIntervalMillis <= 0
                    || minimumIntervalMillis <= 0
                    || maximumIntervalMillis < minimumIntervalMillis
                    || fastTrainIntervalMillis <= 0
                    || fastTrainSpeedMetersPerSecond <= 0
                    || !Double.isFinite(minimumUsefulSpeedMetersPerSecond)
                    || minimumUsefulSpeedMetersPerSecond < 0)
                throw new IllegalArgumentException("invalid trip configuration");
            this.destinationLatitude = destinationLatitude;
            this.destinationLongitude = destinationLongitude;
            this.radiusMeters = radiusMeters;
            this.maxAccuracyMeters = maxAccuracyMeters;
            this.maxFixAgeMillis = maxFixAgeMillis;
            this.normalIntervalMillis = normalIntervalMillis;
            this.lowBatteryIntervalMillis = lowBatteryIntervalMillis;
            this.minimumIntervalMillis = minimumIntervalMillis;
            this.maximumIntervalMillis = maximumIntervalMillis;
            this.fastTrainIntervalMillis = fastTrainIntervalMillis;
            this.fastTrainSpeedMetersPerSecond = fastTrainSpeedMetersPerSecond;
            this.minimumUsefulSpeedMetersPerSecond = minimumUsefulSpeedMetersPerSecond;
            this.lowBattery = lowBattery;
        }
    }
}
