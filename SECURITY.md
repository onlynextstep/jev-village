# Security and privacy

Use [private vulnerability reporting](https://github.com/onlynextstep/jev-village/security/advisories/new) for sensitive reports. If unavailable, open an issue asking for a private contact without including technical details. Include the mod version and affected environment. Please never attach access tokens, complete logs, player addresses or a world folder.

## Running a server

- Test in a new world. Keep a backup before upgrading. Use trusted operators only. Operator level 2 can create a lab, inspect inventories, change modes and enable billable interactions for a save. Review command blocks, functions and installed data packs accordingly.
- No model keys are required for the local tour. Remote features read environment variables on the server process. In singleplayer this is the game's process. Keep those variables out of shared launcher profiles and support bundles.
- Service requests may carry structured game state such as locations, identifiers, nearby entities, inventory, hunger, offers and prior decisions. Review the providers' terms before enabling them on a shared world. Explain the setup to players.
- Model modes, domain switches and usage are stored per save. Each request channel defaults to unlimited when enabled. Use [a fresh save with explicit limits](docs/village-lab.md#request-limits) and provider-side controls. Returning the ordinary controller to local mode alone does not disable economic decisions.
- If you suspect an exposed key, revoke it at the provider, stop the server normally and restart without credentials. Removing a key from a file does not invalidate it or clear copies in process environments and Git history.

中文说明见[实验指南](docs/village-lab.zh-CN.md)。涉及密钥、物品复制或越权的问题请私下报告。请勿在公开 Issue 中上传存档、完整日志或敏感复现步骤。
