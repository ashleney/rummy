# Rummy (Zoliky) Semestral Project

## Project Goal
This project aims to build a playable simulator of Rummy (Zoliky), including LAN multiplayer and configurable rule variants inspired by regional versions such as German Rummy.

The intended game flow is:
- players draw from draw/discard piles
- create melds (runs and sets)
- satisfy opening constraints (for example minimum meld points)
- discard to end turn
- win by having an empty hand at the end of the turn


## Build, Test, Run
From project root:

```powershell
.\mvnw.cmd test
```

Run JavaFX app:

```powershell
.\mvnw.cmd javafx:run
```
