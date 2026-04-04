package com.qyik.water.physics;

/**
 * Represents a disturbance source in water.
 * Sources generate waves that propagate outward through the WaveGrid.
 */
public class WaveSource {

    public enum Type {
        /** One-time point disturbance (entity landing, block drop) */
        SPLASH,
        /** Repeating periodic disturbance (fishing bobber, rain) */
        RIPPLE,
        /** Moving disturbance creating V-shaped wake (player swimming, boat) */
        WAKE,
        /** Continuous disturbance (waterfall, flowing water) */
        FLOW
    }

    private final Type type;
    private double x;
    private double z;
    private double amplitude;
    private double frequency;     // Hz, for RIPPLE type
    private double decayRate;     // amplitude decay per second
    private double velocityX;     // movement direction for WAKE
    private double velocityZ;
    private double maxLifetime;   // maximum age before expiry, in seconds
    private double age;           // current age in seconds
    private boolean expired;

    private WaveSource(Type type, double x, double z, double amplitude) {
        this.type = type;
        this.x = x;
        this.z = z;
        this.amplitude = amplitude;
        this.frequency = 1.0;
        this.decayRate = 2.0;
        this.velocityX = 0.0;
        this.velocityZ = 0.0;
        this.maxLifetime = 5.0;
        this.age = 0.0;
        this.expired = false;
    }

    // --- Factory Methods ---

    /**
     * Creates a one-time splash disturbance.
     * Used for entities falling into water, blocks dropped in water.
     */
    public static WaveSource splash(double x, double z, double amplitude) {
        WaveSource source = new WaveSource(Type.SPLASH, x, z, amplitude);
        source.maxLifetime = 0.0; // expires after single application
        return source;
    }

    /**
     * Creates a repeating ripple disturbance.
     * Used for fishing bobbers, rain drops.
     *
     * @param x         world X position
     * @param z         world Z position
     * @param amplitude peak amplitude
     * @param frequency oscillation frequency in Hz
     * @param lifetime  duration in seconds
     */
    public static WaveSource ripple(double x, double z, double amplitude, double frequency, double lifetime) {
        WaveSource source = new WaveSource(Type.RIPPLE, x, z, amplitude);
        source.frequency = frequency;
        source.maxLifetime = lifetime;
        source.decayRate = amplitude / lifetime; // linear decay over lifetime
        return source;
    }

    /**
     * Creates a wake disturbance from a moving entity.
     * The wake pattern is V-shaped behind the direction of motion.
     *
     * @param x         world X position
     * @param z         world Z position
     * @param vx        X velocity component
     * @param vz        Z velocity component
     * @param amplitude wake amplitude (scaled by speed during application)
     */
    public static WaveSource wake(double x, double z, double vx, double vz, double amplitude) {
        WaveSource source = new WaveSource(Type.WAKE, x, z, amplitude);
        source.velocityX = vx;
        source.velocityZ = vz;
        source.maxLifetime = 0.1; // short-lived, recreated each tick
        return source;
    }

    /**
     * Creates a continuous flow disturbance.
     * Used for waterfalls, flowing water blocks.
     *
     * @param x         world X position
     * @param z         world Z position
     * @param amplitude disturbance amplitude
     * @param lifetime  duration in seconds (use large value for permanent sources)
     */
    public static WaveSource flow(double x, double z, double amplitude, double lifetime) {
        WaveSource source = new WaveSource(Type.FLOW, x, z, amplitude);
        source.maxLifetime = lifetime;
        source.frequency = 3.0; // subtle variation frequency
        return source;
    }

    // --- Lifecycle ---

    /**
     * Advances the source age by dt seconds.
     * Checks for expiry based on max lifetime and decay.
     */
    public void age(double dt) {
        age += dt;
        if (age >= maxLifetime && maxLifetime > 0) {
            expired = true;
        }
    }

    public void markExpired() {
        this.expired = true;
    }

    public boolean isExpired() {
        return expired;
    }

    /**
     * Returns the current decay factor (1.0 = full amplitude, 0.0 = fully decayed).
     */
    public double getDecayFactor() {
        if (maxLifetime <= 0) return 1.0;
        double remaining = 1.0 - (age / maxLifetime);
        return Math.max(0.0, remaining);
    }

    // --- Position Updates (for WAKE sources that track entities) ---

    public void updatePosition(double x, double z) {
        this.x = x;
        this.z = z;
    }

    public void updateVelocity(double vx, double vz) {
        this.velocityX = vx;
        this.velocityZ = vz;
    }

    // --- Getters ---

    public Type getType() { return type; }
    public double getX() { return x; }
    public double getZ() { return z; }
    public double getAmplitude() { return amplitude; }
    public double getFrequency() { return frequency; }
    public double getDecayRate() { return decayRate; }
    public double getVelocityX() { return velocityX; }
    public double getVelocityZ() { return velocityZ; }
    public double getAge() { return age; }
    public double getMaxLifetime() { return maxLifetime; }
}
