package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.network.JevFailure;
import dev.zyzy.jev.village.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;
import net.minecraft.inventory.Inventory;

/** Fiscal purchase is a separate direction from personal trading and public food sales. */
public final class EmeraldTreasuryPurchaseService {
    private static final Map<MinecraftServer,EmeraldTreasuryPurchaseService> SERVICES=new IdentityHashMap<>();
    private enum Stage { INTENT, LOT, PRICE, BUYER }
    private record Opportunity(UUID city,long epoch,Account wallet,Account treasury,VillagerEntity seller,VillagerEntity chief,long owed) { }
    private static final class Pending {
        final Opportunity source;final UUID terms=UUID.randomUUID();final long tick,started=System.nanoTime();
        final List<ItemStack> personalBefore,publicBefore;final int available;
        final List<UUID> sellerRequests=new ArrayList<>();
        Stage stage=Stage.INTENT;int carrots,price;long requestTick,buyerTick,buyerStarted;
        Map<String,String> choices;EmeraldDecisionService.Request sellerRequest;
        VillageChiefService.TreasuryPurchaseRequest buyerRequest;boolean buyOffered;
        Pending(Opportunity source,long tick,List<ItemStack> personal,List<ItemStack> stock,int available){
            this.source=source;this.tick=tick;personalBefore=personal;publicBefore=stock;this.available=available;
        }
    }
    private Pending pending;
    private EmeraldTreasuryPurchaseService() { }
    public static boolean actorConversationBusy(ServerWorld world,UUID actor){var s=SERVICES.get(world.getServer());var p=s==null?null:s.pending;return p!=null&&(p.source.seller().getUuid().equals(actor)||p.source.chief().getUuid().equals(actor));}
    public static void tick(MinecraftServer server){
        var world=server.getOverworld();var labor=EmeraldLaborState.lookup(world);var service=SERVICES.get(server);
        if(service==null&&labor!=null&&labor.anyEnabled())service=SERVICES.computeIfAbsent(server,ignored->new EmeraldTreasuryPurchaseService());
        if(service==null)return;
        try{if(service.pending!=null){service.poll(world);return;}
            if(!server.getTickManager().shouldTick()||labor==null||!labor.anyEnabled()||!EmeraldDecisionService.available(world))return;
            var accounts=EmeraldAccountRegistryState.lookup(world);if(accounts==null||!accounts.writable())return;
            var economy=EmeraldEconomyState.get(world);
            for(var wallet:accounts.all()){
                if(wallet.kind()!=Kind.PERSONAL||!labor.enabled(wallet.cityId())||world.getTime()<economy.nextPublicPurchase(wallet.ownerId()))continue;
                Opportunity source;try{source=capture(world,wallet);}catch(RuntimeException unavailable){continue;}
                var carried=EmeraldAccountService.paymentInventory(world,wallet);int count=Math.min(64,EmeraldLaborCargo.defaultCarrots(carried));if(count==0)continue;
                var p=new Pending(source,world.getTime(),image(carried),image(EmeraldAccountService.paymentInventory(world,source.treasury())),count);
                service.pending=p;service.submitSeller(world,p);
                if(p.sellerRequest==null){service.pending=null;return;}
                economy.deferPublicPurchase(wallet.ownerId(),Math.addExact(world.getTime(),1200));return;
            }
        }catch(RuntimeException failed){service.finish(world,safe(failed));}
    }
    private static Opportunity capture(ServerWorld world,Account wallet){
        var cities=CityRegistryState.lookup(world);var accounts=EmeraldAccountRegistryState.lookup(world);var labor=EmeraldLaborState.lookup(world);
        var city=cities==null?null:cities.residentOwner(wallet.ownerId());var treasury=accounts==null?null:accounts.treasury(wallet.cityId());
        if(cities==null||!cities.writable()||accounts==null||!accounts.writable()||wallet.kind()!=Kind.PERSONAL||!wallet.equals(accounts.personal(wallet.ownerId()))
                ||city==null||!city.id().equals(wallet.cityId())||city.leader()==null||labor==null||!labor.enabled(city.id())||labor.cityBusy(city.id())
                ||treasury==null||treasury.kind()!=Kind.TREASURY||!treasury.ownerId().equals(city.id())||!VillageChiefService.get(world.getServer()).remoteMode()
                ||!(world.getEntity(wallet.ownerId()) instanceof VillagerEntity seller)||!(world.getEntity(city.leader()) instanceof VillagerEntity chief)
                ||!CityFoodScope.authorized(world,city.id(),chief.getUuid(),seller,treasury.barrelPos(),null))
            throw new IllegalStateException("economy-public-purchase-unavailable");
        requireAvailable(world,seller,"seller");
        requireAvailable(world,chief,"chief");
        if(!EmeraldLaborService.canObserveTreasury(world,chief,treasury))
            throw new IllegalStateException("economy-public-purchase-treasury-sight");
        if(seller.getPos().squaredDistanceTo(Vec3d.ofCenter(treasury.barrelPos()))>16||chief.squaredDistanceTo(seller)>24*24)
            throw new IllegalStateException("economy-public-purchase-range");
        if(!CityFoodScope.visibleResident(world,chief,seller)||!CityFoodScope.visibleResident(world,seller,chief)||!CityFoodScope.visible(world,seller,treasury.barrelPos()))
            throw new IllegalStateException("economy-public-purchase-sight");
        if(!world.getWorldBorder().contains(seller.getBlockPos())||!world.getWorldBorder().contains(chief.getBlockPos())||!world.getWorldBorder().contains(treasury.barrelPos()))
            throw new IllegalStateException("economy-public-purchase-border");
        var personal=EmeraldAccountService.paymentInventory(world,wallet);EmeraldAccountService.paymentInventory(world,treasury);
        if(personal.size()!=8||EmeraldLaborState.publicCargo(world,city.id(),seller.getUuid())!=0)throw new IllegalStateException("economy-public-purchase-private-obligation");
        long owed=labor.contracts().stream().filter(c->c.city().equals(city.id())&&c.stage()==EmeraldLaborState.Stage.OWED).mapToLong(EmeraldLaborState.Contract::wage).sum();
        return new Opportunity(city.id(),cities.knowledgeEpoch(city.id()),wallet,treasury,seller,chief,owed);
    }
    private static void requireAvailable(ServerWorld world,VillagerEntity resident,String role){
        var access=(VillagerDebugAccess)resident;
        String guard;
        if(!CityFoodScope.leaderAvailable(resident)||resident.getWorld()!=world||world.getEntity(resident.getUuid())!=resident)guard="unavailable";
        else if(!EmeraldLaborService.treasuryPurchaseChoiceAvailable(world,resident.getUuid())
                ||EmeraldEnterpriseProduction.busy(world,resident.getUuid())
                ||EmeraldSavingsService.actorConversationBusy(world,resident.getUuid()))guard="committed";
        else if(access.jev$personalFoodChoiceBusy())guard="food-choice";
        else if(access.jev$publicContactBusy())guard="public-contact";
        else if(access.jev$chiefSurveyActive())guard="survey";
        else if(!access.jev$canConsiderEnterprise())guard="activity";
        else if(!resident.getNavigation().isIdle())guard="navigating";
        else if(resident.getBrain().hasMemoryModule(MemoryModuleType.WALK_TARGET))guard="walk-target";
        else return;
        throw new IllegalStateException("economy-public-purchase-"+role+"-"+guard);
    }
    private static boolean within(long then,long now,long started,long nanos,long ticks,long seconds){return now>=then&&now-then<=ticks&&nanos>=started&&nanos-started<=TimeUnit.SECONDS.toNanos(seconds);}
    private void validate(ServerWorld world,Pending p){
        if(!within(p.tick,world.getTime(),p.started,System.nanoTime(),300,15))throw new IllegalStateException("economy-public-purchase-expired");
        var current=capture(world,p.source.wallet());
        if(!current.equals(p.source)||current.seller()!=p.source.seller()||current.chief()!=p.source.chief()
                ||!same(EmeraldAccountService.paymentInventory(world,current.wallet()),p.personalBefore)||!same(EmeraldAccountService.paymentInventory(world,current.treasury()),p.publicBefore))
            throw new IllegalStateException("economy-public-purchase-observation-changed");
    }
    private void submitSeller(ServerWorld world,Pending p){
        validate(world,p);if(!world.getServer().getTickManager().shouldTick()||!EmeraldDecisionService.available(world))return;
        p.choices=switch(p.stage){case INTENT->EmeraldTreasuryPurchaseChoices.intent();case LOT->EmeraldTreasuryPurchaseChoices.lots(p.available);case PRICE->EmeraldTreasuryPurchaseChoices.prices();default->throw new IllegalStateException("economy-invalid-purchase-stage");};
        p.sellerRequest=EmeraldDecisionService.request(world,sellerObservation(world,p),p.choices,EmeraldTreasuryPurchaseChoices.instructions(p.stage.name()),()->{try{if(pending!=p)return false;validate(world,p);return true;}catch(RuntimeException invalid){return false;}});
        if(p.sellerRequest!=null){p.requestTick=world.getTime();p.sellerRequests.add(p.sellerRequest.id());event(world,p,"SELLER_REQUESTED",p.stage.name(),null);}
    }
    static Integer ownMealCount(Inventory carried,boolean farmer) {
        // capture excludes all public cargo before this observation.
        var portions=CityFoodItems.consumable(carried,farmer?1:0,0);
        return portions==null?null:portions.total();
    }
    private static Map<String,Object> sellerObservation(ServerWorld world,Pending p){
        var source=p.source;var carried=EmeraldAccountService.paymentInventory(world,source.wallet());var food=((ResidentFoodAccess)source.seller()).jev$foodState();
        var obs=new LinkedHashMap<String,Object>();obs.put("schema","public-treasury-carrot-purchase-v1");obs.put("role","PERSONAL_SELLER_TO_TREASURY");obs.put("phase",p.stage.name());
        obs.put("termsId",p.terms.toString());obs.put("ordinaryDisposableCarrots",p.available);obs.put("ownFoodPortions",
                ownMealCount(carried,source.seller().getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER));
        obs.put("ownEmeralds",EmeraldAccountService.countEmeralds(carried).emeraldCount());obs.put("ownCashFlow",EmeraldPersonalCashFlow.observe(world,source.wallet(),source.seller().getUuid()));
        var hunger=ResidentHungerObservation.capture(world,source.seller());obs.put("hunger",hunger==null?null:hunger.facts());obs.put("pendingMeal",food.pending());obs.put("healthHp",source.seller().getHealth());
        obs.put("buyer",Map.of("role","TREASURY","chief",source.chief().getUuid().toString(),"cash","unknown","futurePurchase","unknown"));
        if(p.carrots>0)obs.put("offeredCarrots",p.carrots);obs.put("futureIncomeForecast","unknown");return Collections.unmodifiableMap(obs);
    }
    private boolean buyAvailable(ServerWorld world,Pending p){
        var treasury=EmeraldAccountService.paymentInventory(world,p.source.treasury());var personal=EmeraldAccountService.paymentInventory(world,p.source.wallet());
        return p.price<=EmeraldAccountService.countEmeralds(treasury).emeraldCount()-p.source.owed()
                &&EmeraldInventoryTrade.tradeSeedCarrots(copy(treasury),copy(personal),p.carrots,p.price).traded();
    }
    private TreasuryPurchaseSnapshot buyerObservation(ServerWorld world,Pending p){
        var source=p.source;var stock=EmeraldAccountService.paymentInventory(world,source.treasury());var city=CityRegistryState.lookup(world).residentOwner(source.chief().getUuid());
        var food=CityFoodObservation.capture(world,city,source.chief());long cash=EmeraldAccountService.countEmeralds(stock).emeraldCount();
        var facts=new LinkedHashMap<String,Object>();facts.put("source","incumbent-visible-nearby-treasury");facts.put("observedTick",world.getTime());facts.put("treasuryEmeralds",cash);
        facts.put("earnedWagesOwed",source.owed());facts.put("availableEmeralds",Math.max(0,cash-source.owed()));facts.put("publicCarrots",ResidentFoodState.carrots(stock));
        facts.put("reportedPendingMeals",food.pendingMeals());facts.put("foodReportsComplete",food.complete());facts.put("recentPublicPurchases",EmeraldEconomyState.get(world).publicPurchases(source.city()));
        p.buyOffered=buyAvailable(world,p);
        return new TreasuryPurchaseSnapshot(p.terms,CityFoodWorkFeedback.residentAlias(source.city(),source.seller().getUuid()),p.carrots,p.price,world.getTime(),Collections.unmodifiableMap(facts),p.buyOffered);
    }
    private void poll(ServerWorld world){
        var p=pending;validate(world,p);
        if(p.sellerRequest!=null&&!within(p.requestTick,world.getTime(),p.sellerRequest.started(),System.nanoTime(),40,2))throw new IllegalStateException("economy-public-purchase-seller-expired");
        if(p.buyerRequest!=null&&!within(p.buyerTick,world.getTime(),p.buyerStarted,System.nanoTime(),200,10))throw new IllegalStateException("economy-public-purchase-buyer-expired");
        if(!world.getServer().getTickManager().shouldTick())return;
        if(p.stage!=Stage.BUYER){
            if(p.sellerRequest==null){submitSeller(world,p);return;}if(!p.sellerRequest.answer().isDone())return;
            var answer=p.sellerRequest.answer().join();String choice=answer.choice();if(!p.choices.containsKey(choice))throw new IllegalStateException("economy-unoffered-choice");
            event(world,p,"SELLER_"+p.stage.name(),choice,answer.model());p.sellerRequest=null;
            if(choice.equals("WAIT")){finish(world,"seller-wait");return;}
            switch(p.stage){case INTENT->{if(!choice.equals("OFFER_TO_TREASURY"))throw new IllegalStateException("economy-unoffered-choice");p.stage=Stage.LOT;}
                case LOT->{p.carrots=Integer.parseInt(choice.substring(4));p.stage=Stage.PRICE;}
                case PRICE->{p.price=Integer.parseInt(choice.substring(6));p.stage=Stage.BUYER;event(world,p,"PUBLIC_QUOTE","published-exact-batch-total",answer.model());}
                default->throw new IllegalStateException("economy-invalid-purchase-stage");}return;
        }
        if(p.buyerRequest==null){
            var snapshot=buyerObservation(world,p);p.buyerRequest=VillageChiefService.get(world.getServer()).requestTreasuryPurchase(snapshot,()->{
                try{if(pending!=p)return false;validate(world,p);return p.buyOffered==buyAvailable(world,p);}catch(RuntimeException invalid){return false;}});
            if(p.buyerRequest!=null){p.buyerTick=world.getTime();p.buyerStarted=System.nanoTime();event(world,p,"BUYER_REQUESTED",p.buyOffered?"BUY_DECLINE_WAIT":"DECLINE_WAIT",null);}return;
        }
        if(!p.buyerRequest.answer().isDone())return;var answer=p.buyerRequest.answer().join();event(world,p,"BUYER",answer.action().name(),answer.model());
        if(answer.action()!=TreasuryPurchaseAnswer.Action.BUY){finish(world,"buyer-"+answer.action().name().toLowerCase(Locale.ROOT));return;}
        validate(world,p);if(!p.buyOffered||!buyAvailable(world,p))throw new IllegalStateException("economy-public-purchase-buy-unavailable");
        UUID paymentId=UUID.randomUUID();var receipt=new EmeraldEconomyState.PublicCarrotPurchase(p.source.city(),p.terms,paymentId,p.source.seller().getUuid(),p.source.chief().getUuid(),world.getTime(),p.carrots,p.price,p.sellerRequests,p.buyerRequest.ordinal());
        var result=purchase(EmeraldPaymentState.get(world),p.source.treasury().accountId(),p.source.wallet().accountId(),EmeraldAccountService.paymentInventory(world,p.source.treasury()),EmeraldAccountService.paymentInventory(world,p.source.wallet()),p.source.owed(),p.carrots,p.price,paymentId,world.getTime());
        if("traded".equals(result.get("status"))){
            var economy=EmeraldEconomyState.get(world);economy.recordPublicPurchase(receipt);economy.traded(p.source.city(),world.getTime(),p.carrots,p.price);
            var labor=EmeraldLaborState.get(world);labor.forgetObservation(p.source.city(),EmeraldLaborState.AssetKind.TREASURY,p.source.treasury().barrelPos());labor.reviewAfterSettlement(p.source.city(),world.getTime());
            var plan=((ResidentFoodPlanAccess)p.source.seller()).jev$foodPlanState();if(p.source.city().equals(plan.city()))plan.result(world.getTime(),"SELL_CARROTS_TO_TREASURY","received:"+p.price+":sold:"+p.carrots,true);
            var details=new LinkedHashMap<String,Object>(result);details.put("stage","SETTLED");details.put("termsId",p.terms.toString());details.put("seller",p.source.seller().getUuid().toString());details.put("chief",p.source.chief().getUuid().toString());details.put("sellerRequestIds",p.sellerRequests.stream().map(UUID::toString).toList());details.put("chiefRequestOrdinal",p.buyerRequest.ordinal());EmeraldLaborService.publicPurchaseEvent(world,details);
        }
        finish(world,(String)result.get("status"));
    }
    private static void event(ServerWorld world,Pending p,String stage,String result,String model){
        var event=new LinkedHashMap<String,Object>();event.put("operation","PUBLIC_CARROT_PURCHASE");event.put("stage",stage);event.put("result",result);event.put("termsId",p.terms.toString());event.put("seller",p.source.seller().getUuid().toString());event.put("chief",p.source.chief().getUuid().toString());if(p.carrots>0)event.put("carrots",p.carrots);if(p.price>0)event.put("emeralds",p.price);
        event.put("sellerRequestIds",p.sellerRequests.stream().map(UUID::toString).toList());if(p.sellerRequest!=null)event.put("sellerRequestId",p.sellerRequest.id().toString());if(p.buyerRequest!=null)event.put("chiefRequestOrdinal",p.buyerRequest.ordinal());if(model!=null)event.put("model",model);EmeraldLaborService.publicPurchaseEvent(world,event);
    }
    private void finish(ServerWorld world,String reason){var p=pending;if(p==null)return;pending=null;if(p.sellerRequest!=null)p.sellerRequest.answer().cancel(false);if(p.buyerRequest!=null)p.buyerRequest.answer().cancel(false);event(world,p,"END",reason,null);}
    public static void stopping(MinecraftServer server){var service=SERVICES.remove(server);if(service!=null)service.finish(server.getOverworld(),"server-stopping");}
    private static String safe(Throwable failure){while(failure instanceof CompletionException&&failure.getCause()!=null)failure=failure.getCause();if(failure instanceof JevFailure f)return f.category();String code=failure.getMessage();return code!=null&&code.matches("economy-[a-z-]+")?code:DeepSeekChiefClient.failureCode(failure);}
    private static List<ItemStack> image(Inventory inventory){var image=new ArrayList<ItemStack>();for(int i=0;i<inventory.size();i++)image.add(inventory.getStack(i).copy());return List.copyOf(image);}
    private static boolean same(Inventory inventory,List<ItemStack> image){if(inventory.size()!=image.size())return false;for(int i=0;i<image.size();i++)if(!ItemStack.areEqual(inventory.getStack(i),image.get(i)))return false;return true;}
    private static Inventory copy(Inventory inventory){var copy=new SimpleInventory(inventory.size());for(int i=0;i<inventory.size();i++)copy.setStack(i,inventory.getStack(i).copy());return copy;}

