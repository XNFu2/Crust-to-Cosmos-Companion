package com.xnfu.crust_to_cosmos.client.advanced;

/** Moving light only. Coordinates are relative to the chamber centre in X/Z and the floor in Y. */
final class ChamberField {
    static final int RANGE = 36;
    private static final int N = 32;
    private static final float[] X = new float[N + 1], Z = new float[N + 1];

    static {
        for (int i = 0; i < N; ++i) {
            X[i] = (float) Math.sin(i * 2 * Math.PI / N);
            Z[i] = (float) Math.cos(i * 2 * Math.PI / N);
        }
        X[N] = X[0];
        Z[N] = Z[0];
    }

    private ChamberField() {}

    @FunctionalInterface
    interface Strip {
        void draw(float x, float y, float z, float x2, float y2, float z2, float height, int rgb, int alpha);
    }

    static int detail(boolean running, boolean minimal, boolean decreased, double distanceSquared) {
        if (!running || minimal || distanceSquared >= RANGE * RANGE) return 0;
        return decreased || distanceSquared >= 24 * 24 ? 1 : 2;
    }

    // Two phase-offset ion paths cross between the pole pieces on the front and rear.
    static void separator(Strip out, int detail, float phase) {
        if (detail == 0) return;
        float wave = .39f * (float)Math.sin(phase * 2 * Math.PI);
        for (int side = -1; side <= 1; side += 2) {
            float z = side * 3.08f;
            for (int lane = -1; lane <= 1; lane += 2) {
                float y = 3.96f + lane * wave;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float edge = 3.96f + sign * lane * .46f;
                    float x = sign * 2.46f;
                    float left = side == sign ? 0 : 1;
                    float right = 1 - left;
                    out.draw(x * left, y + left * (edge - y), z, x * right, y + right * (edge - y), z,
                            .067f, 0x19d9ff, 144);
                    if (detail == 1) continue;
                    float t = (phase * 3 + (lane == 1 ? .5f : 0)) % 1;
                    float from = t * .88f + .10f * left, to = t * .88f + .10f * right;
                    out.draw(x * from, y + from * (edge-y), z + side * .01f,
                            x * to, y + to * (edge-y), z + side * .01f, .113f, 0xa8fffe, 212);
                }
            }
        }
    }

    // Disjoint strands around the central discharge. No overdraw outside the glass.
    static void tower(Strip out, int detail, float phase) {
        if (detail == 0) return;
        int step = detail == 2 ? 1 : 2;
        for (int i = 0; i < N; i += step) {
            float t = (phase + i / (float) N) % 1;
            float y = 5.19f + 3.57f * t;
            float rise = 3.57f * step / N;
            if (t + step / (float) N > 1) continue;
            for (int sign = -1; sign <= 1; sign += 2) {
                float r = sign * 1.18f;
                out.draw(r * X[i], y, r * Z[i], r * X[i + step], y + rise, r * Z[i + step],
                        .119f, 0xd667ff, 165);
                if (detail == 2 && (i & 7) == 0) {
                    out.draw(r * X[i], y + .12f, r * Z[i], r * X[i + step], y + rise + .12f, r * Z[i + step],
                            .083f, 0xffdcff, 204);
                }
            }
        }
    }
}
