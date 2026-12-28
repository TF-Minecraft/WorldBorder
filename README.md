# WorldBorder

> Clear playable boundaries for TF-Minecraft worlds.

WorldBorder keeps survival and adventure gameplay within designated rectangular areas. Players receive a visible warning as they approach the edge, and take damage if they continue beyond it.

Each covered world can have its own boundary, allowing the playable space to follow the needs of that world.

## Features

- **Per-world boundaries** — rectangular regions define the playable area in each covered world.
- **Advance warnings** — one chat warning on approach, followed by quiet action bars with directions and a countdown. Install TLibs 2.9.1 before enabling WorldBorder. It supplies the message styles. VehicleFramework is optional.
- **Out-of-bounds damage** — after five seconds, damage increases every five seconds. Returning at least one block per second protects up to ten damage ticks per excursion. Stay inside for ten seconds to renew grace.
- **Lethal buffer** — optionally, players further out are killed outright, and past the buffer nothing happens, so builds far from the map are safe for players teleported to them while no one can walk, ride or fly there, as long as the lethal band (buffer-width minus lethal-depth) is wider than a player can travel between two border checks. The plugin logs a warning on load when it is not. Respawn points inside the lethal band send players to the world spawn instead, and ender pearls, chorus fruit, Nether portals and End gateways cannot jump a player over the band.
- **Gameplay-aware enforcement** — survival and adventure players are affected, with creative and spectator modes exempt.
- **Staff bypass** — a permission allows authorized players to cross the boundary without warnings or damage.

Returning to the safe area clears the warning, keeping the border feedback tied to the player's current position.

## Documentation

[Project documentation](https://github.com/TF-Minecraft/Docs/blob/main/projects/WorldBorder/README.md)

Technical documentation is maintained in [TF-Minecraft/Docs](https://github.com/TF-Minecraft/Docs).

## Tests and coverage

Use Java 21 and install the pinned TLibs and VehicleFramework APIs as in the Build workflow before running `mvn clean verify`. JUnit 5, Mockito and MockBukkit exercise
border zones, warnings, damage, permissions, configuration, commands and plugin
lifecycle. No private plugin JARs are needed. Surefire writes test results to
`target/surefire-reports/`; the Build workflow uploads them. These tests do not
start a live Paper server or verify client title rendering.

The build enforces **100% executable-line coverage** across
all production Java classes, with no coverage exclusions. JaCoCo's HTML and XML
reports are written to `target/site/jacoco/` and uploaded by the Build workflow.
Branch and instruction coverage are reported separately; the enforced threshold
is line coverage. Build and maintenance scripts are outside this runtime-code metric.

## License

Copyright (c) 2026 TF-Minecraft contributors.

TF-Minecraft-authored material in this repository is licensed under the
[Artistic License 2.0](LICENSE). Third-party dependencies and bundled material
retain their own licenses.
