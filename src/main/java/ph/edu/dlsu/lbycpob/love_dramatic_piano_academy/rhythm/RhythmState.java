package ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.rhythm;

import com.almasb.fxgl.dsl.FXGL;
import com.almasb.fxgl.entity.SpawnData;
import com.almasb.fxgl.input.UserAction;
import com.almasb.fxgl.time.TimerAction;
import javafx.animation.AnimationTimer;
import javafx.scene.control.Button;
import javafx.scene.input.KeyCode;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.util.Duration;
import javafx.scene.effect.DropShadow;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.core.CoreSceneManager;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.core.GlobalAudioManager;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class RhythmState {

    private final CoreSceneManager sceneManager;
    private final GlobalAudioManager audioManager;

    private Text subText;
    private Button skipBtn;
    private TimerAction autoReturnTimer;
    private int storedResumeLine;

    private final PianoKeyOverlay pianoKeyOverlay;
    private KeyboardMapping keyboardMapping;
    private BeatMapParser beatMapParser;

    private final List<NoteComponent> noteComponents = new ArrayList<>();
    private  List<BeatMapParser.NoteData> beatmapNotes;
    private AnimationTimer noteMovement;
    private SongClock songClock;
    private double finalTimestamp;
    private int nextBeatmapIndex = 0;

    // Understand: per-run stats, reported to the story afterwards through RhythmResults
    private int hitCount;
    private int missCount;
    private int totalNoteCount;
    private int peakNotesOnScreen;
    private long hitCheckNanos;
    private long hitCheckCalls;
    private long missScanNanos;
    private long missScanFrames;
    private boolean runFinished;

    // Understand: Immortal mode (toggled from the main menu) lets Maestro's Gauntlet be played to the very end:
    // misses are still counted and shown, but they no longer cost lives, so the song never ends in a game over.
    private static boolean immortalMode = false;
    private boolean immortalRun = false;
    private Text immortalLabel;

    public static void setImmortalMode(boolean enabled) { immortalMode = enabled; }
    public static boolean isImmortalMode() { return immortalMode; }

    private static final int MAX_LIVES = 10;
    private int lives = MAX_LIVES;
    private Line targetLine;
    private final List<Rectangle> lifeIndicators = new ArrayList<>();
    private Text songTitle;
    private Text countdownText;

    public RhythmState(CoreSceneManager sceneManager) {
        this.sceneManager = sceneManager;
        this.audioManager = GlobalAudioManager.getInstance();
        pianoKeyOverlay = new PianoKeyOverlay();
    }
    public void start(List<String> dialogueLines, int resumeLineIndex, String songTrack) {
        boolean isRushE = songTrack.toLowerCase().contains("rush e");
        immortalRun = immortalMode && isRushE;   // Decision: only the Gauntlet (Rush E) is affected
        FXGL.spawn("background", new SpawnData(0, 0).put("imageName",
                isRushE ? "Rhythmbgs/rhythmSolo.png" : "Rhythmbgs/rhythmPsalm.png"));
        pianoKeyOverlay.activate();
        double targetY = NoteComponent.targetY;
        targetLine = new Line(FXGL.getAppWidth() * 0.515, targetY, FXGL.getAppWidth() * 0.925, targetY);
        targetLine.setStroke(Color.BLACK);
        targetLine.setStrokeWidth(3);
        FXGL.addUINode(targetLine);
        this.storedResumeLine = resumeLineIndex;
        lives = MAX_LIVES;
        clearLifeDisplay();
        createLifeDisplay();
        showImmortalLabel();
        keyboardMapping = new KeyboardMapping();
        beatMapParser = new BeatMapParser();
        String songTitleText;
        if (isRushE) {
            beatMapParser.loadBeatMap("beatmap_rush_e");
            songTitleText = "Rush E by Sheet Music Boss";
        } else if (songTrack.contains("Intro")) {
            beatMapParser.loadBeatMap("beatmap_part1");
            songTitleText = "Because by The Beatles";
        } else {
            beatMapParser.loadBeatMap("beatmap_part2");
            songTitleText = "Lich Mich Im Arsch";
        }
        beatmapNotes = beatMapParser.getNoteData();
        if (beatmapNotes.isEmpty()) {
            System.err.println("Beatmap contains no notes.");
            finishDummyRhythm();
            return;
        }
        showSongTitle(songTitleText);
        nextBeatmapIndex = 0;
        resetRunStats();
        // Understand: a chapter may already have started this song when its [AUDIO] tag was processed, which is
        // what used to put the audio seconds ahead of the beatmap. Always silence it and load the track paused:
        // the song and the map are started together, from 0:00, by the SongClock after the countdown.
        audioManager.prepareTrack(songTrack);
        startCountdown(songTrack);
    }

    private void resetRunStats() {
        hitCount = 0;
        missCount = 0;
        peakNotesOnScreen = 0;
        hitCheckNanos = 0;
        hitCheckCalls = 0;
        missScanNanos = 0;
        missScanFrames = 0;
        runFinished = false;
        totalNoteCount = 0;
        for (BeatMapParser.NoteData data : beatmapNotes) {
            totalNoteCount += data.getNotes().size();
        }
        finalTimestamp = beatmapNotes.get(beatmapNotes.size() - 1).getTimestamp();
    }

    // Understand: lets SongClock drive and read the one shared MediaPlayer without knowing about JavaFX
    private SongClock.AudioSource audioSource() {
        return new SongClock.AudioSource() {
            @Override public void start() { audioManager.startPreparedTrack(); }
            @Override public boolean isPlaying() { return audioManager.isMusicPlaying(); }
            @Override public boolean hasFailed() { return audioManager.hasMusicFailed(); }
            @Override public double positionSeconds() { return audioManager.getCurrentTimestampSeconds(); }
            @Override public double playbackRate() { return audioManager.getPlaybackSpeed(); }
        };
    }
    private void startCountdown(String songTrack) {
        FXGL.getGameTimer().runOnceAfter(() -> {
            countdownText = new Text("3");
            countdownText.setFont(Font.font("Arial", FontWeight.EXTRA_BOLD, 64));
            countdownText.setFill(Color.WHITE);
            countdownText.setTranslateX(FXGL.getAppWidth() * 0.48);
            countdownText.setTranslateY(FXGL.getAppHeight() * 0.50);
            FXGL.addUINode(countdownText);
        }, Duration.seconds(2));
        FXGL.getGameTimer().runOnceAfter(() -> {
            if (countdownText != null) {
                countdownText.setText("2");
            }
        }, Duration.seconds(3));
        FXGL.getGameTimer().runOnceAfter(() -> {
            if (countdownText != null) {
                countdownText.setText("1");
            }
        }, Duration.seconds(4));
        FXGL.getGameTimer().runOnceAfter(() -> {
            if (countdownText != null) {
                FXGL.removeUINode(countdownText);
                countdownText = null;
            }
            if (songTitle != null) {
                FXGL.removeUINode(songTitle);
                songTitle = null;
            }
            startRhythmGame(songTrack);
        }, Duration.seconds(5));
    }
    private Rectangle songTitleBackground;
    private void showSongTitle(String title) {
            songTitleBackground = new Rectangle(FXGL.getAppWidth() * 0.60, FXGL.getAppHeight() * 0.14);
            songTitleBackground.setFill(Color.rgb(255, 255, 255, 0.40));
            songTitleBackground.setArcWidth(25);
            songTitleBackground.setArcHeight(25);
            songTitleBackground.setTranslateX((FXGL.getAppWidth() - songTitleBackground.getWidth()) / 2);
            songTitleBackground.setTranslateY(FXGL.getAppHeight()* 0.41);
            songTitle = new Text(title);
            songTitle.setFont(Font.font("Open Sans", FontWeight.BOLD, 48));
            songTitle.setFill(Color.BLACK);
            DropShadow shadow = new DropShadow();
            shadow.setRadius(10);
            shadow.setSpread(0.15);
            shadow.setColor(Color.rgb(0, 0, 0, 0.35));
            songTitle.setEffect(shadow);
            songTitle.setTranslateX((FXGL.getAppWidth() - songTitle.getLayoutBounds().getWidth()) / 2);
            songTitle.setTranslateY(FXGL.getAppHeight() * 0.50);
            FXGL.addUINode(songTitleBackground);
            FXGL.addUINode(songTitle);
            FXGL.getGameTimer().runOnceAfter(() -> {
                if (songTitle != null) {
                    FXGL.removeUINode(songTitle);
                    songTitle = null;
                }
                if (songTitleBackground != null) {
                    FXGL.removeUINode(songTitleBackground);
                    songTitleBackground = null;
                }
            }, Duration.seconds(2));
        }
    private void startRhythmGame(String songTrack) {
        // Understand: if the first note is earlier than its fall time, give the notes a head start by delaying the
        // song, so even a note at 0:00 still falls the full distance. Maps like Rush E need no lead-in (0).
        double leadIn = Math.max(0, NoteComponent.defaultTravelTime - beatmapNotes.get(0).getTimestamp());
        songClock = new SongClock(audioSource());
        songClock.begin(leadIn);   // starts the audio at song-time 0 and follows it from then on
        noteMovement = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double currentTime = getCurrentTime();
                if (currentTime >= finalTimestamp + 1.0) {
                    finishDummyRhythm();
                    return;
                }
                KeyCode key = pianoKeyOverlay.consumeKeyPress();
                if (key != null) {
                    checkKeyPress(key);
                }
                // Understand: "while", not "if": after a frame hitch every note that is due spawns now, in order
                while (nextBeatmapIndex < beatmapNotes.size()) {
                    BeatMapParser.NoteData data = beatmapNotes.get(nextBeatmapIndex);
                    double travelTime = getTravelTime();
                    double spawnTime = data.getTimestamp() - travelTime;
                    if (currentTime < spawnTime) {
                        break;
                    }
                    List<String> notes = data.getNotes();
                    for (int i = 0; i < notes.size(); i++) {
                        String note = notes.get(i);
                        double noteTimestamp = data.getTimestamp();
                        if (data.getType() == BeatMapParser.NoteType.OCTAVE || data.getType() == BeatMapParser.NoteType.ARPEGGIO) {
                            noteTimestamp += i * NoteComponent.specialNoteInterval;
                        }
                        NoteComponent noteComponent = new NoteComponent(noteTimestamp, note, travelTime);
                        noteComponents.add(noteComponent);
                        FXGL.addUINode(noteComponent.getVisualNote());
                    }
                    nextBeatmapIndex++;
                }
                peakNotesOnScreen = Math.max(peakNotesOnScreen, noteComponents.size());
                long scanStart = System.nanoTime();
                Iterator<NoteComponent> iterator = noteComponents.iterator();
                while (iterator.hasNext()) {
                    NoteComponent note = iterator.next();
                    double travelTime = note.getTravelTime();
                    double spawnTime = note.getTimestamp() - travelTime;
                    double progress = (currentTime - spawnTime) / travelTime;
                    double startY = NoteComponent.spawnY;
                    double targetY = NoteComponent.targetY - NoteComponent.noteHeight / 2;
                    double currentY = startY + (targetY - startY) * progress;
                    note.setY(currentY);
                    double noteCenterY = note.getVisualNote().getY() + NoteComponent.noteHeight / 2;
                    if (noteCenterY > NoteComponent.missY) {
                        System.out.println("MISS: " + note.getNote());
                        showFeedback("MISS!", Color.RED
                        );
                        missCount++;
                        loseLife();
                        FXGL.removeUINode(note.getVisualNote());
                        iterator.remove();
                        if (lives <= 0) {
                            finishDummyRhythm();
                            return;
                        }
                    }
                }
                missScanNanos += System.nanoTime() - scanStart;
                missScanFrames++;
            }
        };
        noteMovement.start();
    }

    private void createLifeDisplay() {
        for (int i = 0; i < MAX_LIVES; i++) {
            Rectangle life = new Rectangle(FXGL.getAppWidth() * 0.015, FXGL.getAppHeight() * 0.025);
            life.setFill(Color.RED);
            life.setTranslateX(FXGL.getAppWidth() * 0.02 + i * FXGL.getAppWidth() * 0.02);
            life.setTranslateY(FXGL.getAppHeight() * 0.03);
            lifeIndicators.add(life);
            FXGL.addUINode(life);
        }
    }

    private void updateLifeDisplay() {
        for (int i = 0; i < lifeIndicators.size(); i++) {

            if (i < lives) {
                lifeIndicators.get(i).setOpacity(1);
            } else {
                lifeIndicators.get(i).setOpacity(0.2);
            }
        }
    }

    private void clearLifeDisplay() {
        for (Rectangle life : lifeIndicators) {
            FXGL.removeUINode(life);
        }
        lifeIndicators.clear();
    }
    private double getSongProgress(){
        double songDuration = beatmapNotes.get(beatmapNotes.size() - 1).getTimestamp();
        if (songDuration<=0){
            return 0;
        }
        double progress = getCurrentTime()/songDuration;
        return Math.max(0, Math.min(1, progress));
    }
    private double getTravelTime() {
        double progress = getSongProgress();
        return NoteComponent.defaultTravelTime + (NoteComponent.minTravelTime - NoteComponent.defaultTravelTime) * progress;
    }
    // Understand: song time now comes from the audio itself (see SongClock), not from a timer started at a guess
    private double getCurrentTime(){
        return songClock == null ? 0.0 : songClock.now();
    }
    private void clearNotes() {
        for (NoteComponent note : noteComponents) {
            FXGL.removeUINode(note.getVisualNote());
        }
        noteComponents.clear();
    }
    private void finishDummyRhythm() {
        publishResults();
        if (noteMovement != null) {
            noteMovement.stop();
            noteMovement = null;
        }
        if (autoReturnTimer != null) {
            autoReturnTimer.expire();
            autoReturnTimer = null;
        }
        clearNotes();
        if (pianoKeyOverlay != null) {
            pianoKeyOverlay.hide();
        }
        if (targetLine != null) {
            FXGL.removeUINode(targetLine);
            targetLine = null;
        }
        if (songTitle != null) {
            FXGL.removeUINode(songTitle);
            songTitle = null;
        }
        if (songTitleBackground != null) {
            FXGL.removeUINode(songTitleBackground);
            songTitleBackground = null;
        }
        clearLifeDisplay();
        removeImmortalLabel();
        sceneManager.switchToVisualNovelAtLine(storedResumeLine);
    }
    private void publishResults() {
        if (runFinished || beatmapNotes == null || beatmapNotes.isEmpty()) {
            return;
        }
        runFinished = true;
        RhythmResults.publish(new RhythmResults(
                lives > 0, immortalRun, hitCount, missCount, totalNoteCount, Math.max(lives, 0), MAX_LIVES, peakNotesOnScreen,
                hitCheckCalls == 0 ? 0 : hitCheckNanos / 1000.0 / hitCheckCalls,
                missScanFrames == 0 ? 0 : missScanNanos / 1000.0 / missScanFrames));
    }

    private void showImmortalLabel() {
        removeImmortalLabel();
        if (!immortalRun) return;
        immortalLabel = new Text("IMMORTAL MODE");
        immortalLabel.setFont(Font.font("Arial", FontWeight.BOLD, 28));
        immortalLabel.setFill(Color.GOLD);
        immortalLabel.setTranslateX(FXGL.getAppWidth() * 0.02);
        immortalLabel.setTranslateY(FXGL.getAppHeight() * 0.11);
        FXGL.addUINode(immortalLabel);
    }

    private void removeImmortalLabel() {
        if (immortalLabel != null) {
            FXGL.removeUINode(immortalLabel);
            immortalLabel = null;
        }
    }

    private void loseLife() {
        if (immortalRun) {
            return;   // misses are still counted by the caller; lives never drop, so there is no game over
        }
        lives--;
        System.out.println("LIFE LOST | Remaining: " + lives);
        updateLifeDisplay();
        if (lives <= 0) {
            System.out.println("GAME OVER");
        }
    }

    private void checkKeyPress(KeyCode key) {
        long checkStart = System.nanoTime();
        Iterator<NoteComponent> iterator = noteComponents.iterator();
        while (iterator.hasNext()) {NoteComponent note = iterator.next();double noteCenterY = note.getVisualNote().getY() + NoteComponent.noteHeight / 2;
            boolean hittable = Math.abs(noteCenterY - NoteComponent.targetY) <= NoteComponent.hitTolerance;
            if (hittable && keyboardMapping.matches(key, note.getNote())) {
                hitCheckNanos += System.nanoTime() - checkStart;
                hitCheckCalls++;
                hitCount++;
                System.out.println("HIT: " + note.getNote());
                showFeedback("HIT!", Color.LIMEGREEN);
                FXGL.removeUINode(note.getVisualNote());iterator.remove();
                return;
            }
        }
        hitCheckNanos += System.nanoTime() - checkStart;
        hitCheckCalls++;
    }

    public void cleanup() {
        if (noteMovement != null) {
            noteMovement.stop();
            noteMovement = null;
        }
        if (subText != null) {
            FXGL.removeUINode(subText);
            subText = null;
        }
        if (skipBtn != null) {
            FXGL.removeUINode(skipBtn);
            skipBtn = null;
        }
        if (autoReturnTimer != null) {
            autoReturnTimer.expire();
            autoReturnTimer = null;
        }
        clearNotes();
        if (pianoKeyOverlay != null) {
            pianoKeyOverlay.hide();
        }
        if (targetLine != null) {
            FXGL.removeUINode(targetLine);
            targetLine = null;
        }
        if (songTitle != null) {
            FXGL.removeUINode(songTitle);
            songTitle = null;if (songTitleBackground != null) {
                FXGL.removeUINode(songTitleBackground);
                songTitleBackground = null;
            }

        }
        clearLifeDisplay();
        removeImmortalLabel();
    }
    private void showFeedback(String message, Color color) {
        Text feedback = FXGL.getUIFactoryService().newText(message, 32);
        feedback.setFill(color);
        feedback.setTranslateX(FXGL.getAppWidth() * 0.45);
        feedback.setTranslateY(FXGL.getAppHeight() * 0.60);
        FXGL.addUINode(feedback);
        FXGL.getGameTimer().runOnceAfter(
                () -> FXGL.removeUINode(feedback),
                Duration.seconds(0.5)
        );
    }
}