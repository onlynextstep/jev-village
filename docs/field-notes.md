# Field notes · 从收获到晚饭

[English guide](village-lab.md) · [中文指南](village-lab.zh-CN.md) · [Gameplay still](images/brook.png)

**Who got paid, who bought food, and who ate?** These are three separate observations. A model choosing an action does not move an item. Follow the same resident across a settled contract, a separate purchase and an increase in the meal counter.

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

The last meal check showed **3 pending, 0 eaten and 0 recorded misses**. A meal still within its waiting period is pending. The treasury held 23 emeralds, the worker held 1, and both other accounts held 0. No private sale settled. All three residents still had 20 HP. The server saved and stopped normally.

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

## 实测边界

Brook 演示村的床、成熟作物和公库绿宝石是初始物资。无密钥专服测试中，遮挡场地和重复建村均被拒绝。正常保存重进后，三名居民与四个账户身份保持一致，公库 24 枚，三份私人账户各为零。另一次通过切换昼夜检查三张床，三人都能入睡并在围栏内醒来。

在 0.2.0 候选版约 22 分钟的真实模型实验中，Jev 普通决策 36 次、经济决策 3 次、DeepSeek 村长决策 6 次。村长先等待，随后提出 1 枚绿宝石的收获工作。一位村民自主接受，收获 3 根、补种 1 根、交库 2 根，实际领薪 1 枚。后来两次公共售粮的潜在买家是另一人，两次都选择等待。一次救济因候选条件变化未执行。终局公库 23 枚、工人 1 枚、另两人各 0 枚。三人均有待餐，实际用餐和已登记漏餐均为零。所有请求均有用量回执，此轮未证明工人买粮或全村得到供养。

上表两列分别是早期开发版在两个自然生成村庄的观察。90 分钟那一轮，同一居民拿到两次工资。第一次领薪后发生了一笔私人交易，1 枚绿宝石换 1 根胡萝卜，该居民随后餐数从 1 增至 2。成交者身份由唯一成交和收支记录共同核对，无法指认那一餐具体吃了哪件物品。第二次领薪后没有再观察到买粮和用餐，村中也仍有漏餐。

210 分钟那一轮，村民同意以 2 枚绿宝石为报酬，收获 4 根胡萝卜、补种 1 根。遇险和寻路中断后合同过期，实际交库和工资都是零。长期自给、全员有饭吃以及自主扩建都还需要验证。
