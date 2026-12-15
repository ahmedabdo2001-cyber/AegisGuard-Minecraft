# Aegis

A lightweight server-side protection plugin for Spigot and Paper 1.20+.

## Features

- Chat cooldown and repeated-message detection
- Player command cooldown
- Heuristic alerts for unusually fast movement, unauthorized flight toggles, and long-range hits
- Admin alerts for bursts of player joins that may indicate bot activity
- Oversized custom item name and lore detection on join
- Staff alerts for detections (operators by default)
- Configurable limits
- Reload command

Aegis uses server-side heuristics, not client-side monitoring. A detection is only
a reason to review a player; latency, plugins, and unusual gameplay can cause false
positives. It does not guarantee detection of every cheat or replace server updates,
permissions review, or backups.

## Requirements

- Java 17+
- Spigot or Paper 1.20+
- Maven 3.8+ for building

## Build

```bash
mvn clean package
```

The JAR is written to `target/Aegis-1.0.0.jar`.

## Install

1. Copy the JAR into the server's `plugins` directory.
2. Start or reload the server.
3. Edit `plugins/Aegis/config.yml`.
4. Run `/aegis reload`.

## Permissions

- `aegis.admin`: manage the plugin
- `aegis.alerts`: receive detection alerts (operators by default)
- `aegis.bypass`: bypass checks

Anti-bot alerts are based on join rate only; they do not automatically kick or
ban players. Adjust the `anti-bot` thresholds in the config to fit your server.

## Commands

- `/aegis`
- `/aegis reload`
