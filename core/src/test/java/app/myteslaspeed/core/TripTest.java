package app.myteslaspeed.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class TripTest {
    @Test public void distanceMaxAndAverage() {
        Trip trip = new Trip(0);
        double ms = 60 / 3.6;
        for (int s = 0; s <= 60; s++) trip.addFix(s * 1000L, 24.0 + ms * s / 111_195.0, 121.0, ms, 5f);
        assertEquals(1000, trip.meters(), 5);
        assertEquals(60, trip.maxKmh());
        assertEquals(60, trip.avgMovingKmh());
        assertTrue(trip.worthSaving());
    }

    @Test public void ignoresJumpsAndBadAccuracy() {
        Trip trip = new Trip(0);
        trip.addFix(0, 24.0, 121.0, 10, 5f);
        trip.addFix(1000, 24.1, 121.0, 10, 5f);   // 1 秒跳 11 公里
        trip.addFix(2000, 24.1001, 121.0, 10, 80f); // 誤差 80 公尺
        assertEquals(0, trip.meters(), 0.1);
        assertFalse(trip.worthSaving());
    }

    @Test public void stoppedTimeNotCounted() {
        Trip trip = new Trip(0);
        trip.addFix(0, 24.0, 121.0, 0, 5f);
        trip.addFix(60_000, 24.0, 121.0, 0, 5f);
        assertEquals(0, trip.movingMillis());
        assertEquals(0, trip.avgMovingKmh());
    }
}
