# 村庄实验室 · 谁吃上了饭？

[English](village-lab.md) · [安装说明](../README.zh-CN.md) · [查看搭建命令](../examples/village-lab/data/jev_lab/function/setup.mcfunction)

三名村民、三株成熟的胡萝卜、一个装有绿宝石的木桶。**拿到工资的那名村民，后来亲自买粮、吃上饭了吗？** 先离线认识这个小村庄，再按需接入真实模型，看居民自己如何选择。

## 搭建 Brook 村

安装模组后，用 Minecraft Java 版 1.21.1 **新建一个专门测试的默认超平坦存档**，选择创造模式，开启命令。初次体验推荐和平难度，先不设 API 密钥。专服玩家需至少 2 级管理员权限。如果要实测付费模型，建档前先看[请求上限](#请求上限)。

在主世界找一块远离建筑和动物的草地，站在地上执行下列命令。模组已内置实验场，无需额外安装数据包。

```mcfunction
/function jev_lab:setup
```

出现 **Jev Lab ready • Brook** 即可开始观察。从南门进出时记得关门。Sage 是村长，Iris 和 Bram 是居民。村民会按原版机制自由走动、睡觉、认领工位。床、成熟作物和公库中的 24 枚绿宝石都是演示初始物资。搭建过程不会指定劳动、撮合成交或开启远程模式。

| 在聊天框中执行 | 观察重点 |
| --- | --- |
| `/jev nearby` | 列出 32 格内最近的至多 6 名村民，点击姓名看血量、位置、当前动作及决策来源。 |
| `/jev town` | 站在 Brook 范围内。初始应有 3/3 名居民、3 块登记田、公库 24 枚绿宝石。用餐计时和公共雇佣默认关闭。 |
| `/jev hud village` | 客户端也安装模组时可打开实时面板，用 `/jev hud off` 隐藏。 |
| `/jev guide` | 重新打开可点击的命令菜单。 |

用 `/jev chief inspect @e[type=minecraft:villager,tag=jev_lab_chief,limit=1]` 核对 Sage 的任命。用餐计时关闭时，`appointed=true` 和 `city-chief-unavailable` 可能同时出现。

**场地检查没通过？** 脚下需要整片 9×9 的草方块或泥土，下层为泥土，从脚部起向上四格全空。检查杂草、掉落物、生物和 8 格内的其他玩家，避开已任命的村长和其他村界。检查未通过时不会覆盖建筑。建村成功即锁定本存档，重复执行不会再刷物资。后续若只完成部分登记，可用 `/data get storage jev_lab:state checks` 排查，另建测试存档重来。没有自动回滚。

## 离线观看一餐

```mcfunction
/jevcity food on Brook
/jevcity food inspect Brook
```

留在附近，几秒后再查一次，确认 `progressTicks` 正在增加。村界内、已加载且存活的成年居民每累计 24,000 个有效游戏刻需要一餐，20 TPS 时约 20 分钟，跳过夜晚不能代替计时。想观察拾取，可以保持 `mobGriefing` 开启，在一名村民身边**丢一个面包**，再核对实际由谁拾取。这份粮食来自玩家捐赠。

- 认准同一个 `uuid`，对照可食份数 `consumableFoodPortions`、待餐 `pendingMeal`、已吃 `meals` 和漏餐 `missedMeals`。居民可以吃个人背包中的胡萝卜、马铃薯、甜菜根或面包。留种和代运公粮会影响可食份数。
- 桶里有粮，还要看粮食有没有到个人手里。睡觉、交易或遇险可能推迟进食。待餐再累计 24,000 个有效游戏刻后可能受到饥饿伤害，和平难度不受此伤害，困难难度可能饿死。

用 `/jevcity food off Brook` 暂停计时。正常保存并重新进入同一世界，可以核对先前的用餐记录。

## 可选实验 · 接入真实模型

### 请求上限

**远程调用可能产生费用。** 另开一个全新测试存档。给专服 Java 进程设置下列环境变量。单人游戏则在启动器启动前设置，已经打开的启动器须彻底退出后重开。请勿将密钥贴进聊天框、Git、截图或共享日志。服务商可能收到居民标识、位置、血量、库存、报价等游戏观测数据。

| 通道 | 密钥 | 每个存档的请求上限 |
| --- | --- | --- |
| TypeSafe Jev 普通决策 | `TYPESAFE_API_KEY` | `JEV_TEST_REQUEST_BUDGET` |
| TypeSafe Jev 经济决策 | 复用上面的密钥 | `JEV_ECONOMY_REQUEST_BUDGET` |
| DeepSeek 村长决策 | `DEEPSEEK_API_KEY` | `DEEPSEEK_CHIEF_BUDGET` |

**首次打开世界前**分开给三路设置次数，例如每路各 `32`。有限值为 1–512，按请求预约计数。留空、`0` 和 `unlimited` 都代表**不限次数**。单次价格仍由服务商决定。重进请保留原设置，改动可能导致对应通道锁定。新世界的普通决策和村长决策均从本地 `rule` 模式开始，旧存档保留之前的选择。

### 开启与观察

按上面的命令搭建 Brook，跳过离线用餐实验。用 `/jev status` 查看 `credentialPresent=true`，用 `/jev chief status` 查看 `key=present`。这些字段只说明已读取密钥，实际连通性要看请求结果。准备好发送真实请求后，先切换两项服务，再开启用餐计时。

```mcfunction
/jev mode jev
/jev chief mode deepseek
```

等两条状态命令都显示 `apiLedger=ready`，核对 `villagerMode=jev` 和 `chief mode=deepseek`，再开启村庄服务。

```mcfunction
/jevcity food on Brook
/jevcity economy labor on Brook
/jevcity economy market on Brook
```

两项模式均影响整个存档。开启公共雇佣也会将村长服务切到 DeepSeek。私人市场有独立开关，Brook 开局的资金都在公库，私人买家需要先有自己的钱。

留在花园附近，等到工作或集会时段，给成年村民时间认领匹配的工位。保持道路、视线、桶和成熟作物可达。村民可以等待、拒绝。忙碌、超时和请求失败也可能导致工作没有发生。

| 想确认什么 | 怎么查 |
| --- | --- |
| 真的发出请求了吗？ | 分别看 `/jev status`、`/jev chief status` 和 `/jevcity economy labor usage` 的 `sentThisBoot`。执行结果另查游戏记录。 |
| 收成入库、工人领薪了吗？ | 用 `/jevcity economy labor contracts 1` 按合同 ID 和 `worker` 查收成 `grossHarvest`、留种 `plantingConsumed`、净产量 `netNewCarrots`。`delivered` 大于零才算实际交库。发薪要看 `PAID` 和工资 `wage`，仅收获一根并全部用于补种的合同也可能发薪。`OWED` 表示还欠薪。 |
| 领薪人后来买到粮了吗？ | 用 `/jevcity economy labor events 1` 找较晚的 `public-sale`，核实 `status=traded`、`buyerOwner` 与工人 UUID 一致，对比成交时 `mealsAtTrade` 和此后的 `meals`。请及时查看，本次启动只保留最近 64 条事件。 |
| 还有哪些供粮途径？ | `publicCarrotPurchases` 记录公库向居民收购，`foodGrants` 记录公共救济。`/jevcity economy market history Brook` 最多显示最近 8 笔结算，不含买方身份。 |
| 钱归谁？ | `/jevcity economy list Brook` 查看三份个人账户和一份公库账户，`/jevcity economy wealth Brook` 汇总已登记资产。余额未知时不要按零计算。 |

合同和事件按当前存档倒序排列，每页两条。将最后的 `1` 改为下一页页码，总页数见 `pages`。距离居民 32 格内时，可用 `/jev nearby <UUID>` 直接查看该居民的餐数。完整的 `/jevcity economy labor status` 可能超出聊天框容量，专服可在控制台去掉开头斜杠后执行。

一份已付款的工作或一次进食只能证明这一回的结果。要判断能否持续供养，需跨多个周期跟踪同一批居民。

### 村长能看到什么

从 0.2.1 起，村长能按匿名居民编号对照最近的询价、工资、交易和救济结果。每轮的 `b0`、`g0` 和 `f0` 只在该轮有效，长期追踪请用 UUID。报价、还价、到达和成交分别记录。只有 `DELIVERED` 的救济才实际交粮，只有 `meal-consumed` 或用餐数增加才确认吃饭。

在 `chief-request` 的 `foodAccess` 里，`uncoveredToday` 只计算已经到期但无法覆盖的餐数。`nextMealShortfall` 估算每位成人再吃一餐时，按各自的口粮和公粮还缺几份。村民的余粮不会自动算给邻居。观察不全时相应字段可能缺失。村长只能提议，不能替另一位居民答应。

如果村长看得到公库，却无法同时看清全村，可以对照 `seenDueWithoutFood` 和 `servableFromSeenStock`。前者只数眼前待餐且没有可食口粮的成年人，后者表示可见公粮在数量上最多能覆盖其中几人。只出现在旧报告中的居民不计入。要真正吃上饭，仍要有路可走、有人同意、完成交接。

### 停止实验

如果只想保留当前进度，直接保存退出，专服在控制台执行 `stop`。下次进入时原有开关会保留。想恢复离线模式，请先关用餐计时。只关雇佣时，仍在运行的用餐系统可能让居民去公共桶免费领取，这种领取要与付费买粮分开统计。

```mcfunction
/jevcity food off Brook
/jevcity economy market off Brook
/jevcity economy labor off Brook
/jev chief mode rule
/jev mode rule
```

等两条状态命令都显示 `rule` 和 `apiLedger=ready` 后再正常保存。经济服务有独立开关，只切普通模式无法停用。关闭雇佣可能取消未完成的工作，已赚未付的工资、完成的交易和已发出的请求会保留。回到离线游玩前，移除启动环境中的密钥。

## 手动登记自己的村庄

在**另一个新存档**找两名成年村民。站在两人 4 格内，离打算任命的村长最近。正北两格放一个未登记的木桶，正南两格在耕地上种胡萝卜，桶和作物均与脚部同高。把自备的绿宝石放入桶里。保持站位，逐行执行。公共集合点会向全服公告。

```mcfunction
/tag @e[type=minecraft:villager,sort=nearest,distance=..4,limit=1] add orchard_chief
/tag @e[type=minecraft:villager,tag=!orchard_chief,sort=nearest,distance=..4,limit=1] add orchard_worker
/jevcity create Orchard ~ ~ ~ 32
/jevcity recruit Orchard @e[tag=orchard_chief,limit=1]
/jevcity recruit Orchard @e[tag=orchard_worker,limit=1]
/jevcity leader Orchard @e[tag=orchard_chief,limit=1]
/jev chief appoint @e[tag=orchard_chief,limit=1]
/jevcity store Orchard ~ ~ ~-2
/jevcity farm Orchard ~ ~ ~2
/jevcity economy register personal Orchard @e[tag=orchard_chief,limit=1]
/jevcity economy register personal Orchard @e[tag=orchard_worker,limit=1]
/jevcity economy register treasury Orchard ~ ~ ~-2
/jevcity charter public-point Orchard publish
/jevcity inspect Orchard
```

接下来将上文的 `Brook` 替换为 `Orchard`。登记田时指向作物本身，每多一株单独登记一次。本文所有命令都可在发行版使用，无需开发专用探针。
