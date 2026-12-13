package dev.songtuner;

final class Theme {
    private Theme() {}

    static final int BG = 0xff141413;
    static final int CARD = 0xff1e1e1c;
    static final int TEXT = 0xffececea;
    static final int MUTED = 0xff9a9a94;
    static final int TRACK = 0xff2a2a27;
    static final int OFF = 0xff3a3a36;
    static final int ACCENT = 0xff6b9cf0;
    static final int GOOD = 0xff3ccf7a;
    static final int WARN = 0xfff0a33a;
    static final int BAD = 0xfff07070;
    static final int DARK_TEXT = 0xff1a1a18;

    /** Translucent colors that read on any of the tints below. */
    static final int SOFT = 0x99ffffff;
    static final int FAINT = 0x40ffffff;
    static final int SHADE = 0x4d000000;

    /** Tune-tab background gradients (top, bottom) per tuning state. */
    static final int[] TINT_IDLE = {0xff1a1a18, 0xff141413};
    static final int[] TINT_GOOD = {0xff11301f, 0xff0d2418};
    static final int[] TINT_WARN = {0xff33280f, 0xff211a0b};
    static final int[] TINT_BAD = {0xff3a1616, 0xff261010};
}
