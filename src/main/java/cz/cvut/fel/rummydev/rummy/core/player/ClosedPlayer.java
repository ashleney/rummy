package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.User;

/// Player with their hand hidden.
public class ClosedPlayer extends Player {
	private int hiddenCardCount;

	/** Creates a closed player that tracks only hidden card count. */
	public ClosedPlayer(int playerId, User user) {
		super(playerId, user);
		this.hiddenCardCount = 0;
	}

	@Override
	/** Stores initial hidden card count from round start draw. */
	public void handleInitialDraw(Card[] cards) {
		this.hiddenCardCount = cards.length;
	}

	@Override
	/** Increments hidden card count after a draw. */
	public void handleDraw(Card card) {
		this.hiddenCardCount++;
	}

	@Override
	/** Decrements hidden card count after a discard. */
	public void handleDiscard(Card card) {
		this.hiddenCardCount--;
	}

	@Override
	/** Decrements hidden card count by meld size and marks hand as opened. */
	public void handleMeld(Card[] cards) {
		this.hiddenCardCount -= cards.length;
		this.hasOpenedHand = true;
	}

	@Override
	/** Decrements hidden card count after adding a card to an existing meld. */
	public void handleAddToMeld(Card card) {
		this.hiddenCardCount--;
	}

	@Override
	/** Returns hidden card count for this player. */
	public int cardCount() {
		return hiddenCardCount;
	}

	@Override
	/** Returns an empty array because closed player cards are hidden. */
	public Card[] getCards() {
		return new Card[0];
	}

	@Override
	/** Returns true because closed hands cannot verify concrete card ownership. */
	public boolean hasCards(Card[] cardsToUse) {
		return true;
	}

	@Override
	/** Returns whether this player has opened hand at least once this round. */
	public boolean hasOpenedHand() {
		return hasOpenedHand;
	}
}
