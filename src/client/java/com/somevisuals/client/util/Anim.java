package com.somevisuals.client.util;

public final class Anim {

    private final float speed;
    private float value;
    private float target;
    private long last = System.nanoTime();

    public Anim(float value, float speed) {
        this.value = value;
        this.target = value;
        this.speed = speed;
    }

    public Anim(float speed) {
        this(0f, speed);
    }

    public float get() {
        long now = System.nanoTime();
        float dt = Math.min((now - last) / 1_000_000_000f, 0.1f);
        last = now;
        if (value != target) {
            value = damp(value, target, speed, dt);
            if (Math.abs(target - value) < 0.0005f) value = target;
        }
        return value;
    }

    public Anim to(float target) {
        get();
        this.target = target;
        return this;
    }

    public Anim to(boolean on) {
        return to(on ? 1f : 0f);
    }

    public Anim snap(float v) {
        value = v;
        target = v;
        last = System.nanoTime();
        return this;
    }

    public float target() {
        return target;
    }

    public static float lerp(float from, float to, float t) {
        return (float) lerp((double) from, to, t);
    }

    public static double lerp(double from, double to, float t) {
        return from + (to - from) * Math.clamp(t, 0, 1);
    }

    /** Exponential approach with speed in inverse seconds and delta in seconds. */
    public static float damp(float from, float to, float speed, float deltaSeconds) {
        if (!(speed > 0 && deltaSeconds > 0)) return from;
        return lerp(from, to, (float) -Math.expm1(-(double) speed * deltaSeconds));
    }

    /** Advances normalized progress for a fixed-duration animation before easing it. */
    public static float advance(float progress, float deltaSeconds, float durationSeconds) {
        if (durationSeconds <= 0) return 1f;
        return Math.clamp(progress + Math.max(0, deltaSeconds) / durationSeconds, 0, 1);
    }

    public static float easeOutCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float f = 1f - t;
        return 1f - f * f * f;
    }
}
