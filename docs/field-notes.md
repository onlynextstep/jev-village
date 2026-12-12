# Field notes · 从收获到晚饭

[English guide](village-lab.md) · [中文指南](village-lab.zh-CN.md) · [Gameplay still](images/brook.png)

**Who got paid, who bought food, and who ate?** These are three separate observations. A model choosing an action does not move an item. Follow the same resident across a settled contract, a separate purchase and an increase in the meal counter.

## A natural village and a three-person comparison · 0.2.1

In a naturally generated plains village, **one worker negotiated a meal-sized purchase after earning a wage**. We registered 13 adults, one child and 32 existing carrot plants at age zero. The public barrel started with 24 emeralds and no food. The server ran at normal speed and Normal difficulty. No resident was teleported, assigned a purchase or given food by the operator. The two builds below used the same save and real Jev and DeepSeek calls.

| Tick | Same worker in the first 42 minutes, build `8c4049b` |
| ---: | --- |
| 26,354 | Harvested three carrots and replanted one under an accepted contract. |
| 26,417 | Delivered both remaining carrots and received one emerald. |
| 26,701–26,732 | The chief asked two emeralds for two carrots. The worker approached and bid one. |
| 26,741 | The chief accepted. One emerald and two carrots changed hands. The buyer still had a pending meal. |
| 26,760 | The buyer's meal count rose from zero to one. We did not trace an individual carrot. |

Three workers delivered nine carrots in total. Two went to that buyer, three were grants and four remained in storage. Two grants went to the chief. One cleric died in a zombie attack. The 13 survivors had eaten ten meals, missed six and still had nine pending. Twelve additional grant proposals failed the recipient's sight check at the barrel. The release now checks sight before proposing a grant and checks again before handing over food. Losing sight or moving can still interrupt a decision.

Two six-minute follow-ups continued that save without restocking. On `bafbb05`, twelve more contracts paid out, but the store held 33 carrots and nine residents still needed a meal. The chief could see the store during 27 of 51 planning snapshots. None covered all residents directly. This prompted a change to show visible need even when village totals are unknown.

The released build, `d4875f0`, started from that state. Its first local count showed six people in view with a meal due and no edible portion. Another worker, paid before the restart, chose to walk to the barrel and then separately chose to buy one carrot for one emerald at tick 57,764. Their meal count increased at 57,780. The original child had grown up and independently accepted a grant at 59,316, then ate at 59,320. During those six minutes, four buyers paid ten emeralds for fifteen carrots in six purchases. Only one buyer was waiting for a meal at purchase time. Zombies killed three more villagers, including the chief. The two who were waiting for food are excluded from the final pending count. At shutdown, the village had no chief and five of ten survivors still needed a meal, despite 21 carrots in storage. A normal restart preserved those counts. These are successive observations in one changing world. The comparison cannot isolate the effect of any one change.

In a separate 22-minute Brook test on `19dc5c6`, all three residents asked about food. One worker earned an emerald at tick 26,159. That worker was an eligible buyer at 26,182, but the chief offered another harvest job. The next review recorded a route or survey conflict. No sale or grant settled. Two carrots remained in the barrel and all three meals were still pending. The worker had about 13 seconds after payday in this run. A missing quote tells us nothing about whether that person would have accepted it.

## What the lab gives you

![Unmodified Superflat setup and village summary](images/brook-flat.png)

Brook starts with three villagers, three ripe carrot plants and 24 physical emeralds in the treasury. These are demonstration inputs. In a no-key dedicated-server test, the lab rejected a blocked site and a second setup. After a normal save and restart the same residents and four accounts remained. Each private balance was zero. A separate sleep check advanced the time of day and verified all three residents could sleep and wake inside the fence.

## A live run in Brook

One 22-minute session used the v0.2.0 release candidate with Jev and DeepSeek. When a test obstruction left a patch of bare dirt, the site guard rejected the mixed lawn. The observer moved to a clear site in the same world before turning on remote decisions. No resident was moved, fed or ordered to accept a job.

| Game tick | Observed result |
| ---: | --- |
| 1,097 | The chief chose to wait. The current observation had no eligible farm candidates. |
| 7,095 | Two candidates were visible. DeepSeek proposed a one-emerald harvest job. |
| 7,113–7,115 | Jev accepted. The worker was already at the plot. Harvest 3, replant 1, deliver 2. One emerald moved from the barrel to that resident. |
| 24,132 and 25,114 | The prospective buyer waited on both public offers. That buyer was a different resident from the worker. |
| 25,134 | The chief proposed a grant. The candidate changed before execution and no food was transferred. |

The last meal check with public labor enabled showed **3 pending, 0 eaten and 0 recorded misses**. A meal still within its waiting period is pending. The treasury held 23 emeralds, the worker held 1, and both other accounts held 0. No private sale settled. All three residents still had 20 HP. During shutdown, labor was disabled while the meal clock was still active. Sage fetched one free carrot at 27,743 and ate at 27,761. The paid worker still had a pending meal. The server saved and stopped normally.

The controllers sent 36 ordinary Jev requests, 3 economic Jev requests and 6 DeepSeek requests. Usage was known for all 45. The provider counters totaled 63,313 input and 2,120 output tokens. These numbers describe this session only. Later release changes improved the display, report pagination and operator commands. This observation does not predict another run.

## Natural village observations

The following are earlier development builds. These two different worlds illustrate the range of outcomes. They are not benchmark results for a fresh install of v0.2.0.

