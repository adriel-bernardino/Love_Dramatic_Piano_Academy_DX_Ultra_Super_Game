package ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.vn;

import com.almasb.fxgl.dsl.FXGL;
import com.almasb.fxgl.entity.SpawnData;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.core.CoreSceneManager;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.rhythm.RhythmResults;

import java.util.ArrayList;
import java.util.List;

// Understand: Maestro's Gauntlet. Ms. Evil (the rival pianist) challenges Kepler to Rush E, the densest song in the game,
// then reads out how the run went. Script: assets/text/ChapterMaestro.txt. Chapter id 2, route 'M' in saves.
public class ChapterMaestro extends AbstractChapter {

    public static final int CHAPTER_ID = 2;
    public static final char ROUTE = 'M';

    // Understand: placeholder in the script that is replaced by the real numbers from the run that just ended
    private static final String RESULTS_TAG = "[BENCHMARK_RESULTS]";

    private final DialogueManager dialogueManager = new DialogueManager();
    private CharacterSprite rivalSprite;   // Ms. Evil
    private boolean isTransitioning = false;
    private boolean hasReachedEnd = false;

    public ChapterMaestro(CoreSceneManager sceneManager) {
        super(sceneManager);
        loadScript("ChapterMaestro.txt");
    }

    @Override
    public void start(int startingLine) {
        this.currentLineIndex = startingLine;
        this.lastCheckpointLine = startingLine;
        this.hasReachedEnd = false;

        dialogueManager.build(
                this::skipToNextEvent,
                () -> sceneManager.switchToSaveMenu(CHAPTER_ID, ROUTE, lastCheckpointLine),
                () -> sceneManager.switchToMainMenu(),
                this::advanceScript
        );

        // Understand: chapter spacing transition on entrance, same as the other chapters
        isTransitioning = true;
        dialogueManager.hide();
        performFadeTransition(
                null,
                () -> {
                    isTransitioning = false;
                    processCurrentLine();
                }
        );
    }

    // Understand: Skip jumps to the rhythm challenge or the end of the chapter, whichever comes first
    private void skipToNextEvent() {
        if (isTransitioning || hasReachedEnd) return;

        for (int i = currentLineIndex + 1; i < script.size(); i++) {
            String line = script.get(i);
            if (line.contains("rhythm_start") || line.contains("route_end")) {
                currentLineIndex = i;
                processCurrentLine();
                return;
            }
        }
    }

    private void cleanupUiOnly() {
        dialogueManager.cleanup();
        if (rivalSprite != null) {
            rivalSprite.destroy();
            rivalSprite = null;
        }
    }

    // Understand: Ms. Evil is the only character sprite in this chapter, so only SPRITE_1 is used
    private void processSprites(String line) {
        String spritePath = extractTag(line, "SPRITE_1");

        if (spritePath != null) {
            spritePath = spritePath.replace("textures/", "");

            if (rivalSprite == null) {
                rivalSprite = new CharacterSprite("MsEvil", spritePath, 200, -350);
                rivalSprite.setScale(0.75, 0.75);
                rivalSprite.popIn(500.0);
            } else {
                // Decision: reuse the sprite object when only her expression changes
                rivalSprite.setSprite(spritePath);
                rivalSprite.getEntity().setVisible(true);
            }
        } else if (rivalSprite != null) {
            rivalSprite.destroy();
            rivalSprite = null;
        }
    }

    @Override
    protected void advanceScript() {
        if (isTransitioning || hasReachedEnd) return;

        if (currentLineIndex < script.size() - 1) {
            currentLineIndex++;
            processCurrentLine();
        }
    }

    @Override
    protected void processCurrentLine() {
        String line = script.get(currentLineIndex);

        if (line.contains("[CHECKPOINT]")) {
            lastCheckpointLine = currentLineIndex;
        }

        if (isBlackScreen(line)) {
            isTransitioning = true;
            dialogueManager.hide();
            if (rivalSprite != null) {
                rivalSprite.getEntity().setVisible(false);
            }

            performFadeTransition(
                    () -> {
                        checkAndSetBackground(line);
                        checkAndPlayAudio(line);
                    },
                    () -> {
                        isTransitioning = false;
                        advanceScript();
                    }
            );
            return;
        }

        String eventType = extractTag(line, "EVENT_TYPE");
        boolean startsRhythm = "rhythm_start".equals(eventType);

        checkAndSetBackground(line);
        // Decision: never start the rhythm song from the story line. RhythmState loads it paused and starts it together
        // with the beatmap clock; starting it here is what used to put the audio ahead of the notes.
        if (!startsRhythm) {
            checkAndPlayAudio(line);
        }
        processSprites(line);
        dialogueManager.show();

        if (startsRhythm) {
            cleanupUiOnly();

            List<String> rhythmDialogue = new ArrayList<>();
            String[] parts = line.split("\\| ");
            for (int i = 1; i < parts.length; i++) {
                rhythmDialogue.add(parts[i].trim());
            }
            if (rhythmDialogue.isEmpty()) {
                rhythmDialogue.add("System: Rhythm sequence initiating...");
            }

            String audioTrack = extractTag(line, "AUDIO");
            audioTrack = audioTrack != null
                    ? audioTrack.replace("music/", "")
                    : "Sheet Music Boss - RUSH E.mp3";

            // Understand: after the song, the rhythm game resumes the story on the line right after this one
            sceneManager.switchToRhythmGame(rhythmDialogue, currentLineIndex + 1, audioTrack);
            return;

        } else if ("route_end".equals(eventType)) {
            isTransitioning = true;
            hasReachedEnd = true;
            dialogueManager.hide();

            performFadeTransition(
                    () -> {
                        if (rivalSprite != null) {
                            rivalSprite.destroy();
                            rivalSprite = null;
                        }
                        FXGL.spawn("background", new SpawnData(0, 0).put("imageName", "VNbgs/dialogueBG.png"));
                    },
                    () -> {
                        isTransitioning = false;
                        dialogueManager.show();
                        dialogueManager.setLine(
                                "System",
                                "Maestro's Gauntlet complete. Thank you for playing! Please use the buttons below to Save or Quit."
                        );
                    }
            );
            return;
        }

        String[] parts = line.split("\\| ");
        String dialogue = parts.length > 1 ? parts[1] : "";

        // Understand: swap the results placeholder for the numbers measured in the run that just ended
        if (dialogue.contains(RESULTS_TAG)) {
            dialogue = dialogue.replace(RESULTS_TAG, buildResultsText());
        }

        String speaker = dialogue.contains(":")
                ? dialogue.split(":", 2)[0]
                : "Narration";

        dialogueManager.setLine(speaker, dialogue);
    }

    private String buildResultsText() {
        RhythmResults results = RhythmResults.getLast();
        if (results == null) {
            // Understand: happens when the player loads a save made after the song, in a fresh session
            return "My stopwatch was not running for this recital. Play the Gauntlet again if you want numbers.";
        }
        return results.summary();
    }

    @Override
    public void cleanup() {
        cleanupUiOnly();
    }
}
