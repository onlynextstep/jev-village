# Working on Jev Village

Bug reports in English or Chinese are welcome. Start with a small change that someone else can observe in a fresh world.

## Reproduce locally

Use a JDK 21 and the checked-in Gradle wrapper. Gradle downloads dependencies on first use. These PowerShell commands do not require service credentials.

```powershell
.\gradlew.bat build
.\gradlew.bat test --tests "*VillageGuideTest"
.\gradlew.bat runClient
```

The last command opens a development client. Use a disposable Creative Superflat world and follow [the lab](docs/village-lab.md). A development environment includes administrator probes that are unavailable in a packaged release. Test the actual remapped JAR before claiming compatibility with a server.

## Code map

| Question | Start here |
| --- | --- |
| What runs each tick? | [Mod entrypoint](src/main/java/dev/zyzy/jev/JevMinecraft.java) and [villager mixin](src/main/java/dev/zyzy/jev/mixin/VillagerEntityMixin.java) |
| What can the operator see? | [Guide](src/main/java/dev/zyzy/jev/debug/VillageGuide.java), [HUD payload](src/main/java/dev/zyzy/jev/debug/VillageHudPayload.java) and [translations](src/main/resources/assets/jev_minecraft/lang/zh_cn.json) |
| Who decides? | [Resident controller](src/main/java/dev/zyzy/jev/brain/VillagerController.java), [chief](src/main/java/dev/zyzy/jev/village/VillageChiefService.java) and [provider clients](src/main/java/dev/zyzy/jev/network) |
| Who may act? | [City registry](src/main/java/dev/zyzy/jev/city/CityRegistryState.java), [food clock](src/main/java/dev/zyzy/jev/city/CityFoodService.java) and [public jobs](src/main/java/dev/zyzy/jev/city/economy/EmeraldLaborService.java) |
| What ships? | [Lab functions](examples/village-lab/data/jev_lab/function), [mod metadata](src/main/resources/fabric.mod.json) and [pack builder](gradle/modpack.gradle) |

## What to check

- Keep world reads and mutations on the server thread. Async work gets bounded snapshots. Recheck eligibility, consent and inventory when a reply arrives.
- A waiting villager can be a valid outcome. Keep refusal, expired replies, payment and actual item movement separate. Never manufacture a successful choice for a demo.
- Keep identities, permission and items within one save. Treat unavailable inventory as unknown. Use normal save and reload checks for changes to persistent behavior.
- Keep the default build offline with respect to model providers. Tests may use loopback fixtures. Live probes require explicit setup and may incur charges. Do not include credentials, private worlds or raw logs in a pull request.
- For user-visible changes update both languages. Describe the result you actually saw, the versions tested and the smallest way to reproduce it. Include a cropped screenshot for HUD changes.

## Packaging

`.\gradlew.bat build` produces a remapped mod in `build/libs` and a Modrinth pack in `build/distributions`. Only the mod ships inside the pack. Fabric API is pinned by version, length and hashes. Change the metadata together when upgrading. The wrapper carries its [own license](gradle/LICENSE-2.0.txt).

The [MIT license](LICENSE) covers the project's code. Contribute only work you can license. Keep proprietary game files, game textures and decompiled source out of this repository. See [third-party notes](NOTICE.md).