| Observation | 90-minute village | 210-minute village |
| --- | ---: | ---: |
| Accepted harvest contracts | 4 | 1 |
| Carrots harvested | 14 | 4 |
| Replanted | 4 | 1 |
| Delivered to the treasury | 4 | 0 |
| Paid contracts | 2 | 0 |
| Wages actually transferred | 2 emeralds | 0 emeralds |

In the first run, one resident earned both wages. After the first payment, the only private trade exchanged one emerald for one carrot. The resident's meal count then increased from one to two. The payment totals and the unique trade identify the buyer. The exact item eaten was not traced. There was no second purchase-and-meal sequence after the next wage. Other residents missed meals.

In the longer run a villager accepted an offer of two emeralds. The harvest and replant were real. Danger and navigation problems interrupted delivery, and the contract expired. An offered wage is different from a paid wage.

## 0.2.1 实测 · 领薪后，谁吃上了饭

我们在自然生成的平原村庄登记了 13 名成人、1 名儿童和 32 株原有的幼苗。公库起始只有 24 枚绿宝石。普通难度、正常速度，使用真实 Jev 和 DeepSeek。没有给居民发粮、传送居民或替他们接单。

前 42 分钟使用候选版 `8c4049b`。上表追踪的是同一名村民。他收获 3 根胡萝卜，补种 1 根，交库 2 根后领到 1 枚绿宝石。村长开价 2 枚卖 2 根，他走到交易点还价到 1 枚，村长接受。钱货实际转移后 19 个游戏刻，他的用餐数从 0 增至 1。单件食物没有来源标记。

三名工人共交库 9 根，售出 2 根，救济 3 根，余下 4 根。救济中村长给自己两份，另一名村民一份。牧师遭僵尸袭击死亡。13 名生还者累计吃了 10 餐、漏了 6 餐，仍有 9 人待餐。另有 12 次救济在执行时发现领粮人看不到公库。发布版已把视线检查提前到列出候选时，交粮前仍会复查。

随后用两个版本在原存档各继续运行 6 分钟。第一次升级到 `bafbb05` 后又结算了 12 份工作，公库有 33 根胡萝卜，仍有 9 人待餐。51 次规划中有 27 次能看到公库，没一次能同时看清全村。我们因此增加了局部缺粮统计。

发布版 `d4875f0` 从这个状态继续，第一轮看到 6 位待餐且无口粮的成年人。另一名在重启前已领薪的工人先自主走到公库，随后在第 57,764 刻确认用 1 枚绿宝石买 1 根胡萝卜，57,780 刻吃上第一餐。原先的小村民长大后也自主赴点，在 59,316 刻确认接受救济，59,320 刻吃饭。这 6 分钟里，4 名买家用 10 枚绿宝石分 6 次买了 15 根胡萝卜，其中只有 1 人在交易时待餐。夜间又有 3 人被僵尸击杀，包括村长和 2 名待餐者。待餐人数从 9 减到 5，其中只有 2 人实际吃了饭。正常保存重进后，村长仍空缺，公库有 21 根胡萝卜，10 名生还者中仍有 5 人待餐。两次续跑发生在同一个不断变化的世界里，无法单独测出某一处修改的作用。

另一次 22 分钟的三人村实验使用 `19dc5c6`。三人都询问过食物。工人在第 26,159 刻领薪，26,182 刻已可向他售粮或发救济。村长选择继续招工，下一轮该工人有路线或调查占用。领薪后只观察了约 13 秒，期间无人收到售粮报价。终局公库有 2 根胡萝卜，三人都在等饭。不能据此说工人拒绝买粮。

## 早期版本实测边界

Brook 演示村的床、成熟作物和公库绿宝石是初始物资。无密钥专服测试中，遮挡场地和重复建村均被拒绝。正常保存重进后，三名居民与四个账户身份保持一致，公库 24 枚，三份私人账户各为零。另一次通过切换昼夜检查三张床，三人都能入睡并在围栏内醒来。

在 0.2.0 候选版约 22 分钟的真实模型实验中，Jev 普通决策 36 次、经济决策 3 次、DeepSeek 村长决策 6 次。村长先等待，随后提出 1 枚绿宝石的收获工作。一位村民自主接受，收获 3 根、补种 1 根、交库 2 根，实际领薪 1 枚。后来两次公共售粮的潜在买家是另一人，两次都选择等待。一次救济因候选条件变化未执行。此时公库 23 枚、工人 1 枚、另两人各 0 枚。公共雇佣仍开启时，三人均待餐，用餐和漏餐均为零。停服前，关闭雇佣后用餐计时仍短暂运行。Sage 在第 27,743 刻免费领取 1 根胡萝卜，27,761 刻进食。领薪者仍在等饭。所有请求均有用量回执，此轮未证明工人买粮或全村得到供养。

上表两列分别是早期开发版在两个自然生成村庄的观察。90 分钟那一轮，同一居民拿到两次工资。第一次领薪后发生了一笔私人交易，1 枚绿宝石换 1 根胡萝卜，该居民随后餐数从 1 增至 2。成交者身份由唯一成交和收支记录共同核对，无法指认那一餐具体吃了哪件物品。第二次领薪后没有再观察到买粮和用餐，村中也仍有漏餐。

210 分钟那一轮，村民同意以 2 枚绿宝石为报酬，收获 4 根胡萝卜、补种 1 根。遇险和寻路中断后合同过期，实际交库和工资都是零。长期自给、全员有饭吃以及自主扩建都还需要验证。
