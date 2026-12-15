# AegisGuard

A lightweight server-side protection plugin for Spigot and Paper 1.20+.

## Features

- Chat cooldown and repeated-message detection
- Player command cooldown
- Oversized custom item name and lore detection on join
- Configurable limits
- Reload command

AegisGuard is an additional defensive layer. It does not replace server updates,
Paper/Spigot security fixes, firewall rules, permissions review, or backups.

## Requirements

- Java 17+
- Spigot or Paper 1.20+
- Maven 3.8+ for building

## Build

```bash
mvn clean package
```

The JAR is written to `target/AegisGuard-1.0.0.jar`.

## Install

1. Copy the JAR into the server's `plugins` directory.
2. Start or reload the server.
3. Edit `plugins/AegisGuard/config.yml`.
4. Run `/aegisguard reload`.

## Permissions

- `aegisguard.admin`: manage the plugin
- `aegisguard.bypass`: bypass checks

## Commands

- `/aegisguard`
- `/aegisguard reload`
