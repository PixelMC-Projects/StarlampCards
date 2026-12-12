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
| **Drag-to-Play & Bespoke Audio** | Hover fan spread, press-and-drag release onto the table, collapsible quick-bubble drawer, and 18 custom mastered `.ogg` card foley & soft Winter Station chimes (zero vanilla sound events). |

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
  - **Slim (`-slim.jar`, ~`300 KB`)**: Omits Skija and shares the Skija `0.143.18` runtime already bundled by **PixelMC-Hub** — ideal for modpacks that already include PixelMC-Hub, saving ~10.5 MB of duplicate download size.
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
