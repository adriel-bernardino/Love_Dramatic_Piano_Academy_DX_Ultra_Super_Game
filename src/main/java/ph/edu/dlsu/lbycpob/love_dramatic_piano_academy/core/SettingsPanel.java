package ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.core;

import com.almasb.fxgl.dsl.FXGL;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Slider;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.rhythm.RhythmState;
import ph.edu.dlsu.lbycpob.love_dramatic_piano_academy.shared.SoundEffect;

//understand: overlay for adjusting audio volume. reusable from any screen
public class SettingsPanel {

    private Rectangle dimOverlay;
    private VBox uiBox;

    public void show(Runnable onClose) {
        //understand: dims whatever is currently on screen behind the panel
        dimOverlay = new Rectangle(FXGL.getAppWidth(), FXGL.getAppHeight(), Color.color(0, 0, 0, 0.6));
        FXGL.addUINode(dimOverlay);

        Text title = new Text("Settings");
        title.setFont(Font.font("Palatino", FontWeight.BOLD, 24));
        title.setFill(Color.WHITE);

        Text musicLabel = new Text("Music Volume");
        musicLabel.setFill(Color.WHITE);
        Slider musicSlider = new Slider(0, 1, GlobalAudioManager.getInstance().getMusicVolume());
        musicSlider.valueProperty().addListener((obs, oldV, newV) ->
                GlobalAudioManager.getInstance().setMusicVolume(newV.doubleValue()));
        musicSlider.setOnMouseReleased(e -> GlobalAudioManager.getInstance().saveVolumeSettings());

        Text sfxLabel = new Text("SFX Volume");
        sfxLabel.setFill(Color.WHITE);
        Slider sfxSlider = new Slider(0, 1, GlobalAudioManager.getInstance().getSfxVolume());
        sfxSlider.valueProperty().addListener((obs, oldV, newV) ->
                GlobalAudioManager.getInstance().setSfxVolume(newV.doubleValue()));
        sfxSlider.setOnMouseReleased(e -> {
            //understand: sfx can't be heard just by moving the slider like music can, so play a sample sound and save on release
            GlobalAudioManager.getInstance().playSoundEffect(SoundEffect.LOAD_SUCCESS);
            GlobalAudioManager.getInstance().saveVolumeSettings();
        });

        //understand: Immortal Mode lets Maestro's Gauntlet be played to the end without losing lives; the button shows ON/OFF
        Button immortalBtn = FXGL.getUIFactoryService().newButton("");
        updateImmortalButton(immortalBtn);
        immortalBtn.setOnAction(e -> {
            GlobalAudioManager.getInstance().playSoundEffect(SoundEffect.BUTTON_CLICK);
            RhythmState.setImmortalMode(!RhythmState.isImmortalMode());
            updateImmortalButton(immortalBtn);
        });

        Button closeBtn = FXGL.getUIFactoryService().newButton("Close");
        closeBtn.setOnAction(e -> {
            GlobalAudioManager.getInstance().playSoundEffect(SoundEffect.BUTTON_CLICK);
            hide();
            if (onClose != null) onClose.run();
        });

        uiBox = new VBox(15, title, musicLabel, musicSlider, sfxLabel, sfxSlider, immortalBtn, closeBtn);
        uiBox.setAlignment(Pos.CENTER);
        uiBox.setTranslateX(FXGL.getAppWidth() / 2.0 - 150);
        uiBox.setTranslateY(FXGL.getAppHeight() / 2.0 - 150);

        FXGL.addUINode(uiBox);
    }

    //understand: text and colour both show the state: green = ON, grey = OFF
    private void updateImmortalButton(Button button) {
        boolean on = RhythmState.isImmortalMode();
        button.setText("Immortal Mode: " + (on ? "ON" : "OFF"));
        button.setStyle("-fx-background-color: " + (on ? "#2e9e4f" : "#6b6b6b") + ";"
                + "-fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5px; -fx-padding: 6px 18px;");
    }

    public void hide() {
        if (dimOverlay != null) FXGL.removeUINode(dimOverlay);
        if (uiBox != null) FXGL.removeUINode(uiBox);
        dimOverlay = null;
        uiBox = null;
    }
}