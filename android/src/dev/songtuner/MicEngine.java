package dev.songtuner;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/** Reads the mic on a background thread and hands out a sliding window of samples. */
final class MicEngine {
    interface Listener {
        /** Called on the mic thread every HOP samples with the most recent WINDOW samples. */
        void onAudio(float[] window, int sampleRate);

        /** Called on the mic thread if the mic could not be opened or stopped delivering audio. */
        void onMicError();
    }

    static final int WINDOW = 8192, HOP = 2048;

    private final AudioManager audioManager;
    private volatile boolean running;
    private Thread thread;

    MicEngine(AudioManager audioManager) {
        this.audioManager = audioManager;
    }

    boolean isRunning() {
        return running;
    }

    void start(final Listener listener) {
        stop();
        running = true;
        thread = new Thread(() -> run(listener), "mic");
        thread.start();
    }

    void stop() {
        running = false;
        if (thread != null) {
            try { thread.join(500); } catch (InterruptedException ignored) {}
            thread = null;
        }
    }

    private void run(Listener listener) {
        // UNPROCESSED skips the phone's voice processing (noise suppression, AGC) where supported.
        boolean raw = "true".equals(audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
        int source = raw ? MediaRecorder.AudioSource.UNPROCESSED : MediaRecorder.AudioSource.VOICE_RECOGNITION;
        AudioRecord rec = null;
        int sr = 0;
        for (int rate : new int[] {48000, 44100}) {
            int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT);
            if (min <= 0) continue;
            try {
                rec = new AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
                        Math.max(min, HOP * 4 * 4));
            } catch (SecurityException | IllegalArgumentException e) {
                rec = null;
            }
            if (rec != null && rec.getState() == AudioRecord.STATE_INITIALIZED) { sr = rate; break; }
            if (rec != null) { rec.release(); rec = null; }
        }
        if (rec == null) { running = false; listener.onMicError(); return; }

        float[] hop = new float[HOP];
        float[] window = new float[WINDOW];
        rec.startRecording();
        try {
            while (running) {
                int got = 0;
                while (got < HOP && running) {
                    int n = rec.read(hop, got, HOP - got, AudioRecord.READ_BLOCKING);
                    if (n < 0) { running = false; listener.onMicError(); break; }
                    got += n;
                }
                if (!running) break;
                System.arraycopy(window, HOP, window, 0, WINDOW - HOP);
                System.arraycopy(hop, 0, window, WINDOW - HOP, HOP);
                listener.onAudio(window, sr);
            }
        } finally {
            rec.stop();
            rec.release();
        }
    }
}
