package com.waybell.app;

import static org.junit.Assert.*;

import org.junit.Test;

public class TripEngineTest {
    private static final double METERS_PER_DEGREE = Math.toRadians(1) * 6371008.8;
    private static final long NOW = 1_000_000L;

    private TripEngine engine(double destinationLat, double destinationLon, boolean lowBattery) {
        return new TripEngine(
                new TripEngine.Config(
                        destinationLat,
                        destinationLon,
                        100,
                        50,
                        120_000,
                        60_000,
                        180_000,
                        1_000,
                        300_000,
                        5_000,
                        20,
                        1,
                        lowBattery));
    }

    private TripEngine.Fix eastOf(double meters, double accuracy, long time) {
        return new TripEngine.Fix(0, meters / METERS_PER_DEGREE, accuracy, time);
    }

    private TripEngine.Decision sample(TripEngine engine, TripEngine.Fix fix) {
        return engine.onLocation(fix, fix.timestampMillis);
    }

    @Test
    public void fiveKilometerJumpFromTrainDoesNotInferGeofenceCrossing() {
        TripEngine engine = engine(0, 0, false);
        sample(engine, eastOf(2_500, 5, NOW));
        TripEngine.Decision result = sample(engine, eastOf(-2_500, 5, NOW + 10_000));

        assertTrue(result.accepted);
        assertFalse("an implausible 500 m/s segment must not trigger", result.shouldAlert);
        assertEquals(TripEngine.Reason.OUTSIDE_RADIUS, result.reason);
    }

    @Test
    public void plausibleFastTrainSegmentCrossingAlerts() {
        TripEngine engine = engine(0, 0, false);
        sample(engine, eastOf(1_000, 5, NOW));
        TripEngine.Decision result = sample(engine, eastOf(-1_000, 5, NOW + 60_000));

        assertTrue(result.accepted);
        assertTrue(result.shouldAlert);
        assertEquals(TripEngine.Reason.FAST_TRAIN_CROSSED, result.reason);
        assertTrue(engine.isAlerted());
    }

    @Test
    public void inaccurateFixIsRejectedWithoutReplacingPreviousFix() {
        TripEngine engine = engine(0, 0, false);
        sample(engine, eastOf(1_000, 5, NOW));
        TripEngine.Decision bad = sample(engine, eastOf(0, 51, NOW + 30_000));
        assertFalse(bad.accepted);
        assertEquals(TripEngine.Reason.INACCURATE_FIX, bad.reason);

        TripEngine.Decision crossing = sample(engine, eastOf(-1_000, 5, NOW + 60_000));
        assertTrue("rejected fix should not poison segment history", crossing.shouldAlert);
    }

    @Test
    public void staleAndOutOfOrderFixesAreRejected() {
        TripEngine engine = engine(0, 0, false);
        TripEngine.Decision tooOld = engine.onLocation(eastOf(500, 5, NOW), NOW + 120_001);
        assertFalse(tooOld.accepted);
        assertEquals(TripEngine.Reason.STALE_FIX, tooOld.reason);

        sample(engine, eastOf(500, 5, NOW + 200_000));
        TripEngine.Decision outOfOrder =
                engine.onLocation(eastOf(0, 5, NOW + 199_999), NOW + 200_000);
        assertFalse(outOfOrder.accepted);
        assertEquals(TripEngine.Reason.STALE_FIX, outOfOrder.reason);
    }

    @Test
    public void lowBatteryUsesLongerBaseIntervalAndCanBeChanged() {
        TripEngine engine = engine(0, 0, true);
        TripEngine.Decision low = sample(engine, eastOf(30_000, 5, NOW));
        assertEquals(180_000, low.nextIntervalMillis);

        engine.setLowBattery(false);
        TripEngine.Decision normal = sample(engine, eastOf(30_000, 5, NOW + 1_000));
        assertEquals(60_000, normal.nextIntervalMillis);
    }

    @Test
    public void accuracyAllowanceAndRadiusBoundaryTrigger() {
        TripEngine engine = engine(0, 0, false);
        TripEngine.Decision result = sample(engine, eastOf(139.99, 40, NOW));
        assertTrue(result.shouldAlert); // 140 m is within radius + reported uncertainty.
        assertEquals(TripEngine.Reason.INSIDE_RADIUS, result.reason);
    }

    @Test
    public void antimeridianSegmentUsesShortWayAcrossDateline() {
        TripEngine engine = engine(0, 179.9999, false);
        TripEngine.Decision first = engine.onLocation(new TripEngine.Fix(0, 179.98, 5, NOW), NOW);
        assertTrue(first.accepted);
        TripEngine.Decision crossing =
                engine.onLocation(new TripEngine.Fix(0, -179.98, 5, NOW + 60_000), NOW + 60_000);
        assertTrue(crossing.accepted);
        assertTrue(crossing.shouldAlert);
        assertEquals(TripEngine.Reason.FAST_TRAIN_CROSSED, crossing.reason);
    }

    @Test
    public void fiveKmStationApproachRingsOnceThenCanRearm() {
        TripEngine engine =
                new TripEngine(
                        new TripEngine.Config(
                                0, 0, 5000, 75, 15000, 30000, 45000, 1000, 45000, 10000, 20, 1,
                                false));
        for (int i = 0; i <= 40; i++) {
            TripEngine.Decision d = sample(engine, eastOf(6000 - 30 * i, 5, NOW + 1000 * i));
            assertEquals(i == 34, d.shouldAlert);
            if (i == 32) assertEquals(1000, d.nextIntervalMillis);
        }
        engine.reset();
        assertTrue(sample(engine, eastOf(4900, 5, NOW + 50000)).shouldAlert);
    }

    @Test
    public void gpsOutageCannotInferCrossing() {
        TripEngine engine = engine(0, 0, false);
        sample(engine, eastOf(2000, 5, NOW));
        assertFalse(sample(engine, eastOf(-2000, 5, NOW + 180000)).shouldAlert);
    }

    @Test
    public void startupRingAllowsNearBoundaryOnlyWhenUncertaintyFits() {
        assertTrue(TripEngine.canRingAtStart(950, 50, 5000, 1000));
        assertFalse(TripEngine.canRingAtStart(951, 50, 5000, 1000));
    }

    @Test
    public void startupRingRejectsStaleFixes() {
        assertTrue(TripEngine.canRingAtStart(100, 10, 0, 1000));
        assertTrue(TripEngine.canRingAtStart(100, 10, 5000, 1000));
        assertFalse(TripEngine.canRingAtStart(100, 10, -1, 1000));
        assertFalse(TripEngine.canRingAtStart(100, 10, 5001, 1000));
    }

    @Test
    public void startupRingRejectsInvalidMeasurements() {
        assertFalse(TripEngine.canRingAtStart(-1, 10, 0, 1000));
        assertFalse(TripEngine.canRingAtStart(Double.NaN, 10, 0, 1000));
        assertFalse(TripEngine.canRingAtStart(100, 0, 0, 1000));
        assertFalse(TripEngine.canRingAtStart(100, 75.1, 0, 1000));
        assertFalse(TripEngine.canRingAtStart(100, Double.NaN, 0, 1000));
        assertFalse(TripEngine.canRingAtStart(100, 10, 0, 0));
    }
}
