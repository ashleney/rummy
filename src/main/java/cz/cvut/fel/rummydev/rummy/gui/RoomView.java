package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import cz.cvut.fel.rummydev.rummy.core.User;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public class RoomView extends VBox {
    private final Label roomHeaderLabel;
    private final ListView<String> playersList;
    private final Label currentPresetLabel;
    private final VBox playersPane;
    private final VBox rulesPane;

    private final ComboBox<RoomSettings.RummyVariant> presetComboBox;
    private final Button applyPresetButton;
    private final Button applyRulesButton;
    private final Button readyButton;

    private final TextField roundCountField;
    private final TextField deckCountField;
    private final TextField jokerCountField;
    private final TextField cardsPerPlayerField;
    private final TextField seedField;
    private final CheckBox canDrawFromDiscardField;
    private final CheckBox mustUseDrawnDiscardField;
    private final CheckBox canReuseJokerField;
    private final TextField minInitialMeldPointsField;
    private final CheckBox requirePureSequenceField;
    private final TextField requiredSequencesField;
    private final TextField requiredPureSequencesField;
    private final CheckBox mustDiscardToWinField;

    private final ObservableList<String> displayPlayers = FXCollections.observableArrayList();
    private Consumer<RoomSettings.RummyVariant> onApplyPreset;
    private Consumer<RoomSettings> onApplyRules;
    private Runnable onReady;

    /** Creates the lobby room view with player list, rule controls, and ready action. */
    public RoomView() {
        super(12);

        roomHeaderLabel = new Label("Room UI");

        Label listLabel = new Label("Present players");
        playersList = new ListView<>(displayPlayers);
        playersList.setFixedCellSize(26);
        playersList.setPrefHeight(320);
        playersList.setMinHeight(260);
        playersList.setMaxHeight(Double.MAX_VALUE);

        playersPane = new VBox(8, listLabel, playersList);
        playersPane.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(playersList, Priority.ALWAYS);
        playersPane.setPrefWidth(260);
        playersPane.setMinWidth(240);
        playersPane.setMaxWidth(340);

        Label rulesLabel = new Label("Rules");
        currentPresetLabel = new Label("Current preset: Custom");

        Label selectPresetLabel = new Label("Select preset variation");
        presetComboBox = new ComboBox<>();
        presetComboBox.getItems().setAll(RoomSettings.RummyVariant.values());
        presetComboBox.getSelectionModel().select(RoomSettings.RummyVariant.SCALA_40);
        applyPresetButton = new Button("Apply Preset");
        applyPresetButton.setOnAction(event -> {
            if (onApplyPreset != null && presetComboBox.getValue() != null) {
                onApplyPreset.accept(presetComboBox.getValue());
            }
        });

        HBox presetRow = new HBox(8, presetComboBox, applyPresetButton);
        HBox.setHgrow(presetComboBox, Priority.ALWAYS);

        GridPane form = new GridPane();
        form.setHgap(8);
        form.setVgap(6);
        form.setPadding(new Insets(8));
        form.setStyle("-fx-border-color: -fx-box-border; -fx-border-radius: 4; -fx-background-color: transparent;");

        int row = 0;
        roundCountField = addIntField(form, row++, "Rounds");
        deckCountField = addIntField(form, row++, "Decks");
        jokerCountField = addIntField(form, row++, "Jokers");
        cardsPerPlayerField = addIntField(form, row++, "Cards per player");
        seedField = addIntField(form, row++, "Seed (optional)");
        canDrawFromDiscardField = addCheckField(form, row++, "Draw from discard");
        mustUseDrawnDiscardField = addCheckField(form, row++, "Must use drawn discard");
        canReuseJokerField = addCheckField(form, row++, "Can reuse joker");
        minInitialMeldPointsField = addIntField(form, row++, "Min initial meld points");
        requirePureSequenceField = addCheckField(form, row++, "Require pure sequence");
        requiredSequencesField = addIntField(form, row++, "Required sequences");
        requiredPureSequencesField = addIntField(form, row++, "Required pure sequences");
        mustDiscardToWinField = addCheckField(form, row++, "Must discard to win");

        applyRulesButton = new Button("Apply Rules");
        applyRulesButton.setOnAction(event -> {
            if (onApplyRules != null) {
                RoomSettings parsed = parseRoomSettings();
                if (parsed != null) {
                    onApplyRules.accept(parsed);
                }
            }
        });

        readyButton = new Button("Ready");
        readyButton.setOnAction(event -> {
            readyButton.setDisable(true);
            if (onReady != null) {
                onReady.run();
            }
        });

            rulesPane = new VBox(8,
                rulesLabel,
                currentPresetLabel,
                selectPresetLabel,
                presetRow,
                form,
                new HBox(8, applyRulesButton, readyButton)
            );
            rulesPane.setAlignment(Pos.TOP_LEFT);
            VBox.setVgrow(form, Priority.ALWAYS);
            rulesPane.setPrefWidth(360);
            rulesPane.setMinWidth(340);
            rulesPane.setMaxWidth(Double.MAX_VALUE);

            HBox content = new HBox(18, playersPane, rulesPane);
            HBox.setHgrow(rulesPane, Priority.ALWAYS);

            getChildren().addAll(
                roomHeaderLabel,
                content
        );
            setStyle("-fx-padding: 16;");
            setMinWidth(700);
    }

    /** Sets callback for applying a preset variant. */
    public void setOnApplyPreset(Consumer<RoomSettings.RummyVariant> onApplyPreset) {
        this.onApplyPreset = onApplyPreset;
    }

    /** Sets callback for applying manually edited room settings. */
    public void setOnApplyRules(Consumer<RoomSettings> onApplyRules) {
        this.onApplyRules = onApplyRules;
    }

    /** Sets callback for ready button action. */
    public void setOnReady(Runnable onReady) {
        this.onReady = onReady;
    }

    /** Sets header text shown at top of room view. */
    public void setHeader(String header) {
        roomHeaderLabel.setText(header);
    }

    /** Sets textual label for currently active rules preset. */
    public void setCurrentPresetText(String text) {
        currentPresetLabel.setText(text);
    }

    /** Enables or disables host-editable rule controls. */
    public void setRuleControlsEditable(boolean editable) {
        presetComboBox.setDisable(false);
        applyPresetButton.setDisable(false);
        applyRulesButton.setDisable(false);

        presetComboBox.setMouseTransparent(!editable);
        applyPresetButton.setMouseTransparent(!editable);
        applyRulesButton.setMouseTransparent(!editable);
        presetComboBox.setFocusTraversable(editable);
        applyPresetButton.setFocusTraversable(editable);
        applyRulesButton.setFocusTraversable(editable);

        roundCountField.setEditable(editable);
        deckCountField.setEditable(editable);
        jokerCountField.setEditable(editable);
        cardsPerPlayerField.setEditable(editable);
        seedField.setEditable(editable);
        roundCountField.setMouseTransparent(!editable);
        deckCountField.setMouseTransparent(!editable);
        jokerCountField.setMouseTransparent(!editable);
        cardsPerPlayerField.setMouseTransparent(!editable);
        seedField.setMouseTransparent(!editable);
        roundCountField.setFocusTraversable(editable);
        deckCountField.setFocusTraversable(editable);
        jokerCountField.setFocusTraversable(editable);
        cardsPerPlayerField.setFocusTraversable(editable);
        seedField.setFocusTraversable(editable);

        canDrawFromDiscardField.setDisable(false);
        mustUseDrawnDiscardField.setDisable(false);
        canReuseJokerField.setDisable(false);
        minInitialMeldPointsField.setEditable(editable);
        requirePureSequenceField.setDisable(false);
        requiredSequencesField.setEditable(editable);
        requiredPureSequencesField.setEditable(editable);
        mustDiscardToWinField.setDisable(false);

        canDrawFromDiscardField.setMouseTransparent(!editable);
        mustUseDrawnDiscardField.setMouseTransparent(!editable);
        canReuseJokerField.setMouseTransparent(!editable);
        requirePureSequenceField.setMouseTransparent(!editable);
        mustDiscardToWinField.setMouseTransparent(!editable);
        minInitialMeldPointsField.setMouseTransparent(!editable);
        requiredSequencesField.setMouseTransparent(!editable);
        requiredPureSequencesField.setMouseTransparent(!editable);

        canDrawFromDiscardField.setFocusTraversable(editable);
        mustUseDrawnDiscardField.setFocusTraversable(editable);
        canReuseJokerField.setFocusTraversable(editable);
        requirePureSequenceField.setFocusTraversable(editable);
        mustDiscardToWinField.setFocusTraversable(editable);
        minInitialMeldPointsField.setFocusTraversable(editable);
        requiredSequencesField.setFocusTraversable(editable);
        requiredPureSequencesField.setFocusTraversable(editable);

    }

    /** Renders room players, readiness, and settings snapshot for the current endpoint/user. */
    public void renderRoom(Event.AnnounceRoom room, String endpoint, String currentUsername, RummyGameModel gameModel) {
        if (room == null) {
            displayPlayers.clear();
            setHeader("Room UI");
            setCurrentPresetText("Current preset: Custom");
            setRuleControlsEditable(false);
            readyButton.setVisible(true);
            readyButton.setManaged(true);
            readyButton.setDisable(true);
            return;
        }

        List<String> rows = new ArrayList<>();
        User[] players = room.players();
        for (int i = 0; i < players.length; i++) {
            User user = players[i];
            String hostMarker = i == 0 ? " [HOST]" : "";
            String readyMarker = gameModel != null && gameModel.isPlayerReady(user.username()) ? " [READY]" : "";
            rows.add(user.username() + " (" + user.ipAddress() + ")" + hostMarker + readyMarker);
        }
        displayPlayers.setAll(rows);

        RoomSettings settings = room.settings();
        Optional<RoomSettings.RummyVariant> preset = settings == null ? Optional.empty() : settings.matchingPresetVariation();
        String presetText = preset.map(RoomSettings::variationDisplayName).orElse("Custom");
        setCurrentPresetText("Current preset: " + presetText);
        populateFromSettings(settings);

        boolean host = players.length > 0
                && currentUsername != null
                && currentUsername.equals(players[0].username());
        setRuleControlsEditable(host);

        // Ready button for all players
        boolean canStart = players.length >= 2;
        readyButton.setVisible(true);
        readyButton.setManaged(true);
        if (!canStart) {
            readyButton.setDisable(true);
            readyButton.setText("Ready (waiting for " + (2 - players.length) + " more)");
        } else {
            readyButton.setDisable(false);
            readyButton.setText("Ready");
        }

        if (endpoint == null || endpoint.isBlank()) {
            setHeader("Room UI");
        } else {
            setHeader("Room UI (" + endpoint + ")");
        }
    }

    /** Populates editable controls from a settings object. */
    public void populateFromSettings(RoomSettings settings) {
        if (settings == null) {
            return;
        }
        roundCountField.setText(Integer.toString(settings.roundCount()));
        deckCountField.setText(Integer.toString(settings.deckCount()));
        jokerCountField.setText(Integer.toString(settings.jokerCount()));
        cardsPerPlayerField.setText(Integer.toString(settings.cardsPerPlayer()));
        seedField.setText(settings.seed() == null ? "" : Integer.toString(settings.seed()));
        canDrawFromDiscardField.setSelected(settings.canDrawFromDiscardPile());
        mustUseDrawnDiscardField.setSelected(settings.mustUseDrawnDiscard());
        canReuseJokerField.setSelected(settings.canReuseJoker());
        minInitialMeldPointsField.setText(Integer.toString(settings.minInitialMeldPoints()));
        requirePureSequenceField.setSelected(settings.requirePureSequence());
        requiredSequencesField.setText(Integer.toString(settings.requiredSequences()));
        requiredPureSequencesField.setText(Integer.toString(settings.requiredPureSequences()));
        mustDiscardToWinField.setSelected(settings.mustDiscardToWin());
        settings.matchingPresetVariation().ifPresent(variant -> presetComboBox.getSelectionModel().select(variant));
    }

    private RoomSettings parseRoomSettings() {
        try {
            Integer seed = seedField.getText().trim().isEmpty() ? null : Integer.parseInt(seedField.getText().trim());
            return new RoomSettings(
                    Integer.parseInt(roundCountField.getText().trim()),
                    Integer.parseInt(deckCountField.getText().trim()),
                    Integer.parseInt(jokerCountField.getText().trim()),
                    Integer.parseInt(cardsPerPlayerField.getText().trim()),
                    seed,
                    canDrawFromDiscardField.isSelected(),
                    mustUseDrawnDiscardField.isSelected(),
                    canReuseJokerField.isSelected(),
                    Integer.parseInt(minInitialMeldPointsField.getText().trim()),
                    requirePureSequenceField.isSelected(),
                    Integer.parseInt(requiredSequencesField.getText().trim()),
                    Integer.parseInt(requiredPureSequencesField.getText().trim()),
                    mustDiscardToWinField.isSelected()
            );
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static TextField addIntField(GridPane form, int row, String labelText) {
        Label label = new Label(labelText);
        TextField field = new TextField();
        field.setPrefColumnCount(10);
        form.add(label, 0, row);
        form.add(field, 1, row);
        return field;
    }

    private static CheckBox addCheckField(GridPane form, int row, String labelText) {
        Label label = new Label(labelText);
        CheckBox field = new CheckBox();
        form.add(label, 0, row);
        form.add(field, 1, row);
        return field;
    }
}
