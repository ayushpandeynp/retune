package dev.songtuner;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Plays a short plucked reference tone. */
final class TonePlayer {
    private static final int SR = 44100;
    private AudioTrack track;

    void play(double freq) {
        stop();
        int n = (int) (SR * 2.5);
        short[] pcm = new short[n];
        double[] amps = {1, 0.5, 0.3, 0.15}; // a few harmonics so low strings are audible on phone speakers
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double s = 0;
            for (int h = 0; h < amps.length; h++) s += amps[h] * Math.sin(2 * Math.PI * freq * (h + 1) * t);
            double env = Math.min(1, t / 0.01) * Math.exp(-1.8 * t);
            pcm[i] = (short) (s / 1.95 * env * 0.8 * Short.MAX_VALUE);
        }
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SR)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(n * 2)
                .build();
        track.write(pcm, 0, n);
        track.play();
    }

    void stop() {
        if (track != null) {
            try { track.stop(); } catch (IllegalStateException ignored) {}
            track.release();
            track = null;
        }
    }
}
