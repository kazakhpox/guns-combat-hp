package com.example.zcombat.client.physics;

/**
 * Damped spring  F = -k (x - target) - c v, integrated with a fixed sub-step (semi-implicit Euler),
 * so the result is identical at 30 or 300 FPS. Used for recoil, weapon inertia and camera motion.
 */
public final class SpringPhysics {
    private static final float STEP = 1f / 240f;

    public float position;
    public float velocity;
    public float target;
    public float stiffness;
    public float damping;
    private float accumulator;

    public SpringPhysics(float stiffness, float damping) {
        this.stiffness = stiffness;
        this.damping = damping;
    }

    /** Critically damped spring for a given stiffness. */
    public static SpringPhysics critical(float stiffness) {
        return new SpringPhysics(stiffness, 2f * (float) Math.sqrt(stiffness));
    }

    public void impulse(float v) {
        velocity += v;
    }

    public void update(float dt) {
        accumulator += Math.min(dt, 0.1f);
        while (accumulator >= STEP) {
            float force = -stiffness * (position - target) - damping * velocity;
            velocity += force * STEP;
            position += velocity * STEP;
            accumulator -= STEP;
        }
    }

    public void reset() {
        position = velocity = target = accumulator = 0f;
    }

    /** Three independent springs sharing parameters. */
    public static final class Vec {
        public final SpringPhysics x, y, z;

        public Vec(float stiffness, float damping) {
            x = new SpringPhysics(stiffness, damping);
            y = new SpringPhysics(stiffness, damping);
            z = new SpringPhysics(stiffness, damping);
        }

        public void update(float dt) {
            x.update(dt);
            y.update(dt);
            z.update(dt);
        }

        public void impulse(float vx, float vy, float vz) {
            x.impulse(vx);
            y.impulse(vy);
            z.impulse(vz);
        }

        public void target(float tx, float ty, float tz) {
            x.target = tx;
            y.target = ty;
            z.target = tz;
        }

        public void reset() {
            x.reset();
            y.reset();
            z.reset();
        }
    }
}
