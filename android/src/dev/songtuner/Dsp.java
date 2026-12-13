package dev.songtuner;

/** Pure-Java signal processing, no Android imports so it can be tested on a desktop JVM. */
final class Dsp {
    private Dsp() {}

    /** In-place iterative radix-2 FFT. Length must be a power of two. */
    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wRe = Math.cos(ang), wIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cRe = 1, cIm = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = a + len / 2;
                    double xRe = re[b] * cRe - im[b] * cIm;
                    double xIm = re[b] * cIm + im[b] * cRe;
                    re[b] = re[a] - xRe; im[b] = im[a] - xIm;
                    re[a] += xRe; im[a] += xIm;
                    double t = cRe * wRe - cIm * wIm;
                    cIm = cRe * wIm + cIm * wRe;
                    cRe = t;
                }
            }
        }
    }

    /** YIN pitch detection on buf[off, off+len). Returns Hz, or -1 if no clear pitch. */
    static double yin(float[] buf, int off, int len, int sr) {
        int maxTau = sr / 60;
        int minTau = sr / 1200;
        int w = len - maxTau;
        double[] d = new double[maxTau + 1];
        for (int tau = 1; tau <= maxTau; tau++) {
            double sum = 0;
            for (int i = 0; i < w; i++) {
                double diff = buf[off + i] - buf[off + i + tau];
                sum += diff * diff;
            }
            d[tau] = sum;
        }
        // Cumulative mean normalized difference.
        double running = 0;
        d[0] = 1;
        for (int tau = 1; tau <= maxTau; tau++) {
            running += d[tau];
            d[tau] = running > 0 ? d[tau] * tau / running : 1;
        }
        int tau = -1;
        for (int t = minTau; t <= maxTau; t++) {
            if (d[t] < 0.12) {
                while (t + 1 <= maxTau && d[t + 1] < d[t]) t++;
                tau = t;
                break;
            }
        }
        if (tau < 1) return -1;
        // Parabolic interpolation for sub-sample accuracy.
        double a = d[tau - 1], b = d[tau], c = tau + 1 <= maxTau ? d[tau + 1] : b;
        double denom = a - 2 * b + c;
        double shift = denom != 0 ? (a - c) / (2 * denom) : 0;
        return sr / (tau + shift);
    }

    static double rms(float[] buf, int off, int len) {
        double s = 0;
        for (int i = off; i < off + len; i++) s += buf[i] * buf[i];
        return Math.sqrt(s / len);
    }

    /**
     * Accumulates how far the music's pitches sit from the A440 semitone grid.
     *
     * Each spectral peak is reduced to its deviation from the nearest equal-tempered
     * semitone (-50..+50 cents). Those wrap around at +/-50, so they are averaged as
     * angles on a circle. The angle of the mean is the offset; its length (0..1) is how
     * consistent the notes are.
     */
    static final class OffsetEstimator {
        static final double FMIN = 80, FMAX = 2000;
        static final int HIST_BINS = 50;
        static final double SILENCE_RMS = 0.001;
        /** Frames with sound needed before the estimate is shown or can be applied (about half a second). */
        static final int MIN_FRAMES = 10;

        final int frame, fftSize;
        final double sr;
        private final double[] window, re, im, mag;
        private double sumRe, sumIm, sumW;
        final double[] hist = new double[HIST_BINS];
        int framesUsed;

        OffsetEstimator(double sr, int frame) {
            this.sr = sr;
            this.frame = frame;
            // Zero-pad 4x so parabolic peak interpolation is accurate to well under a cent.
            this.fftSize = frame * 4;
            window = new double[frame];
            for (int i = 0; i < frame; i++) window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (frame - 1));
            re = new double[fftSize];
            im = new double[fftSize];
            mag = new double[fftSize / 2];
        }

        void process(float[] x) {
            if (rms(x, 0, frame) < SILENCE_RMS) return;
            for (int i = 0; i < frame; i++) re[i] = x[i] * window[i];
            java.util.Arrays.fill(re, frame, fftSize, 0);
            java.util.Arrays.fill(im, 0);
            fft(re, im);

            int kMin = (int) Math.ceil(FMIN * fftSize / sr);
            int kMax = (int) Math.min(fftSize / 2 - 2, FMAX * fftSize / sr);
            double max = 0;
            for (int k = kMin - 1; k <= kMax + 1; k++) {
                mag[k] = Math.hypot(re[k], im[k]);
                if (mag[k] > max) max = mag[k];
            }
            if (max <= 0) return;
            double thr = max * 0.05; // -26 dB, above Hann sidelobes

            for (int k = kMin; k <= kMax; k++) {
                double m = mag[k];
                if (m <= thr || m <= mag[k - 1] || m < mag[k + 1]) continue;
                double a = Math.log(mag[k - 1]), b = Math.log(m), c = Math.log(mag[k + 1]);
                double denom = a - 2 * b + c;
                double p = denom != 0 ? 0.5 * (a - c) / denom : 0;
                double f = (k + p) * sr / fftSize;
                double midi = 69 + 12 * Math.log(f / 440) / Math.log(2);
                double dev = midi - Math.round(midi);
                double w = m / max;
                sumRe += w * Math.cos(2 * Math.PI * dev);
                sumIm += w * Math.sin(2 * Math.PI * dev);
                sumW += w;
                int bin = (int) Math.min(HIST_BINS - 1, Math.max(0, (dev + 0.5) * HIST_BINS));
                hist[bin] += w;
            }
            framesUsed++;
        }

        double cents() { return Math.atan2(sumIm, sumRe) / (2 * Math.PI) * 100; }
        double confidence() { return sumW > 0 ? Math.hypot(sumRe, sumIm) / sumW : 0; }
        double a4() { return 440 * Math.pow(2, cents() / 1200); }
    }
}
