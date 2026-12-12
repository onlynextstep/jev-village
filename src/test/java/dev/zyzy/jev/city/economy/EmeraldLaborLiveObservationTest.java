package dev.zyzy.jev.city.economy;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.zyzy.jev.city.economy.EmeraldLaborState.*;

class EmeraldLaborLiveObservationTest {
    @Test void actualSamplerIsBoundedAndRotatesWithoutTouchingPlanningTime() throws Throwable { run("sampling"); }
    @Test void onlyActualReturnedSightRenewsTheExistingAssetRecord() throws Throwable { run("recording"); }
    @Test void sameAndNegativeMoneyFactsCannotRepeatAnEarlyOpportunity() throws Throwable { run("money"); }
    @Test void maturityCyclesAreDifferentButGrowthProgressAndExpiryAreNot() throws Throwable { run("maturity"); }
    @Test void oneAttemptConsumesOnlyItsCapturedRevisionAndKeepsNormalDue() throws Throwable { run("attempt"); }
    @Test void onlyTheCurrentChiefAndCharterShareABootBaseline() throws Throwable { run("scope"); }
    private void run(String method) throws Throwable { EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldLaborLiveObservationChecks",method); }
}
class EmeraldLaborLiveObservationChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID city=UUID.randomUUID(),chief=UUID.randomUUID(),account=UUID.randomUUID();
    private final BlockPos treasury=new BlockPos(0,64,0),field=new BlockPos(1,64,0);
    private EmeraldLaborService.LiveObservation live(){return new EmeraldLaborService.LiveObservation(chief,0,"charter");}
    private AssetObservation money(long tick,long cash,int food,long income,long expense){return new AssetObservation(city,chief,AssetKind.TREASURY,treasury,treasury,tick,"charter","minecraft:barrel",-1,false,account,cash,food,income,expense);}
    private AssetObservation field(long tick,int age,boolean farmland){return new AssetObservation(city,chief,AssetKind.FIELD,field,field,tick,"charter",age<0?"minecraft:air":"minecraft:carrots",age,farmland,null,0,0,0,0);}
    void sampling(){
        var live=live();var state=new EmeraldLaborState();state.defer(city,6000);var visits=new ArrayList<BlockPos>();var stores=new AtomicInteger();
        var plots=java.util.stream.IntStream.range(0,9).mapToObj(i->new BlockPos(i,64,0)).toList();
        live.sample(0,plots,stores::incrementAndGet,visits::add);assertEquals(plots.subList(0,4),visits);assertEquals(1,stores.get());
        live.sample(39,plots,stores::incrementAndGet,visits::add);assertEquals(4,visits.size());assertEquals(1,stores.get());
        live.sample(40,plots,stores::incrementAndGet,visits::add);assertEquals(plots.subList(4,8),visits.subList(4,8));
        live.sample(80,plots,stores::incrementAndGet,visits::add);assertEquals(List.of(plots.get(8),plots.get(0),plots.get(1),plots.get(2)),visits.subList(8,12));
        assertEquals(6000,state.next(city));assertFalse(live.due(80,state.next(city)));assertTrue(live.due(6000,state.next(city)));
    }
    void recording(){
        var live=live();var state=new EmeraldLaborState();var first=field(0,6,true);
        EmeraldLaborService.rememberObserved(state,live,first);assertEquals(first,state.observation(city,AssetKind.FIELD,field));
        live.sample(40,List.of(field),()->EmeraldLaborService.rememberObserved(state,live,null),p->EmeraldLaborService.rememberObserved(state,live,null));
        assertEquals(0,state.observation(city,AssetKind.FIELD,field).tick());assertFalse(state.observation(city,AssetKind.FIELD,field).fresh(1200));
        var seen=field(1240,7,true);EmeraldLaborService.rememberObserved(state,live,seen);
        assertEquals(seen,state.observation(city,AssetKind.FIELD,field));assertTrue(live.due(1260,6000));
        var saved=state.writeNbt(new net.minecraft.nbt.NbtCompound(),lookup);assertEquals(seen,EmeraldLaborState.fromNbt(saved,lookup).observation(city,AssetKind.FIELD,field));
    }
    void money(){
        var live=live();live.observed(money(0,24,0,0,0));assertFalse(live.due(19,6000));assertTrue(live.due(20,6000));live.attempted(live.revision());
        live.observed(money(40,24,0,0,0));live.observed(money(2000,24,0,0,0));assertFalse(live.due(2020,6000),"Same content after TTL expiry is not new money");
        live.observed(money(2040,23,0,0,1));assertFalse(live.due(2060,6000));
        live.observed(money(2080,24,0,1,1));assertTrue(live.due(2100,6000));live.attempted(live.revision());
        live.observed(money(2120,24,2,1,1));assertTrue(live.due(2140,6000));live.attempted(live.revision());
        live.observed(money(2160,24,1,1,1));assertFalse(live.due(2180,6000));
    }
    void maturity(){
        var live=live();for(int age:List.of(0,3,6))live.observed(field(age*40,age,true));assertFalse(live.due(400,6000));
        live.observed(field(440,7,true));assertTrue(live.due(460,6000));live.attempted(live.revision());
        live.observed(field(2000,7,true));assertFalse(live.due(2020,6000));
        live.observed(field(2040,7,false));assertFalse(live.due(2060,6000));
        live.observed(field(2080,0,true));assertFalse(live.due(2100,6000));
        live.observed(field(3000,7,true));assertTrue(live.due(3020,6000),"A genuinely seen new mature cycle permits one review");
    }
    void attempt(){
        var live=live();var state=new EmeraldLaborState();state.defer(city,6000);
        live.observed(money(0,24,0,0,0));long captured=live.revision();
        live.observed(field(40,7,true));live.attempted(captured);assertTrue(live.due(60,state.next(city)),"An older capture cannot consume a later fact");
        live.attempted(live.revision());assertFalse(live.due(80,state.next(city)),"No-candidate or unaccepted-request attempt is one shot");assertEquals(6000,state.next(city));
        live.observed(field(120,7,true));assertFalse(live.due(140,state.next(city)));assertTrue(live.due(6000,state.next(city)),"Original ordinary due remains unchanged");
    }
    void scope(){var live=live();assertTrue(live.matches(chief,0,"charter"));assertFalse(live.matches(UUID.randomUUID(),0,"charter"));assertFalse(live.matches(chief,1,"charter"));assertFalse(live.matches(chief,0,"new-boundary"));}
}
