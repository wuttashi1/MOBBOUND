![MOBBOUND • WUTSHY](cover.svg)

[Русский](README.md) · **English**

# MOBBOUND

**Paper 26.2 build 135 · Java 25 · Experimental**

Take control of an existing mob and see the world through its eyes. Move, jump, swim and interact using a standard Minecraft client. The plugin handles movement and camera control on the server. Its [catalogue](MOBS.md) covers 90 mob types.

[Download 0.2.0](https://github.com/wuttashi1/MOBBOUND/releases/download/v0.2.0/MOBBOUND-0.2.0.jar) · [Checksums](SHA256SUMS.txt) · [Playtest checklist](PLAYTEST.md)

## First session

1. Back up the world and player data. Use a disposable server with the exact Paper build above. The plugin relies on internal classes and changes player game modes.
2. Stop the server, place one copy of the JAR in `plugins`, then restart. Check `mobadmin status` in the console.
3. As a mob player, use `/mob nearby` or left-click a visible creature. Start with a zombie in the shade.
4. Use the mouse and WASD to move. Space requests a jump. For supported flying and swimming mobs, Space and Shift control height or depth.
5. Before removing the plugin, run `/mobadmin stop`. Check player positions, game modes and inventories. Let offline participants rejoin before uninstalling so their saved state can be restored.

## Build and verification

With JDK 25 in `JAVA_HOME`, run `./prepare.ps1` in PowerShell, then `./gradlew.bat clean build`. The preparation script verifies the Paper and Mojang archives and prepares the classes without starting a game server.

The build passed **204 offline checks**. Movement, camera behavior and recovery still need a multiplayer playtest. See the [technical notes in Russian](VERIFICATION.md) for coverage and limitations.

---

[WUTSHY · IT portfolio](https://wutshy.vercel.app/connect#mobbound) · [GitHub](https://github.com/wuttashi1)
