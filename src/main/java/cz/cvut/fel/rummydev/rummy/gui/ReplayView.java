package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.State;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * Replay view for playing back recorded game events from a log file.
 * Shows game state at each event with playback controls.
 */
public class ReplayView extends BorderPane {
    private final List<Event> events;
    private final GameView gameView;
    private State currentState;
    private int currentEventIndex = 0;

    private final Label eventCounterLabel;
    private final Label eventDetailsLabel;
    private final Button nextButton;
    private final Button closeButton;

    /**
     * Creates a replay view for the given list of events.
     * Events should be in chronological order, starting from room/game start events.
     */
    public ReplayView(List<Event> events) {
        this.events = events;
        this.gameView = new GameView();

        eventCounterLabel = new Label("0 / " + events.size());
        eventDetailsLabel = new Label(events.isEmpty() ? "No replay loaded" : "Round ready");
        nextButton = new Button("Next");
        closeButton = new Button("Close Replay");

        nextButton.setOnAction(e -> stepForward());
        closeButton.setOnAction(e -> closeReplay());

        // Layout
        HBox controlBox = new HBox(10);
        controlBox.setPadding(new Insets(10));
        controlBox.setAlignment(Pos.CENTER_LEFT);
        controlBox.getChildren().addAll(
            nextButton,
            closeButton
        );

        VBox infoBox = new VBox(5);
        infoBox.setPadding(new Insets(10));
        infoBox.getChildren().addAll(
                eventCounterLabel,
                eventDetailsLabel
        );

        setTop(controlBox);
        setCenter(gameView);
        setBottom(infoBox);

        if (!events.isEmpty()) {
            currentEventIndex = 1;
            updateDisplay();
        }
    }

    /** Moves forward to the next event and updates display. */
    private void stepForward() {
        if (currentEventIndex < events.size()) {
            currentEventIndex++;
            updateDisplay();
        }
    }

    /** Updates the display to show the current event. */
    private void updateDisplay() {
        currentState = reconstructStateFromEvents(currentEventIndex);
        eventCounterLabel.setText(currentEventIndex + " / " + events.size());

        if (currentEventIndex > 0) {
            Event event = events.get(currentEventIndex - 1);
            eventDetailsLabel.setText(formatEvent(event));
        } else {
            eventDetailsLabel.setText("No event");
        }

        if (currentState != null) {
            gameView.refreshFromState(currentState, null);
        }

        nextButton.setDisable(currentEventIndex >= events.size());
    }

    /** Reconstructs game state from events up to the given index and returns it. */
    private State reconstructStateFromEvents(int upToIndex) {
        State state = new State(null);
        for (int i = 0; i < Math.min(upToIndex, events.size()); i++) {
            Event event = events.get(i);
            String invalidReason = state.invalidReason(event);
            if (invalidReason == null) {
                state.processEvent(event);
            }
        }
        return state;
    }

    /** Formats an event for display. */
    private String formatEvent(Event event) {
        return switch (event) {
            case Event.Start start -> "Game started with " + start.users().length + " players";
            case Event.StartRound startRound -> "Round started (dealer: player " + startRound.dealerId() + ")";
            case Event.Draw draw -> "Player " + draw.playerId() + " drew from deck";
            case Event.DrawFromDiscard drawFromDiscard -> "Player " + drawFromDiscard.playerId() + " drew from discard";
            case Event.Discard discard -> "Player " + discard.playerId() + " discarded " + discard.card();
            case Event.Meld meld -> "Player " + meld.playerId() + " melded " + meld.melds().length + " groups";
            case Event.AddToMeld addToMeld -> "Player " + addToMeld.playerId() + " added to meld";
            case Event.ChatMessage chat -> chat.senderUsername() + ": " + chat.message();
            case Event.EndRound endRound -> "Round ended: " + endRound.reason();
            case Event.End ignored -> "Game ended";
            default -> event.toString();
        };
    }

    /** Called when user chooses to exit replay. */
    private void closeReplay() {
        if (getScene() != null && getScene().getWindow() != null) {
            getScene().getWindow().hide();
        }
    }
}
