# Village lab · Who gets to eat?

[简体中文](village-lab.zh-CN.md) · [Installation](../README.md) · [Setup source](../examples/village-lab/data/jev_lab/function/setup.mcfunction)

Start with three villagers, three ripe carrots and a barrel of emeralds. Can you tell whether **the villager who earned a wage also bought food and ate**? The short tour works offline. The optional live experiment lets the models decide whether to participate.

## Build Brook

Use Minecraft Java 1.21.1 with the mod installed. Create a **new, disposable default Superflat** world in Creative, with commands enabled. Choose Peaceful for the first tour. Leave both API keys unset. On a server you need operator level 2 or higher. If you plan a paid run later, read [request limits](#request-limits) before creating that world.

Stand on grass in the Overworld, away from structures and animals. Run this once in chat. The function ships in the mod.

```mcfunction
/function jev_lab:setup
```

Look for **Jev Lab ready • Brook**. Close the south gate behind you. Sage is the appointed chief. Iris and Bram are residents. Vanilla AI lets them move, sleep and claim workstations. The beds, mature crops and 24 treasury emeralds are demonstration supplies. They count as starting stock. No job, sale or remote mode is selected by setup.

| Try in chat | What to look for |
| --- | --- |
| `/jev nearby` | Select a villager to see health, location, current action and decision source. Up to six are shown within 32 blocks. |
| `/jev town` | Inside Brook, expect 3/3 loaded residents, 3 plots and 24 emeralds at the start. Meals and public hiring start off. |
| `/jev hud village` | Watch live with the mod on the client too. Hide with `/jev hud off`. |
| `/jev guide` | Reopen the clickable menu. |

To verify Sage’s appointment, run `/jev chief inspect @e[type=minecraft:villager,tag=jev_lab_chief,limit=1]`. With meals off, `appointed=true` and `city-chief-unavailable` can appear together.

**Site rejected?** Stand at the center of a uniform 9×9 square of grass blocks or dirt on dirt, with four air layers starting at your feet. Check for tall grass, drops, mobs and other players within 8 blocks. Move away from appointed chiefs and existing charters. The site check leaves buildings alone. Once the charter is created, the save is marked to prevent duplicate villages. If a later step fails, inspect `/data get storage jev_lab:state checks` and use a fresh test world. There is no automatic rollback.

## Watch a meal offline

```mcfunction
/jevcity food on Brook
/jevcity food inspect Brook
```

Stay nearby. Recheck after a few seconds for rising `progressTicks`. A loaded living adult inside the charter needs a meal every 24,000 eligible ticks, about 20 minutes at 20 TPS. Skipping the night does not advance that clock. To test food pickup, **drop one bread** beside a villager, leave `mobGriefing` enabled and check who actually picked it up. This is a player donation.

- Follow one UUID. Compare `consumableFoodPortions`, `pendingMeal`, `meals` and `missedMeals`. A carrot, potato, beetroot or bread in the resident's inventory can cover a meal. Seeds reserved for planting and cargo for the public store can reduce the available count.
- Food in a barrel still has to reach the villager. Watch for actual delivery and pickup. Sleeping, trading and danger can delay eating. After another 24,000 eligible ticks waiting, starvation can cause damage. Peaceful prevents it and Hard permits death.

Pause the food clock with `/jevcity food off Brook`. Save normally and reopen the same world to check its records.

## Optional live experiment

### Request limits

**Remote calls may cost money.** Use a separate new test save. Set these environment variables for the Java server process, or for the launcher before starting singleplayer. Fully restart an already running launcher. Keep keys out of chat, Git, screenshots and shared logs. Providers can receive game observations including resident identifiers, positions, health, inventory and offers.

| Channel | Credential | Request limit per save |
| --- | --- | --- |
| TypeSafe Jev · ordinary decisions | `TYPESAFE_API_KEY` | `JEV_TEST_REQUEST_BUDGET` |
| TypeSafe Jev · economy | same key | `JEV_ECONOMY_REQUEST_BUDGET` |
| DeepSeek · chief | `DEEPSEEK_API_KEY` | `DEEPSEEK_CHIEF_BUDGET` |

Set each limit **before first opening the world**, for example `32` on each channel. Each accepts 1–512 reservations. Unset, `0` and `unlimited` all mean **uncapped**. These limits do not cap the price per request. Keep the same settings on restart. A mismatch can lock that channel. A fresh world starts ordinary and chief decisions in local `rule` mode. Existing saves retain previous choices.

### Enable and observe

Build Brook as above, skipping the offline meal experiment. Check `/jev status` for `credentialPresent=true` and `/jev chief status` for `key=present`. These checks show key presence only. When ready to send real requests, switch both services before starting the meal clock.

```mcfunction
/jev mode jev
/jev chief mode deepseek
```

Wait for both status commands to report `apiLedger=ready` and check `villagerMode=jev` and `chief mode=deepseek`. Then enable the village services.

```mcfunction
/jevcity food on Brook
/jevcity economy labor on Brook
/jevcity economy market on Brook
```

Both modes apply across the save. Turning public hiring on also sets the chief service to DeepSeek. The private market is a separate opt-in. Brook starts with public money and no guaranteed private buyers.

Stay near the garden through a work or meeting period. Give adults time to claim matching job sites. Keep paths, sight lines, the barrel and ripe crops accessible. Residents can wait or decline. A busy resident, a missed deadline or a failed request can also leave a job undone.

| Question | Evidence to compare |
| --- | --- |
| Did a request leave? | `/jev status`, `/jev chief status` and `/jevcity economy labor usage` show `sentThisBoot`. Confirm actions in the game. |
| Was the crop delivered and the worker paid? | Use `/jevcity economy labor contracts 1`. Match the contract ID and `worker`. Compare `grossHarvest`, `plantingConsumed` and `netNewCarrots`. A positive `delivered` confirms a deposit. Check `PAID` for payment of the `wage`. A yield contract can pay even if the only carrot was replanted. `OWED` is still unpaid. |
| Did that worker buy food? | Use `/jevcity economy labor events 1`. Look for a later `public-sale` with `status=traded` and `buyerOwner` matching the worker. Compare `mealsAtTrade` with that UUID’s later `meals`. Check promptly. `eventsThisBoot` retains only the latest 64 events. |
| Did food move another way? | `publicCarrotPurchases` records the treasury buying from a resident. `foodGrants` tracks public aid. `/jevcity economy market history Brook` lists up to eight recent settlements without buyer identities. |
| Who owns the money? | `/jevcity economy list Brook` shows the three personal accounts and one treasury. `/jevcity economy wealth Brook` summarizes registered holdings. Unknown balances stay unknown. |

Contract and event pages cover the whole save, newest first, two rows per page. Replace `1` with the next page number up to `pages`. Use `/jev nearby <UUID>` within 32 blocks to check a resident’s meals. The full `/jevcity economy labor status` report may be too large for chat. Run it from the dedicated server console without the leading slash.

One paid job or one meal leaves long-term supply an open question. Keep the same residents in view across several cycles.

### What the chief can see

Starting in 0.2.1, the chief can compare recent inquiries, wages, trades and aid by resident alias. Labels such as `b0`, `g0` and `f0` last one turn. Use the UUID for tracking. Quotes, counteroffers, arrivals and settlements are separate events. Count aid only when `DELIVERED`. Check `meal-consumed` or an increase in the meal counter for eating.

In a `chief-request`, `foodAccess.uncoveredToday` covers meals already due. `nextMealShortfall` estimates how many portions would be missing if each adult needed one meal, using each resident's own food and shared stock. A neighbor's surplus stays private. Incomplete observations can leave these fields absent. Residents decide for themselves whether to participate.

When the chief can see the barrel but cannot see the entire village, look for `seenDueWithoutFood` and `servableFromSeenStock`. The former counts directly observed adults who have a meal due and no portion of their own. The latter caps that number at the observed public portions. A portion in storage still needs a viable path and a consenting recipient. These counts exclude people known only from older reports.

### Stop the experiment

To keep the current settings, save and quit or enter `stop` on the dedicated server console. The save retains those switches. To return to offline mode, switch off meals first. Turning off public hiring while meals are active can let residents fetch free food from the public barrel. Record that separately from paid purchases.

```mcfunction
/jevcity food off Brook
/jevcity economy market off Brook
/jevcity economy labor off Brook
/jev chief mode rule
/jev mode rule
```

Wait for both status commands to show `rule` and `apiLedger=ready` before saving. Economy services have their own switches. Labor shutdown can cancel unfinished work. Earned debts, completed transfers and already sent requests remain. Remove the keys from the launch environment before returning to offline play.

## Register a village by hand

In a **different fresh save**, choose two nearby adult villagers. Stand within four blocks of both, closest to the future chief. Place an unclaimed barrel two blocks north and a carrot crop on farmland two blocks south, both at foot level. Put your own emeralds in the barrel. Stay in the center while running these commands. The public meeting point is announced to all players.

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

Use `Orchard` in place of `Brook` above. The farm command targets the crop block. Repeat it for each additional plot. All commands here work in release builds. Developer probes are unnecessary.
