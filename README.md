# VillageLens

VillageLens spigot plugin for 1.19.4 and above which shows nearby village information in a boss bar.

## Features

- Detects linked villages around the player
- Tracks villagers, occupied beds, employed villagers, and iron golems
- Displays distance and settlement tier
- Hides village information while a raid is active
- Lets each player enable or disable the boss bar

The boss bar displays distance, settlement tier, population, employed villagers, and iron golem count.

## Commands

- `/villagelens` - Show help and the player's status
- `/villagelens enable` - Enable the boss bar
- `/villagelens disable` - Disable the boss bar

## Configuration

```yaml
update-interval-ticks: 20
village-border-duration-seconds: 60
village-border-air-height: 7.0
village-border-max-radius: 128.0
disabled-players: []
```

## Permission

`villagelens.stats` (default: `true`)
