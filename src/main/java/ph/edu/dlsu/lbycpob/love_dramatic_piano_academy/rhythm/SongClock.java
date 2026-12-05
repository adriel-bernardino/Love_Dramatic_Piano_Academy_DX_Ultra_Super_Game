package ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.rhythm;

import java.util.function.LongSupplier;

/**
 * The single source of truth for "what second of the song is it right now?" in the rhythm game.
 *
 * Why this exists: the old engine started a wall-clock timer (System.nanoTime) at the moment it asked for the
 * music, but the music only really starts once the media engine has loaded and begun decoding it, so the
 * beatmap ran ahead of (or behind) the audio by an unpredictable amount. Beatmaps had to be hand-shifted to
 * hide that, so they were never exactly "in sync" with the real song.
 *
 * This clock follows the audio's own playback position instead:
 *  1. LEAD_IN        - (only if the first note is too early to fall in time) counts up from a negative time.
 *  2. AWAITING_AUDIO - the song has been told to start; the clock holds at 0.0 until the audio is really playing.
 *  3. SYNCED         - time = audio position. Between audio position updates (which can be coarse) it is
 *                      interpolated with the wall clock, then gently pulled back to the audio value.
 *  4. FALLBACK       - audio never started (missing/corrupt file): run on the wall clock so the game still ends.
 *
 * A beatmap whose timestamps match the audio file therefore needs no manual offset.
 */
public final class SongClock {

    /** What the clock needs from the audio side; implemented by GlobalAudioManager in the game. */
    public interface AudioSource {
        void start();
        boolean isPlaying();
        boolean hasFailed();
        double positionSeconds();
        double playbackRate();
    }

    public enum Phase { IDLE, LEAD_IN, AWAITING_AUDIO, SYNCED, FALLBACK }

    /** Position errors bigger than this are treated as a seek/stall and snapped to immediately. */
    private static final double SNAP_THRESHOLD_SECONDS = 0.080;
    /** For smaller errors, how much of the error is corrected per fresh audio reading. */
    private static final double SLEW = 0.15;
    /** How long to wait for the audio to start before giving up and using the wall clock. */
    private static final double AUDIO_START_TIMEOUT_SECONDS = 4.0;

    private final AudioSource audio;
    private final LongSupplier nanoClock;

    private Phase phase = Phase.IDLE;
    private double leadInSeconds;
    private long beginNanos;
    private long awaitNanos;

    private long anchorNanos;
    private double anchorSong;
    private double lastAudioReading = Double.NaN;
    private double lastReturned;

    public SongClock(AudioSource audio) {
        this(audio, System::nanoTime);
    }

    SongClock(AudioSource audio, LongSupplier nanoClock) {
        this.audio = audio;
        this.nanoClock = nanoClock;
    }

    /** Starts the clock. The song itself starts when the clock reaches 0.0 (after leadInSeconds). */
    public void begin(double leadInSeconds) {
        this.leadInSeconds = Math.max(0, leadInSeconds);
        this.beginNanos = nanoClock.getAsLong();
        this.lastAudioReading = Double.NaN;
        this.lastReturned = -this.leadInSeconds;
        this.phase = Phase.LEAD_IN;
        advanceFromLeadInIfDone(beginNanos);
    }

    public Phase getPhase() {
        return phase;
    }

    /** Current song time in seconds. Negative during the lead-in. Never runs backwards (except on a snap). */
    public double now() {
        long t = nanoClock.getAsLong();
        double result;
        switch (phase) {
            case LEAD_IN:
                advanceFromLeadInIfDone(t);
                result = phase == Phase.LEAD_IN ? (t - beginNanos) / 1e9 - leadInSeconds : 0.0;
                break;
            case AWAITING_AUDIO:
                result = awaitAudio(t);
                break;
            case SYNCED:
                result = followAudio(t);
                break;
            case FALLBACK:
                result = (t - anchorNanos) / 1e9 + anchorSong;
                break;
            default:
                result = 0.0;
        }
        lastReturned = result;
        return result;
    }

    private void advanceFromLeadInIfDone(long t) {
        if (phase == Phase.LEAD_IN && (t - beginNanos) / 1e9 >= leadInSeconds) {
            audio.start();
            awaitNanos = t;
            phase = Phase.AWAITING_AUDIO;
        }
    }

    private double awaitAudio(long t) {
        double position = audio.positionSeconds();
        // position > 0 matters: status flips to PLAYING slightly before the first sample is actually played
        if (audio.isPlaying() && position > 0) {
            anchorSong = position;
            anchorNanos = t;
            lastAudioReading = position;
            phase = Phase.SYNCED;
            return position;
        }
        boolean timedOut = (t - awaitNanos) / 1e9 > AUDIO_START_TIMEOUT_SECONDS;
        if (audio.hasFailed() || timedOut) {
            System.err.println("SongClock: audio did not start; running the beatmap on the wall clock.");
            anchorSong = 0.0;
            anchorNanos = t;
            phase = Phase.FALLBACK;
        }
        return 0.0;
    }

    private double followAudio(long t) {
        double rate = audio.playbackRate();
        double reading = audio.positionSeconds();
        double predicted = anchorSong + (t - anchorNanos) / 1e9 * rate;

        if (reading != lastAudioReading) {          // a fresh audio position sample
            lastAudioReading = reading;
            double error = reading - predicted;
            if (Math.abs(error) > SNAP_THRESHOLD_SECONDS) {
                anchorSong = reading;               // seek / stall / big hitch: trust the audio completely
                anchorNanos = t;
                return reading;
            }
            anchorSong += error * SLEW;             // small error: nudge, do not jump
            predicted = anchorSong + (t - anchorNanos) / 1e9 * rate;
        }
        return Math.max(predicted, lastReturned);   // interpolated time must never step backwards
    }
}
