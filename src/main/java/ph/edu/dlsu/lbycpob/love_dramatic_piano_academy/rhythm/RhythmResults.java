package ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.rhythm;

import java.util.Locale;

/**
 * What happened in the most recent rhythm run, so a story chapter can talk about it afterwards
 * (Maestro's Gauntlet uses it for the [BENCHMARK_RESULTS] line). The timings are measured around the
 * current list-scanning engine with System.nanoTime(), so they are real numbers, not canned text.
 */
public final class RhythmResults {

    private static RhythmResults last;

    private final boolean cleared;
    private final boolean immortal;
    private final int hits;
    private final int misses;
    private final int totalNotes;
    private final int livesLeft;
    private final int maxLives;
    private final int peakNotesOnScreen;
    private final double avgHitCheckMicros;
    private final double avgMissScanMicros;

    public RhythmResults(boolean cleared, boolean immortal, int hits, int misses, int totalNotes, int livesLeft, int maxLives,
                         int peakNotesOnScreen, double avgHitCheckMicros, double avgMissScanMicros) {
        this.cleared = cleared;
        this.immortal = immortal;
        this.hits = hits;
        this.misses = misses;
        this.totalNotes = totalNotes;
        this.livesLeft = livesLeft;
        this.maxLives = maxLives;
        this.peakNotesOnScreen = peakNotesOnScreen;
        this.avgHitCheckMicros = avgHitCheckMicros;
        this.avgMissScanMicros = avgMissScanMicros;
    }

    public static void publish(RhythmResults results) {
        last = results;
    }

    /** The most recent run, or null if no rhythm song has been played this session. */
    public static RhythmResults getLast() {
        return last;
    }

    public boolean isCleared() {
        return cleared;
    }

    /** One short, dialogue-box-sized report. */
    public String summary() {
        double accuracy = totalNotes == 0 ? 0 : 100.0 * hits / totalNotes;
        return String.format(Locale.US,
                "%s Hits %d of %d notes (%.1f%%), %d missed, %d of %d lives left. "
                        + "My stopwatch says: key-press check %.1f \u00B5s, miss scan %.1f \u00B5s per frame, "
                        + "%d notes on screen at the busiest moment.",
                immortal ? "You played it to the end (immortal mode)." : cleared ? "You survived." : "You collapsed before the end.",
                hits, totalNotes, accuracy, misses, livesLeft, maxLives,
                avgHitCheckMicros, avgMissScanMicros, peakNotesOnScreen);
    }
}
