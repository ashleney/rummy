package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.State;
import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.player.Player;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.collections.ObservableList;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TitledPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class GameView extends BorderPane {
    private static final double HAND_CARD_WIDTH = 84;
    private static final double SIDE_CARD_WIDTH = 90;
    private static final String CARD_BACK_RESOURCE = "/cards/BACK.png";

    public final Label headerLabel;
    private final Button drawPileButton;
    private final Button discardPileButton;
    private final ListView<String> playersList;
    private final TextArea chatArea;
    private final TextField chatInput;
    private final VBox meldRowsBox;
    private final HBox handRow;
    private final Label turnInfoLabel;

    private final Button meldSelectedButton;
    private final Button confirmMeldsButton;
    private final Button discardSelectedButton;
    private final Button addToMeldButton;
    private final Label pendingMeldsLabel;

    private final Set<Integer> selectedHandIndexes;
    private final Set<Integer> pendingHandIndexes;
    private final List<Card> handCards;
    private final List<List<Card>> pendingMeldGroups;
    private int selectedMeldIndex;
    private Meld[] displayedMelds;
    private List<State.PlayerAction> currentAllowedActions;

    public Consumer<Void> onDrawPileClicked = unused -> {};
    public Consumer<Void> onDiscardPileClicked = unused -> {};
    public Consumer<List<Card>> onMeldNow = selectedCards -> {};
    public Consumer<List<List<Card>>> onMeldSelected = groups -> {};
    public Consumer<Card> onDiscardSelected = card -> {};
    public BiConsumer<Integer, Card> onAddToMeld = (meldId, card) -> {};
    public Consumer<String> onChatSend = message -> {};

    /** Creates the in-game board view with piles, melds, hand actions, and chat. */
    public GameView() {
        this.selectedHandIndexes = new HashSet<>();
        this.pendingHandIndexes = new HashSet<>();
        this.handCards = new ArrayList<>();
        this.pendingMeldGroups = new ArrayList<>();
        this.selectedMeldIndex = -1;
        this.displayedMelds = new Meld[0];
        this.currentAllowedActions = List.of();

        headerLabel = new Label("Game");
        turnInfoLabel = new Label("Waiting for round start");

        drawPileButton = createPileButton("Draw Pile", "Draw");
        discardPileButton = createPileButton("Discard Pile", "Discard");

        drawPileButton.setGraphic(loadCardImage(CARD_BACK_RESOURCE, SIDE_CARD_WIDTH));

        drawPileButton.setOnAction(event -> onDrawPileClicked.accept(null));
        discardPileButton.setOnAction(event -> onDiscardPileClicked.accept(null));

        VBox leftPane = new VBox(14,
                new Label("Deck"),
                drawPileButton,
                new Label("Discard"),
                discardPileButton);
        leftPane.setPadding(new Insets(8));
        leftPane.setAlignment(Pos.TOP_CENTER);
        leftPane.setMinWidth(150);

        meldRowsBox = new VBox(10);
        meldRowsBox.setAlignment(Pos.TOP_LEFT);
        ScrollPane meldsScrollPane = new ScrollPane(meldRowsBox);
        meldsScrollPane.setFitToWidth(true);
        meldsScrollPane.setPrefViewportHeight(380);

        VBox middlePane = new VBox(8, new Label("Melds"), meldsScrollPane);
        middlePane.setPadding(new Insets(8));
        middlePane.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(meldsScrollPane, Priority.ALWAYS);

        playersList = new ListView<>();
        playersList.setPrefHeight(240);

        chatArea = new TextArea();
        chatArea.setEditable(false);
        chatArea.setWrapText(true);
        chatArea.setPrefHeight(160);
        chatInput = new TextField();
        chatInput.setPromptText("Type message and press Enter");
        chatInput.setOnAction(event -> {
            String message = chatInput.getText();
            if (message == null || message.isBlank()) {
                return;
            }
            onChatSend.accept(message);
            chatInput.clear();
        });

        TitledPane chatPane = new TitledPane("Chat", new VBox(6, chatArea, chatInput));
        chatPane.setCollapsible(false);

        VBox rightPane = new VBox(10,
                new Label("Players"),
                playersList,
                chatPane);
        rightPane.setPadding(new Insets(8));
        rightPane.setMinWidth(280);
        VBox.setVgrow(playersList, Priority.ALWAYS);

        HBox boardRow = new HBox(10, leftPane, middlePane, rightPane);
        boardRow.setPadding(new Insets(6, 10, 6, 10));
        HBox.setHgrow(middlePane, Priority.ALWAYS);

        handRow = new HBox(8);
        handRow.setAlignment(Pos.CENTER);

        meldSelectedButton = new Button("Meld Selected");
        meldSelectedButton.setOnAction(event -> {
            List<Card> selectedCards = getSelectedCards();
            if (selectedCards.size() >= 3) {
                clearHandSelection();
                onMeldNow.accept(new ArrayList<>(selectedCards));
            }
        });

        Button addMeldGroupButton = new Button("Add Meld Group");
        addMeldGroupButton.setOnAction(event -> {
            List<Card> selectedCards = getSelectedCards();
            if (selectedCards.size() >= 3) {
                pendingMeldGroups.add(new ArrayList<>(selectedCards));
                pendingHandIndexes.addAll(selectedHandIndexes);
                clearHandSelection();
                renderHandCards();
                updateControlStates();
            }
        });

        confirmMeldsButton = new Button("Add Melds");
        confirmMeldsButton.setDisable(true);
        confirmMeldsButton.setOnAction(event -> {
            if (pendingMeldGroups.isEmpty()) {
                return;
            }
            ArrayList<List<Card>> groups = new ArrayList<>();
            for (List<Card> group : pendingMeldGroups) {
                groups.add(new ArrayList<>(group));
            }
            clearAllSelectionState();
            onMeldSelected.accept(groups);
        });

        discardSelectedButton = new Button("Discard Selected");
        discardSelectedButton.setOnAction(event -> {
            List<Card> selectedCards = getSelectedCards();
            if (selectedCards.size() == 1) {
                onDiscardSelected.accept(selectedCards.getFirst());
            }
        });

        addToMeldButton = new Button("Add Card To Selected Meld");
        addToMeldButton.setOnAction(event -> {
            List<Card> selectedCards = getSelectedCards();
            if (selectedMeldIndex >= 0 && selectedCards.size() == 1) {
                clearHandSelection();
                requestAddSelectedCardToMeld(selectedMeldIndex, selectedCards.getFirst());
            }
        });

        pendingMeldsLabel = new Label("Pending meld groups: 0");

        HBox controlsRow = new HBox(10, meldSelectedButton, addMeldGroupButton, confirmMeldsButton, addToMeldButton, discardSelectedButton);
        controlsRow.setAlignment(Pos.CENTER);

        VBox bottomPane = new VBox(8, new Label("Your hand"), handRow, pendingMeldsLabel, controlsRow);
        bottomPane.setPadding(new Insets(8, 12, 12, 12));

        VBox topPane = new VBox(4, headerLabel, turnInfoLabel);
        topPane.setPadding(new Insets(10, 12, 0, 12));

        setTop(topPane);
        setCenter(boardRow);
        setBottom(bottomPane);
        setMinWidth(1100);
        setMinHeight(700);
    }

    /** Binds chat display area to an observable message list. */
    public void bindChatMessages(ObservableList<String> messages) {
        messages.addListener((javafx.collections.ListChangeListener.Change<? extends String> change) -> {
            chatArea.setText(String.join("\n", messages));
            chatArea.positionCaret(chatArea.getText().length());
        });
        chatArea.setText(String.join("\n", messages));
    }

    /** Refreshes all gameplay widgets from current state and local username context. */
    public void refreshFromState(State state, String localUsername) {
        currentAllowedActions = List.copyOf(state.allowedActionsForSelf());
        clearAllSelectionState();

        Integer currentPlayerId = state.currentPlayerId();
        Integer selfPlayerId = state.selfPlayerId();

        drawPileButton.setDisable(!currentAllowedActions.contains(State.PlayerAction.DRAW));
        discardPileButton.setDisable(!currentAllowedActions.contains(State.PlayerAction.DRAW_FROM_DISCARD));

        Card topDiscard = state.topDiscardOrNull();
        discardPileButton.setGraphic(createCardGraphic(topDiscard, SIDE_CARD_WIDTH));
        if (topDiscard == null) {
            discardPileButton.setText("Discard Pile\n(empty)");
        } else {
            discardPileButton.setText("Discard Pile\n" + topDiscard);
        }

        updateHand(state.getSelfCards());

        List<String> playerRows = new ArrayList<>();
        Player[] players = state.getPlayers();
        for (Player player : players) {
            boolean isTurn = currentPlayerId != null && currentPlayerId == player.playerId();
            String marker = isTurn ? " [TURN]" : "";
            String opened = player.hasOpenedHand() ? "opened" : "closed";
            String you = player.user().username().equals(localUsername) ? " (you)" : "";
            playerRows.add(player.user().username()
                    + you
                    + marker
                    + " - cards: "
                    + player.cardCount()
                    + ", "
                    + opened);
        }
        playersList.getItems().setAll(playerRows);

        if (!state.roundStarted()) {
            turnInfoLabel.setText("Waiting for round start");
        } else if (currentPlayerId == null) {
            turnInfoLabel.setText("Turn unknown");
        } else if (currentPlayerId.equals(selfPlayerId)) {
            turnInfoLabel.setText("Your turn");
        } else if (currentPlayerId >= 0 && currentPlayerId < players.length) {
            turnInfoLabel.setText("Turn: " + players[currentPlayerId].user().username());
        } else {
            turnInfoLabel.setText("Turn in progress");
        }

        updateHand(state.getSelfCards());
        refreshMeldRows(state.getMelds());
        updateControlStates();
    }

    private void updateHand(Card[] cards) {
        handCards.clear();
        handCards.addAll(List.of(cards));

        pendingHandIndexes.removeIf(i -> i < 0 || i >= handCards.size());
        renderHandCards();
    }

    private void renderHandCards() {
        handRow.getChildren().clear();

        for (int i = 0; i < handCards.size(); i++) {
            Card card = handCards.get(i);
            StackPane cardPane = createSelectableCard(card, i);
            handRow.getChildren().add(cardPane);
        }
    }

    private void refreshMeldRows(Meld[] melds) {
        displayedMelds = melds;
        meldRowsBox.getChildren().clear();
        for (int i = 0; i < melds.length; i++) {
            meldRowsBox.getChildren().add(createMeldRow(i, melds[i]));
        }
        if (melds.length == 0) {
            Label empty = new Label("No melds yet");
            empty.setStyle("-fx-text-fill: #666;");
            meldRowsBox.getChildren().add(empty);
        }
    }

    private HBox createMeldRow(int meldIndex, Meld meld) {
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(6));
        row.setStyle(selectedMeldIndex == meldIndex
                ? "-fx-border-color: #4f8ef7; -fx-border-width: 2; -fx-border-radius: 6; -fx-background-color: rgba(79,142,247,0.08);"
                : "-fx-border-color: transparent; -fx-background-color: transparent;");

        Label indexLabel = new Label("#" + meldIndex);
        indexLabel.setMinWidth(30);
        row.getChildren().add(indexLabel);

        List<Card> cards = meld.getCards();
        for (int cardIndex = 0; cardIndex < cards.size(); cardIndex++) {
            Card card = cards.get(cardIndex);
            StackPane cardPane = createSelectableMeldCard(card, meldIndex, cardIndex);
            row.getChildren().add(cardPane);
        }

        row.setOnMouseClicked(event -> selectMeld(meldIndex));
        return row;
    }

    private StackPane createSelectableMeldCard(Card card, int meldIndex, int cardIndex) {
        Label text = new Label(card.toString());
        ImageView imageView = createCardGraphic(card, HAND_CARD_WIDTH);

        StackPane pane = new StackPane();
        pane.setPrefSize(HAND_CARD_WIDTH + 10, HAND_CARD_WIDTH * 1.5);
        pane.getChildren().add(imageView != null ? imageView : text);
        updateMeldCardSelectionStyle(pane, selectedMeldIndex == meldIndex);

        pane.setOnMouseClicked(event -> {
            selectMeld(meldIndex);
            if (card.isJoker()) {
                List<Card> selectedCards = getSelectedCards();
                if (selectedCards.size() == 1) {
                    requestAddSelectedCardToMeld(meldIndex, selectedCards.getFirst());
                }
            }
        });

        return pane;
    }

    private void selectMeld(int meldIndex) {
        selectedMeldIndex = meldIndex;
        if (displayedMelds.length > 0) {
            refreshMeldRows(displayedMelds);
        }
    }

    private void requestAddSelectedCardToMeld(int meldIndex, Card card) {
        onAddToMeld.accept(meldIndex, card);
    }

    private StackPane createSelectableCard(Card card, int index) {
        Label text = new Label(card.toString());
        ImageView imageView = createCardGraphic(card, HAND_CARD_WIDTH);

        StackPane pane = new StackPane();
        pane.setPrefSize(HAND_CARD_WIDTH + 10, HAND_CARD_WIDTH * 1.5);
        pane.getChildren().add(imageView != null ? imageView : text);
        boolean pending = pendingHandIndexes.contains(index);
        updateCardSelectionStyle(pane, selectedHandIndexes.contains(index), pending);
        pane.setDisable(pending);
        pane.setOpacity(pending ? 0.55 : 1.0);

        pane.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                if (!pending && currentAllowedActions.contains(State.PlayerAction.DISCARD)) {
                    clearCurrentSelection();
                    onDiscardSelected.accept(card);
                }
                event.consume();
                return;
            }
            if (pending) {
                return;
            }
            if (selectedHandIndexes.contains(index)) {
                selectedHandIndexes.remove(index);
            } else {
                selectedHandIndexes.add(index);
            }
            renderHandCards();
            updateControlStates();
        });

        return pane;
    }

    private static void updateCardSelectionStyle(StackPane pane, boolean selected, boolean pending) {
        if (pending) {
            pane.setStyle("-fx-background-color: rgba(120,120,120,0.22); -fx-border-color: #888; -fx-border-width: 1.5; -fx-border-radius: 6;");
            return;
        }
        if (selected) {
            pane.setStyle("-fx-background-color: rgba(80,150,255,0.25); -fx-border-color: #4f8ef7; -fx-border-width: 2; -fx-border-radius: 6;");
        } else {
            pane.setStyle("-fx-border-color: transparent;");
        }
    }

    private static void updateMeldCardSelectionStyle(StackPane pane, boolean selected) {
        if (selected) {
            pane.setStyle("-fx-background-color: rgba(255,190,80,0.18); -fx-border-color: #d28c1f; -fx-border-width: 2; -fx-border-radius: 6;");
        } else {
            pane.setStyle("-fx-border-color: transparent;");
        }
    }

    private List<Card> getSelectedCards() {
        List<Card> selected = new ArrayList<>();
        for (int index = 0; index < handCards.size(); index++) {
            if (selectedHandIndexes.contains(index) && !pendingHandIndexes.contains(index)) {
                selected.add(handCards.get(index));
            }
        }
        return selected;
    }

    private void clearCurrentSelection() {
        selectedHandIndexes.clear();
        renderHandCards();
        updateControlStates();
    }

    private void clearHandSelection() {
        clearCurrentSelection();
    }

    private void clearAllSelectionState() {
        selectedHandIndexes.clear();
        pendingHandIndexes.clear();
        pendingMeldGroups.clear();
        selectedMeldIndex = -1;
        renderHandCards();
        updatePendingMeldsLabel();
        updateControlStates();
    }

    private void updatePendingMeldsLabel() {
        pendingMeldsLabel.setText("Pending meld groups: " + pendingMeldGroups.size());
    }

    private void updateControlStates() {
        boolean canMeld = currentAllowedActions.contains(State.PlayerAction.MELD);
        boolean canDiscard = currentAllowedActions.contains(State.PlayerAction.DISCARD);
        boolean canAddToMeld = currentAllowedActions.contains(State.PlayerAction.ADD_TO_MELD);

        boolean hasSingleSelection = getSelectedCards().size() == 1;

        meldSelectedButton.setDisable(!canMeld || getSelectedCards().size() < 3);
        confirmMeldsButton.setDisable(!canMeld || pendingMeldGroups.isEmpty());
        discardSelectedButton.setDisable(!canDiscard || !hasSingleSelection);
        addToMeldButton.setDisable(!canAddToMeld || !hasSingleSelection || selectedMeldIndex < 0 || selectedMeldIndex >= displayedMelds.length);
    }

    private static Button createPileButton(String title, String fallbackText) {
        Button button = new Button(title);
        button.setContentDisplay(javafx.scene.control.ContentDisplay.TOP);
        button.setGraphic(loadCardImage(GameView.CARD_BACK_RESOURCE, SIDE_CARD_WIDTH));
        if (button.getGraphic() == null) {
            button.setText(title + "\n" + fallbackText);
        }
        button.setPrefSize(110, 150);
        button.setWrapText(true);
        return button;
    }

    private static ImageView createCardGraphic(Card card, double width) {
        if (card == null) {
            return loadCardImage(CARD_BACK_RESOURCE, width);
        }
        if (card.isJoker()) {
            return loadCardImage("/cards/JK.png", width);
        }
        String path = "/cards/" + card.imageFileName();
        ImageView image = loadCardImage(path, width);
        if (image != null) {
            return image;
        }
        return loadCardImage(CARD_BACK_RESOURCE, width);
    }

    private static ImageView loadCardImage(String resourcePath, double width) {
        try (InputStream stream = GameView.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return null;
            }
            Image image = new Image(stream);
            ImageView imageView = new ImageView(image);
            imageView.setPreserveRatio(true);
            imageView.setFitWidth(width);
            return imageView;
        } catch (Exception ignored) {
            return null;
        }
    }
}
