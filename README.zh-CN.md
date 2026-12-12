<p align="center">
  <b>简体中文</b>　·　<a href="README.md">English</a>　·　<a href="docs/village-lab.zh-CN.md">实验指南</a>　·　<a href="docs/field-notes.md">实测记录</a>
</p>

![Jev Village 村庄集市主题插画](docs/images/jev-village.webp)

# Jev Village · 村庄实验室

[![构建](https://github.com/onlynextstep/jev-village/actions/workflows/build.yml/badge.svg)](https://github.com/onlynextstep/jev-village/actions/workflows/build.yml) [![版本](https://img.shields.io/github/v/release/onlynextstep/jev-village?color=247e6b)](https://github.com/onlynextstep/jev-village/releases/latest) [![MIT 许可](https://img.shields.io/badge/license-MIT-236b9d)](LICENSE)

**村民领到一枚绿宝石之后，会拿它买晚饭吗？**

这是一个适用于 Minecraft Java 版 **1.21.1** 的 Fabric 模组。你可以跟着同一名村民，看他做了什么工作、拿到多少工资、最后有没有吃上饭。首次游玩不需要 API 密钥。开启真实模型后，DeepSeek 村长可以提出雇佣条件，村民用 Jev 独立决定接单还是拒绝。

[**下载 v0.2.0**](https://github.com/onlynextstep/jev-village/releases/tag/v0.2.0)　·　[启动器整合包](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-village-0.2.0.mrpack)　·　[单独下载模组](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-minecraft-0.2.0.jar)　·　[MIT 许可](LICENSE)

![游戏实录，实验村三名居民的职业、生命值和行动随游戏变化](docs/images/brook-zh.gif)

*上方横幅是宣传插画。动图为游戏实录，围栏外另行布置了树木和花草。可查看[中文村情面板](docs/images/brook-town-zh.png)。[默认超平坦场景](docs/images/brook-flat-zh.png)只生成围栏内的实验村及围栏。*

## 第一次进村

1. **选一种安装方式。** 推荐用 Modrinth App 或 Prism Launcher 把 [`.mrpack` 整合包](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-village-0.2.0.mrpack) 导入为新实例。已有 Fabric 环境时，把[模组 JAR](https://github.com/onlynextstep/jev-village/releases/download/v0.2.0/jev-minecraft-0.2.0.jar) 和 [Fabric API 0.116.12](https://modrinth.com/mod/fabric-api/version/Lwt6YYHL) 放入该实例的 `mods` 文件夹。使用 [Fabric Loader](https://fabricmc.net/use/installer/) 0.19.3 和 Java 21。
2. **新建专用测试存档**，选默认超平坦预设、创造模式、和平难度，允许使用命令。找一片远离动物和建筑的平地，落到草方块上。
3. 打开聊天框，依次执行以下三条命令，每条单独回车。

```mcfunction
/function jev_lab:setup
/jev town
/jev hud village
```

看到 **3 名居民、3 块登记农田、公库 24 枚绿宝石** 就建好了。初始物资由演示脚本提供。建村会改动地形并生成实体，每个存档只能创建一次，付费决策、雇佣与用餐计时默认关闭。若场地检查没通过，换一块 9×9 的完整草地，上方留出四格空气。进出时记得关门。

**只想观察原版村庄？** 跳过建村，直接在附近输入 `/jev nearby`，点击村民查看详情。输入 `/jev` 可打开指令菜单，`/jev hud off` 可关闭面板。专服需安装模组，使用命令需 2 级管理员权限，想看实时面板的客户端也需安装模组。

## 可以做哪些实验

| 想观察什么 | 怎么做 |
| --- | --- |
| 谁在干活 | `/jev hud village` 显示 32 格内最近的至多 5 位村民。最后一栏区分原版活动、本地规则、模型决策和规则回退。 |
| 缺粮时谁能吃上饭 | 开启[本地用餐计时](docs/village-lab.zh-CN.md)，跟踪同一居民一个游戏日。只计算居民在村内正常加载的有效游戏刻，困难难度下可能饿死。 |
| 村长愿意雇人吗 | 按[真实模型指南](docs/village-lab.zh-CN.md#请求上限)操作。村长可以等待、提出报酬，村民可以拒绝。看合同是否真的走到收获、补种、入库、领薪。 |
| 村庄能否持续供养所有人 | [实测记录](docs/field-notes.md)里出现过同一人领薪、买粮、吃饭的过程，也有漏餐和交付中断。全村长期自给仍需验证。 |

**费用和隐私。** 远程模型按服务商规则收费，可能接收坐标、居民标识、库存和报价。三个通道开启后默认均**不限请求次数**。需要控制用量时，请在首次进入新存档前设置[各通道上限](docs/village-lab.zh-CN.md#请求上限)。旧存档保留先前选择。请勿公开密钥、完整日志和存档。

## 从源码运行

安装 JDK 21，在项目目录中打开 PowerShell。首次构建需要联网下载依赖。

```powershell
.\gradlew.bat build
```

构建会运行自动化测试并校验模组和整合包，无需任何模型密钥。产物在 `build/libs/jev-minecraft-0.2.0.jar` 和 `build/distributions/jev-village-0.2.0.mrpack`。开发环境可用 `.\gradlew.bat runClient` 启动游戏。另见[贡献指南](CONTRIBUTING.md)和[安全反馈](SECURITY.md)。

**当前为实验版。** 请使用独立测试世界，升级前备份存档。村庄自主建房、扩张和长期稳定经营仍在研究中。Jev Village 是独立项目，未经 Mojang 或 Microsoft 批准，与两家公司无关联。
