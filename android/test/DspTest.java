package dev.songtuner;

import java.util.Random;

/** Desktop sanity checks for Dsp: run with build.sh test. */
public class DspTest {
    public static void main(String[] args) {
        int sr = 48000;
        Random rng = new Random(1);

        System.out.println("YIN on guitar-like tones:");
        for (double f : new double[] {82.41, 110, 146.83, 196, 246.94, 329.63, 84.3}) {
            float[] b = new float[4096];
            for (int i = 0; i < b.length; i++) {
                double t = (double) i / sr;
                b[i] = (float) (0.3 * Math.sin(2 * Math.PI * f * t) + 0.5 * Math.sin(4 * Math.PI * f * t)
                        + 0.2 * Math.sin(6 * Math.PI * f * t) + 0.01 * (rng.nextDouble() - 0.5));
            }
            double d = Dsp.yin(b, 0, b.length, sr);
            System.out.printf("  %7.2f -> %7.2f (%+.2f c)%n", f, d, 1200 * Math.log(d / f) / Math.log(2));
        }

        System.out.println("Offset estimator on random chords with vibrato and noise:");
        for (double a4 : new double[] {440, 432, 444, 452, 428, 446.5}) {
            Dsp.OffsetEstimator est = new Dsp.OffsetEstimator(sr, 8192);
            int hop = 2048, total = sr * 20;
            float[] sig = new float[total];
            int noteLen = sr / 2;
            for (int start = 0; start + noteLen <= total; start += noteLen) {
                for (int v = 0; v < 3; v++) {
                    int midi = 40 + rng.nextInt(36);
                    double f = a4 * Math.pow(2, (midi - 69) / 12.0) * Math.pow(2, (rng.nextGaussian() * 6) / 1200);
                    double phase = 0;
                    for (int i = 0; i < noteLen; i++) {
                        double t = (double) i / sr;
                        double vib = 1 + 0.002 * Math.sin(2 * Math.PI * 5 * t);
                        phase += 2 * Math.PI * f * vib / sr;
                        double s = 0;
                        for (int h = 1; h <= 5; h++) s += Math.sin(h * phase) / h;
                        sig[start + i] += (float) (0.15 * s * Math.exp(-2 * t));
                    }
                }
            }
            for (int i = 0; i < total; i++) sig[i] += (float) (0.01 * rng.nextGaussian());
            float[] win = new float[8192];
            for (int pos = 0; pos + 8192 <= total; pos += hop) {
                System.arraycopy(sig, pos, win, 0, 8192);
                est.process(win);
            }
            double expected = 1200 * Math.log(a4 / 440) / Math.log(2);
            System.out.printf("  A4=%.1f expected %+6.1f c, got %+6.1f c (A4 %.2f, conf %.2f)%n",
                    a4, expected, est.cents(), est.a4(), est.confidence());
        }
    }
}