    static Map<String,Object> purchase(EmeraldPaymentState payments,UUID treasuryAccount,UUID sellerAccount,
            Inventory treasury,Inventory personal,long owed,int carrots,int price,UUID paymentId,long tick) {
        if(carrots<1||carrots>64||price<1||price>128||owed<0||treasuryAccount.equals(sellerAccount))
            throw new IllegalArgumentException("economy-invalid-public-purchase");
        var payment=new EmeraldPaymentState.Payment(paymentId,treasuryAccount,sellerAccount,price,tick,false,carrots);
        if(payments.check(payment,tick))return Map.of("status","duplicate","movedCarrots",0,"movedEmeralds",0);
        if(price>EmeraldAccountService.countEmeralds(treasury).emeraldCount()-owed)
            throw new IllegalStateException("economy-public-purchase-owed-wages");
        var result=EmeraldInventoryTrade.tradeSeedCarrots(treasury,personal,carrots,price);
        if(!result.traded())throw new IllegalStateException("economy-"+result.reason());
        payments.record(payment);
        return Map.of("status","traded","movedCarrots",result.carrots(),"movedEmeralds",result.emeralds(),
                "paymentId",paymentId.toString(),"operation","PUBLIC_CARROT_PURCHASE","persistence","normal-game-save");
    }
}
