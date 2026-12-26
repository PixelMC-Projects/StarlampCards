<p align="center">
  <img src="docs/logo.png" width="128" height="128" alt="Starlamp Cards" />
</p>

<h1 align="center">Starlamp Cards · 星灯纸牌</h1>

<p align="center">
  <b>Gather around the Winter Station table for a cozy, lively social card game</b><br/>
  3×3 3D Card Table · 2–4P Multiplayer & AI Companions · GPU Frosted-Glass UI · Tactile Drag-to-Play & Custom Audio
</p>

<p align="center">
  <a href="README.md">简体中文</a> ·
  <strong>English</strong> ·
  <a href="https://github.com/PixelMC-Projects/StarlampCards/issues">Issues</a> ·
  <a href="THIRD_PARTY.md">Third-Party Notices</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

---

## What is this?

On a multiplayer survival server, sometimes you just want to pull up a chair around a warm lantern-lit table and play a quick, expressive social card game with friends.

**Starlamp Cards** is a **100% standalone** tabletop card game mod for Minecraft `1.20.1` Forge. Place a 3×3 octagonal Starlamp Card Table anywhere in your world, invite 2–4 players (or fill open seats with Winter Station AI companions), and enjoy tactile drag-to-play hand gestures, `+2` stacking, suspenseful wheel & Star Tide dials, quick chat bubbles, and bespoke gentle tabletop audio.

## Previews

<table align="center">
  <tr>
    <td align="center">
      <img src="docs/images/ingame-hud.png" width="380" alt="In-game first-person tabletop and frosted-glass HUD" /><br/>
      <sub>Bright, unobstructed tabletop view with frosted-glass compass, speech bubbles & action pill</sub>
    </td>
    <td align="center">
      <img src="docs/images/lobby.png" width="380" alt="Table lobby modal" /><br/>
      <sub>Winter Station lobby: mix 2–4 human players and AI companions freely</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/images/dials.png" width="380" alt="Wild card color picker, multiplier wheel, and Star Tide dial" /><br/>
      <sub>Wild Color picker, Multiplier Wheel (+0/+2/+4/+8) & Star Tide 50/50 dial</sub>
    </td>
    <td align="center">
      <img src="docs/images/result.png" width="380" alt="Match result chronicle" /><br/>
      <sub>Match result folio: champion showcase, remaining hand breakdown & instant rematch</sub>
    </td>
  </tr>
</table>

## Key Features

| Feature | Description |
| --- | --- |
| **3×3 Starlamp Card Table** | Octagonal oak & diamond-trimmed felt table with per-cell precision hitboxes, live 3D center discard pile, miniature held card fans, and parabolic flying card animations. |
| **2–4P Multiplayer & AI Dolls** | Play with friends over LAN/servers or add/remove 16x voxel AI companions (Snowy Owl, Gray Fox, Squirrel, Silver Deer) with idle breathing, head tracking, and play motions. |
| **Full Social Card Rules** | 7 starting cards, counter-clockwise turn order, auto-draw & skip when stuck, stackable `+2`, Skip, Reverse (hands turn to opponent in 2P), plus **Wild Color / Wheel / Star Tide** with rhythmic countdown buffers. |
| **GPU Frosted-Glass Winter UI** | Isolated shared OpenGL context + Skija GPU real-time frosted glass & soft layered shadows; subtle scene blur on Lobby/Result modals, 100% bright unobstructed gameplay. |
| **Turn cues and card handling** | The table lights up and playable cards rise on your turn. Drag up to the release prompt, or return the card to your hand to cancel. Scroll over a crowded hand to inspect one card at a time. |
| **Seat protection** | The server clears hostile targeting and blocks damage and ground pickups while you are seated. Commands still work. |

The turn prompt shows how many cards you can play. Consecutive turns and pending draw stacks have distinct cues. If you have not picked up a card after six seconds, the table chimes once more. After ten seconds the prompt stays visible without repeated sounds. Set Distortion Effects to zero or enable Hide Lightning Flashes to reduce motion.

Protection covers the lobby, the match and the results screen. Items, recoverable arrows and experience orbs stay on the ground for others. Worn Sophisticated Backpacks magnets and Shada collection pause while you sit. Healing, normal reward grants and commands such as `/give`, `/damage` and `/kill` still work. Protection ends when you dismount, teleport out of the seat or lose the table.

## Crafting Recipe

Craft the **Starlamp Card Table (`starlampcards:starlamp_card_table`)** in a crafting table:

```text
[Diamond]      [Lantern]         [Diamond]
[Oak Planks]   [Light Blue Wool] [Oak Planks]
[Spruce Planks][Oak Planks]      [Spruce Planks]
```

## Requirements & Building

- **Runtime**: Minecraft `1.20.1` + Forge `47.3.0+` (install on both client & server).
- **Release Editions** (see [Releases](https://github.com/PixelMC-Projects/StarlampCards/releases)):
  - **Standalone (`-standalone.jar`, ~`10.8 MB`)**: Bundles the Skija `0.143.18` rendering runtime via Forge Jar-in-Jar — **zero external mod dependencies**, works out of the box without PixelMC-Hub.
  - **Slim (`-slim.jar`, ~`450 KiB`)**: Uses the Skija `0.143.18` runtime provided by **PixelMC-Hub** to avoid downloading a second copy.
- **Build**: Requires **JDK 17**.

```bash
./gradlew clean logicChecks nativeStarlampUiChecks build
```

Building outputs both `starlamp-cards-forge-1.20.1-<version>-standalone.jar` and `starlamp-cards-forge-1.20.1-<version>-slim.jar` in `build/libs/`.

## Documentation

- [Third-Party Notices](THIRD_PARTY.md) · [License (Apache-2.0)](LICENSE)

---

<p align="center">
  Author: <a href="https://github.com/PixelMC-Projects">zcpu · PixelMC</a> · Licensed under <a href="LICENSE">Apache-2.0</a>
</p>
