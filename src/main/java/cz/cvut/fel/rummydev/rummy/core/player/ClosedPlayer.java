package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.User;

/// Player with their hand hidden.
public class ClosedPlayer extends Player {
	private int hiddenCardCount;

	public ClosedPlayer(int playerId, User user) {
		super(playerId, user);
		this.hiddenCardCount = 0;
	}

	@Override
	public void handleInitialDraw(Card[] cards) {
		this.hiddenCardCount = cards.length;
	}

	@Override
	public void handleDraw(Card card) {
		this.hiddenCardCount++;
	}

	@Override
	public void handleDiscard(Card card) {
		this.hiddenCardCount--;
	}

	@Override
	public void handleMeld(Card[] cards) {
		this.hiddenCardCount -= cards.length;
		this.hasOpenedHand = true;
	}

	@Override
	public void handleAddToMeld(Card card) {
		this.hiddenCardCount--;
	}

	@Override
	public int cardCount() {
		return hiddenCardCount;
	}

	@Override
	public Card[] cards() {
		return new Card[0];
	}

	@Override
	public boolean hasCards(Card[] cardsToUse) {
		return true;
	}

	@Override
	public boolean hasOpenedHand() {
		return hasOpenedHand;
	}
}
