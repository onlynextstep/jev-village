<p align="center">
  <a href="README.zh-CN.md">简体中文</a>　·　<b>English</b>　·　<a href="docs/village-lab.md">Lab guide</a>　·　<a href="docs/field-notes.md">Field notes</a>
</p>

![Jev Village cover art — villagers weighing a carrot trade at the market](docs/images/jev-village.webp)

# Jev Village

[![Build](https://github.com/onlynextstep/jev-village/actions/workflows/build.yml/badge.svg)](https://github.com/onlynextstep/jev-village/actions/workflows/build.yml) [![Release](https://img.shields.io/github/v/release/onlynextstep/jev-village?color=247e6b)](https://github.com/onlynextstep/jev-village/releases/latest) [![License: MIT](https://img.shields.io/badge/license-MIT-236b9d)](LICENSE)

**If a villager earns an emerald, will they spend it on dinner?**

A Fabric mod for Minecraft Java **1.21.1**. Watch individual villagers work, track meals, and follow physical emeralds from the village treasury to a worker's pocket. Start locally without an API key. For a live experiment, let Jev villagers respond to offers from a DeepSeek village chief.

[**Download v0.2.0**](https://github.com/onlynextstep/jev-village/releases/tag/v0.2.0)　·　[Importable modpack](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-village-0.2.0.mrpack)　·　[Fabric mod JAR](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-minecraft-0.2.0.jar)　·　[MIT](LICENSE)

![Gameplay recording of Brook with three residents, their professions, health and current actions](docs/images/brook.gif)

*In-game capture with a landscaped exterior. The [default flat-world setup](docs/images/brook-flat.png) builds the fenced garden, crops, beds and workstations. The banner above is an illustration.*

## Meet Sage, Iris and Bram

1. **Install one way.** Import the [`.mrpack`](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-village-0.2.0.mrpack) as a new instance in the Modrinth App or Prism Launcher. Already using Fabric? Put the [mod JAR](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-minecraft-0.2.0.jar) and [Fabric API 0.116.12](https://modrinth.com/mod/fabric-api/version/Lwt6YYHL) in `mods` with [Fabric Loader](https://fabricmc.net/use/installer/) 0.19.3 and Java 21.
2. Create a **new Superflat world** using the default preset, Creative mode, commands enabled and Peaceful difficulty. Choose clear grass away from animals or buildings. Stand on the ground.
3. Run these lines individually in chat.

```mcfunction
/function jev_lab:setup
/jev town
/jev hud village
```

Look for **3 residents, 3 plots and 24 emeralds**. These are starter supplies. Setup changes blocks and entities once per save. It leaves paid decisions, hiring and meal timers off. If the site check fails, move to another clear 9×9 patch with four blocks of air above it. Keep the gate shut.

**Already in a village?** Skip setup. With commands enabled, use `/jev nearby` and click a resident for a closer look. `/jev` opens the guide. `/jev hud off` hides the overlay. On a server, you need operator level 2. Install the mod on the server and on clients that want the overlay.

## Choose the experiment

| Question | What to try |
| --- | --- |
| Who is doing the work? | Use `/jev hud village`. Watch up to five residents within 32 blocks. The last column distinguishes vanilla activity, local rules, model decisions and fallback. |
| Who eats when food runs low? | Enable [the local meal clock](docs/village-lab.md) and follow a resident through a full game day. The clock counts loaded, eligible ticks. Hard difficulty can be lethal. |
| Will the chief hire someone? | Follow the [live model guide](docs/village-lab.md#optional-live-experiment). The chief can wait or offer terms. A resident can refuse. Watch the contract progress through harvest, replanting, delivery and pay. |
| Does the settlement sustain itself? | Read the [field notes](docs/field-notes.md). A worker has earned a wage, bought food and eaten. Missed meals and interrupted deliveries also occur. Long-term self-sufficiency remains an open question. |

**Costs and privacy.** Remote decisions are optional and can be billed. Requests can include positions, resident IDs, inventories and offers. Each of the three channels defaults to **unlimited** requests after activation. Configure [per-save limits](docs/village-lab.md#request-limits) **before opening a new model-enabled world**. Existing worlds retain selected modes. Never share keys, logs or saves publicly.

## Build and contribute

With a JDK 21 and internet access for the first dependency download, open PowerShell in the repository.

```powershell
.\gradlew.bat build
```

The build runs tests and checks both `build/libs/jev-minecraft-0.2.0.jar` and `build/distributions/jev-village-0.2.0.mrpack`. It needs no provider keys. For development, `.\gradlew.bat runClient` opens the game. See the [contributor guide](CONTRIBUTING.md) for the code map and the [security policy](SECURITY.md) for private reporting.

**Experimental release.** Use a disposable world and back up saves before upgrading. Automatic housing, expansion and a complete autonomous economy are still research goals. Jev Village is an independent project. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.
