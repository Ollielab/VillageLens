# VillageLens

VillageLens is a Spigot plugin for Minecraft 1.19.4 and above that displays nearby village information in a boss bar.

## Features

- Detects linked villages around the player
- Displays villager population, beds, and settlement tier
- Rotates additional boss-bar details for growth status, employed villagers, and iron golems
- Hides village information while a raid is active
- Hides the boss bar when the player is deep underground, unless the nearby village is underground too
- Shows a temporary particle border when a player rings a bell near a village
- Lets each player enable or disable the boss bar

The boss bar shows the settlement tier and population-to-bed count, then rotates between growth status, employed villagers, and iron golem count.

## Commands

- `/villagelens` - Show help and the player's status
- `/villagelens enable` - Enable the boss bar
- `/villagelens disable` - Disable the boss bar

## Configuration

```yaml
update-interval-ticks: 20
boss-bar-detail-rotation-seconds: 5
village-border-duration-seconds: 60
village-border-air-height: 7.0
village-border-max-radius: 128.0
boss-bar-underground-depth-blocks: 32
disabled-players: []
```

`boss-bar-underground-depth-blocks` sets how far below the local surface a player must be before the boss bar is hidden (default: 32 blocks).

## Permission

`villagelens.stats` (default: `true`)
