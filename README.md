# Rummy (Zoliky) simulator

[The repository and a more readable version of this README is available on FEE's GitLab.](https://gitlab.fel.cvut.cz/B252_B0B36PJV/)

This project aims to be a playable simulator of Rummy (Zoliky), including LAN multiplayer and configurable rule variants based on regional versions such as Scala Quaranta.

The intended game flow is for player to:
- draw from draw/discard piles
- create melds (runs and sets) if they have minimum meld points
- discard to end turn
- win by having an empty hand at the end of the turn

To launch the game on Windows, run
```powershell
.\mvnw.cmd javafx:run
```

## TODO

- Config file JSON (username, whether to log, preferred presets)
- Game logging into a file and the ability to replay client-side
  - the client only has an anon version, it'll need the server's logs
- Logging to file with levels (turn on with config)
  - SLF4J, logback.classic, logback.xml config
- elementary bots
  - remember seen cards and calculate the chances of making a meld in the future if this is the meld we make or the card we discard, just keep making melds
- resolve intellij issues
- too many redundant null checks, mark nullable as nullable
- remove methods whose only role is creating an event, create events directly
- get rid of LanJsonProtocol, instead put the extended record near Event and relevant methods to that record or to relevant classes
- LanDiscoveredRoom shouldn't exist, it should instead be a mapping of ip to announceroom event and a separate mapping for handling ttl
- More nontrival unit tests
- Run through some kind of coding style linter similar to python's ruff
- New gui buttons to add a bot to an existing room as host and a button in the home screen to open and view a log file 
  - avoid code duplication
- nontrivial public functions should have javadoc. Must be nontrivial, most are trivial
- room UI shouldn't even have an apply rules button for non-hosts
- players cannot see who is ready, only locally if their button is greyed out
- The program should not crash because of exceptions.

## Documentation

The application presents the user with different views based on its current state.

### Home

![](./images/home.png)

When launching the game, a list of the currently available LAN game rooms will be displayed. Players may freely create or join LAN rooms.

### Room

![](./images/room.png)

After joining a LAN game room, players will be able to see other players present in the room and the currently selected ruleset. 
The host of the game may freely change the selected rule variation.
Once all players confirm they are ready, the game will start. 

### Game

![](./images/gamestart.png)

Once in the game, players can draw, discard and create melds based on the ruleset. Text chat is also available.

To draw a card, a player needs to select either the draw or discard pile while at the start of their turn.

To create a meld, players must select a group of cards and register them as a meld. They may create multiple melds at once in case they need to reach a certain amount of points at once.
A typical valid meld consists of either a run (3+ consecutive cards of the same suit) or a set (3+ cards of the same rank but different suit).

To end their turn, players must discard one of their cards. If they have no cards at the end of their turn, they win the round.


## Technical Details

![](./images/classdiagram.png)

Image last updated: 2026-04-11 @ b5c963

The project is separated into the packages `core`, `gui` and `net`. It depends on `javafx`, `jetbrains.annotations` and `jackson`.

Clients communicate over LAN with newline-delimited JSON using TCP. 

### Core

The heart of the game logic is the `core.Game` class which processes the current game state server-side through the means of events. Clients are able to freely send events to the server, but the server is authoritative and dictates the current valid state. Clients should only update their state based on the events they receive from a Game class and not based on the events that are created client-side.

The `core.State` class is responsible for holding the current visible state of the game from the view of a player or a server while ensuring the validity of processed and sent events based on the current room settings.

The `core.Player` class is implemented by the classes `core.ClosedPlayer` and `core.OpenPlayer`, they are responsible for simulating the state of a player such as their hand or whether they have previously created a valid meld.

The `core.Meld` class is responsible for creating and validating melds. 

The `core.Deck` class is responsible for proper RNG generation of the playing card deck.

`core.Event` is essentially a list of json-serializable events.

### Gui

`gui.RummyApp` is the project's JavaFX application implementation. It holds references to the game controller and various views.

`gui.RummyGameController` holds the current authoritative state of the GUI. It sends events to and receives events from the server. 

## Net

`net.LanClient` and `net.LanServer` communicate with each-other one-to-many using json-encoded `core.Event` records.
