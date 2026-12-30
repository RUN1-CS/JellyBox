package dev.jellybox;

/** Low shelf (250 Hz), mid peak (1 kHz) and high shelf (4 kHz) biquads, from the RBJ cookbook. */
final class Equalizer {
    private final double rate;
    private final double[][] k = new double[3][5];    // b0 b1 b2 a1 a2
    private final double[][][] z = new double[2][3][2]; // channel, band, state
    private int low = 99, mid = 99, high = 99;

    Equalizer(double rate) {
        this.rate = rate;
    }

    void set(int l, int m, int h) {
        if (l == low && m == mid && h == high) return;
        low = l;
        mid = m;
        high = h;
        shelf(0, 250, l, 1);
        peak(1, 1000, m);
        shelf(2, 4000, h, -1);
    }

    float process(int channel, float x) {
        double v = x;
        for (int b = 0; b < 3; b++) {
            double[] c = k[b], s = z[channel][b];
            double y = c[0] * v + s[0];
            s[0] = c[1] * v - c[3] * y + s[1];
            s[1] = c[2] * v - c[4] * y;
            v = y;
        }
        return (float) v;
    }

    private void peak(int band, double freq, double db) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / rate;
        double alpha = Math.sin(w) / 2, cos = Math.cos(w);
        store(band, 1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a);
    }

    // sign: 1 for a low shelf, -1 for a high shelf
    private void shelf(int band, double freq, double db, int sign) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / rate;
        double cos = Math.cos(w) * sign, beta = Math.sin(w) * Math.sqrt(2 * a);
        double p = a + 1, m = a - 1;
        store(band, a * (p - m * cos + beta), sign * 2 * a * (m - p * cos), a * (p - m * cos - beta),
                p + m * cos + beta, sign * -2 * (m + p * cos), p + m * cos - beta);
    }

    private void store(int band, double b0, double b1, double b2, double a0, double a1, double a2) {
        k[band] = new double[]{b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
    }
}
