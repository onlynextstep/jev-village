package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.village.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Owned by the public labor service. One physical company inquiry, never a personal wallet or a route. */
final class EmeraldPublicProcurement {
    private record Opportunity(EmeraldEnterpriseState.Enterprise enterprise,VillagerEntity operator,VillagerEntity chief,Account company,Account treasury,long epoch) { }
    private static final class Pending {
        final Opportunity source;final UUID id;final long openedTick,openedNanos,quoteTick,quoteNanos;
        final List<ItemStack> companyBefore,publicBefore;final CompletableFuture<LaborAnswer> supplier;
        LaborAnswer quote;EmeraldDecisionService.Request buyer;long buyerTick;Map<String,String> choices;
        Pending(Opportunity source,UUID id,long tick,long nanos,List<ItemStack> company,List<ItemStack> stock,CompletableFuture<LaborAnswer> supplier,long now){
            this.source=source;this.id=id;openedTick=tick;openedNanos=nanos;companyBefore=company;publicBefore=stock;this.supplier=supplier;quoteTick=now;quoteNanos=System.nanoTime();
        }
    }
    private Pending pending;
    boolean active(){return pending!=null;}
    String phase(){return pending==null?"none":pending.quote==null?"SUPPLIER":"BUYER";}
    boolean owns(UUID actor){var p=pending;return p!=null&&(p.source.operator().getUuid().equals(actor)||p.source.chief().getUuid().equals(actor));}
    boolean forCity(UUID city){return pending!=null&&pending.source.enterprise().cityId().equals(city);}
    static boolean atBoth(Vec3d actor,BlockPos company,BlockPos treasury){
        return !company.equals(treasury)&&actor.squaredDistanceTo(Vec3d.ofCenter(company))<=16&&actor.squaredDistanceTo(Vec3d.ofCenter(treasury))<=16;
    }
    private static Opportunity capture(ServerWorld w,EmeraldEnterpriseState.Enterprise e,boolean managementPreview){
        EmeraldEnterpriseState.authorize(w,e,e.operatorId());
        var registry=EmeraldAccountRegistryState.lookup(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(e.operatorId());
        var company=registry==null?null:registry.enterprise(e.id());var treasury=registry==null?null:registry.treasury(e.cityId());
        if(city==null||!city.id().equals(e.cityId())||city.leader()==null||!city.foodEnabled()||!EmeraldLaborService.enabled(w,city.id())
                ||!VillageChiefService.get(w.getServer()).remoteMode()||company==null||company.kind()!=Kind.ENTERPRISE||!company.ownerId().equals(e.id())
                ||treasury==null||treasury.kind()!=Kind.TREASURY||!treasury.cityId().equals(e.cityId())||!company.barrelPos().equals(e.barrel())
                ||!(w.getEntity(e.operatorId()) instanceof VillagerEntity operator)||!(w.getEntity(city.leader()) instanceof VillagerEntity chief)
                ||!atBoth(operator.getPos(),company.barrelPos(),treasury.barrelPos())||!w.isChunkLoaded(e.barrel())||!city.allowsEdit(e.barrel())
                ||!CityFoodScope.authorized(w,city.id(),chief.getUuid(),operator,treasury.barrelPos(),null)
                ||chief.squaredDistanceTo(operator)>24*24||!CityFoodScope.visibleResident(w,chief,operator)||!CityFoodScope.visibleResident(w,operator,chief)
                ||!EmeraldLaborService.canObserveTreasury(w,chief,treasury)||!CityFoodScope.visible(w,operator,treasury.barrelPos())||!CityFoodScope.visible(w,operator,e.barrel())
                ||!((VillagerDebugAccess)operator).jev$canEnterprisePurchase(e.id(),e.operatorId(),e.version(),e.barrel())||((VillagerDebugAccess)chief).jev$personalFoodChoiceBusy()
                ||((VillagerDebugAccess)chief).jev$chiefSurveyActive()||((VillagerDebugAccess)chief).jev$publicContactBusy())
            throw new IllegalStateException("economy-company-public-opportunity-unavailable");
        if(EmeraldEnterpriseInquiry.actorConversationBusy(w,operator.getUuid())||EmeraldEnterpriseMarket.actorConversationBusy(w,operator.getUuid())
                ||EmeraldEnterpriseService.actorConversationBusy(w,operator.getUuid())&&!(managementPreview&&EmeraldEnterpriseService.managementOwns(w,e)))
            throw new IllegalStateException("economy-actor-private-conversation-busy");
        if(!chief.getUuid().equals(operator.getUuid()))EmeraldLaborService.requirePrivateConversationAvailable(w,chief.getUuid());
        return new Opportunity(e,operator,chief,company,treasury,cities.knowledgeEpoch(e.cityId()));
    }
    private static String facts(ServerWorld w,Opportunity p){
        var company=EmeraldAccountService.paymentInventory(w,p.company());var stock=EmeraldAccountService.paymentInventory(w,p.treasury());
        var food=((ResidentFoodAccess)p.operator()).jev$foodState();var goal=EmeraldEnterpriseBrainState.get(w).plan(p.enterprise().id());
        String own=p.enterprise().version()+"|"+p.epoch()+"|"+p.chief().getUuid()+"|"+EmeraldAccountService.countEmeralds(company).emeraldCount()+"|"
                +EmeraldLaborCargo.defaultCarrots(company)+"|"+EmeraldEnterpriseService.reserved(w,p.enterprise().id())+"|"+ResidentFoodState.carrots(stock)+"|"
                +EmeraldAccountService.countEmeralds(stock).emeraldCount()+"|"+EmeraldEnterpriseState.lookup(w).stats(p.enterprise().id())+"|"
                +food.meals()+"|"+food.pending()+"|"+food.hungerPhase()+"|"+p.operator().getHealth()+"|"+(goal==null?"unknown":goal.goal())+"|"+w.getTimeOfDay()/24000;
        var market=EmeraldEconomyState.lookup(w);
        return factKey(own,market==null?List.of():market.marketFeedback(p.enterprise().cityId()),EmeraldEnterpriseBrainState.get(w).procurementFacts(p.enterprise().id()));
    }
    static String factKey(String own,List<Map<String,Object>> publicResponses){return factKey(own,publicResponses,null);}
    /** Latest actual public terms only; response timestamps/outcomes never turn WAIT into a fresh request. */
    static String factKey(String own,List<Map<String,Object>> publicResponses,String processed){
        for(int i=publicResponses.size()-1;i>=0;i--){var row=publicResponses.get(i);var origin=row.get("termsOrigin");
            if(!(row.get("carrots") instanceof Number carrots)||!(row.get("emeralds") instanceof Number emeralds)
                    ||carrots.longValue()<1||emeralds.longValue()<1
                    ||!Set.of("SELLER_QUOTE","BUYER_COUNTER").contains(origin))continue;
            return own+"|publicTerms="+carrots.longValue()+":"+emeralds.longValue()+":"+origin;
        }
        // Retention loss carries no new terms. Keep only the old comparison suffix, never its old own-resource facts.
        int separator=processed==null?-1:processed.lastIndexOf("|publicTerms=");
        String previous=separator<0?"unknown":processed.substring(separator+13);
        if(!previous.matches("unknown|[1-9][0-9]*:[1-9][0-9]*:(SELLER_QUOTE|BUYER_COUNTER)"))previous="unknown";
        return own+"|publicTerms="+previous;
    }
    static boolean opportunity(ServerWorld w,EmeraldEnterpriseState.Enterprise e){
        try{var p=capture(w,e,true);return EmeraldEnterpriseService.availableWages(w,e)>0
                &&EmeraldLaborCargo.defaultCarrots(EmeraldAccountService.paymentInventory(w,p.treasury()))>0
                &&!facts(w,p).equals(EmeraldEnterpriseBrainState.get(w).procurementFacts(e.id()));}
        catch(RuntimeException unavailable){return false;}
    }
    Map<String,Object> begin(ServerWorld w,EmeraldEnterpriseState.Enterprise e,UUID id,long originalTick,long originalNanos){
        if(active())throw new IllegalStateException("economy-public-procurement-busy");
        var p=capture(w,e,false);if(!opportunity(w,e)||!within(originalTick,w.getTime(),originalNanos,System.nanoTime(),300,15))throw new IllegalStateException("economy-company-public-opportunity-unavailable");
        var company=EmeraldAccountService.paymentInventory(w,p.company());var stock=EmeraldAccountService.paymentInventory(w,p.treasury());
        var snapshot=supplierObservation(w,p,Math.min(64,EmeraldLaborCargo.defaultCarrots(stock)));
        var answer=VillageChiefService.get(w.getServer()).requestLabor(snapshot);
        if(answer==null)return Map.of("status","not-requested","reason","supplier-unavailable");
        pending=new Pending(p,id,originalTick,originalNanos,image(company),image(stock),answer,w.getTime());
        EmeraldEnterpriseBrainState.get(w).procurementFacts(e.id(),facts(w,p));record(w,pending,"ASK","awaiting-supplier","jev");
        return Map.of("status","inquiring","enterprise",e.id().toString(),"request",id.toString(),"resourcesMoved",0);
    }
    static LaborSnapshot supplierObservation(Map<String,Object> publicFacts,int max){return LaborSnapshot.procurement(publicFacts,max);}
    private static LaborSnapshot supplierObservation(ServerWorld w,Opportunity p,int max){
        var city=CityRegistryState.lookup(w).residentOwner(p.operator().getUuid());var food=CityFoodObservation.capture(w,city,p.chief());
        var stock=EmeraldAccountService.paymentInventory(w,p.treasury());var obs=new LinkedHashMap<String,Object>();
        obs.put("company",CityFoodWorkFeedback.residentAlias(city.id(),p.enterprise().id()).replaceFirst("^r","c"));
        obs.put("representative",CityFoodWorkFeedback.residentAlias(city.id(),p.operator().getUuid()));obs.put("purpose","hear company carrot procurement terms; no purchase accepted");
        obs.put("publicCarrots",EmeraldLaborCargo.defaultCarrots(stock));obs.put("goods","default-component carrots usable as planting seed");obs.put("treasuryEmeralds",EmeraldAccountService.countEmeralds(stock).emeraldCount());
        obs.put("reportedPendingMeals",food.pendingMeals());obs.put("foodReportsComplete",food.complete());
        obs.put("earnedWagesOwed",EmeraldLaborState.get(w).contracts().stream().filter(c->c.city().equals(city.id())&&c.stage()==EmeraldLaborState.Stage.OWED).mapToLong(EmeraldLaborState.Contract::wage).sum());
        obs.put("recentFoodTrades",EmeraldEconomyState.get(w).marketHistory(city.id()));obs.put("marketSettlementEvidence",EmeraldEconomyState.get(w).settlementEvidence(city.id()));
        return supplierObservation(Collections.unmodifiableMap(obs),max);
    }
    private void validate(ServerWorld w,Pending p){
        if(!within(p.openedTick,w.getTime(),p.openedNanos,System.nanoTime(),300,15))throw new IllegalStateException("economy-procurement-expired");
        var now=capture(w,p.source.enterprise(),false);
        if(!now.equals(p.source)||!same(EmeraldAccountService.paymentInventory(w,now.company()),p.companyBefore)
                ||!same(EmeraldAccountService.paymentInventory(w,now.treasury()),p.publicBefore))throw new IllegalStateException("economy-procurement-observation-changed");
    }
    void poll(ServerWorld w){
        var p=pending;if(p==null)return;
        try{validate(w,p);
            if(p.quote==null){
                if(!within(p.quoteTick,w.getTime(),p.quoteNanos,System.nanoTime(),200,10))throw new IllegalStateException("economy-procurement-supplier-expired");
                if(!p.supplier.isDone())return;var quote=p.supplier.join();
                record(w,p,"SUPPLIER",quote.action()+":carrots:"+quote.carrots()+":price:"+quote.price(),quote.model());
                if(quote.action()==LaborAnswer.Action.WAIT||quote.action()==LaborAnswer.Action.DECLINE){finish(w,"supplier-"+quote.action().name().toLowerCase(Locale.ROOT));return;}
                if(quote.action()!=LaborAnswer.Action.SELL)throw new IllegalStateException("economy-procurement-invalid-quote");p.quote=quote;return;
            }
            if(p.buyer==null){
                var company=EmeraldAccountService.paymentInventory(w,p.source.company());var stock=EmeraldAccountService.paymentInventory(w,p.source.treasury());
                p.choices=choices(company,stock,EmeraldEnterpriseService.reserved(w,p.source.enterprise().id()),p.quote.carrots(),p.quote.price());
                var obs=buyerObservation(EmeraldEnterpriseService.procurementObservation(w,p.source.enterprise()),p.quote.carrots(),p.quote.price(),EmeraldLaborCargo.defaultCarrots(stock));
                p.buyer=EmeraldDecisionService.request(w,obs,p.choices,BUY_INSTRUCTIONS);
                if(p.buyer!=null)p.buyerTick=w.getTime();return;
            }
            if(!within(p.buyerTick,w.getTime(),p.buyer.started(),System.nanoTime(),40,2))throw new IllegalStateException("economy-procurement-buyer-expired");
            if(!p.buyer.answer().isDone())return;var answer=p.buyer.answer().join();if(!p.choices.containsKey(answer.choice()))throw new IllegalStateException("economy-procurement-unoffered-choice");
            record(w,p,"BUYER",answer.choice(),answer.model());
            if(answer.choice().equals("BUY")){
                var result=purchase(EmeraldEnterpriseState.lookup(w),p.source.enterprise().id(),EmeraldPaymentState.get(w),p.source.company().accountId(),p.source.treasury().accountId(),
                        EmeraldAccountService.paymentInventory(w,p.source.company()),EmeraldAccountService.paymentInventory(w,p.source.treasury()),EmeraldEnterpriseService.reserved(w,p.source.enterprise().id()),p.quote.carrots(),p.quote.price(),p.id,w.getTime());
                if(result.get("status").equals("traded"))EmeraldEconomyState.get(w).traded(p.source.enterprise().cityId(),w.getTime(),p.quote.carrots(),p.quote.price());
                record(w,p,"SETTLED",result.toString(),"java-actual");finish(w,(String)result.get("status"));
            }else finish(w,answer.choice().toLowerCase(Locale.ROOT));
        }catch(RuntimeException failed){var reason=failed.getMessage();finish(w,"cancelled:"+(reason!=null&&reason.matches("economy-[a-z-]+")?reason:DeepSeekChiefClient.failureCode(failed)));}
    }
    static boolean within(long startTick,long tick,long started,long nanos,long ticks,long seconds){return tick>=startTick&&tick-startTick<=ticks&&nanos>=started&&nanos-started<=TimeUnit.SECONDS.toNanos(seconds);}
    static final String BUY_INSTRUCTIONS="You independently represent this company buying the exact quoted carrot batch from its public seller. BUY spends only existing unreserved COMPANY Emeralds and delivers into COMPANY barrel, never your private food or wallet. DECLINE/WAIT move nothing. Inquiry and supplier quotation are not consent or revenue. Future production requires separate decisions; no purchase or production is required. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    static Map<String,Object> buyerObservation(Map<String,Object> company,int carrots,int price,int publicSeeds){
        var obs=new LinkedHashMap<>(company);obs.put("procurement",Map.of("buyerRole","ENTERPRISE","carrots",carrots,"totalEmeralds",price,"goodsDestination","your-company-barrel","moneySource","unreserved-company-cash","publicSeedCarrots",publicSeeds));return Collections.unmodifiableMap(obs);
    }
    static Map<String,String> choices(Inventory company,Inventory treasury,int reserved,int carrots,int price){
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Do not purchase; no money or goods moved.");choices.put("DECLINE","Refuse this company quotation.");
        if(price<=EmeraldAccountService.countEmeralds(company).emeraldCount()-reserved&&EmeraldInventoryTrade.tradeSeedCarrots(copy(company),copy(treasury),carrots,price).traded())choices.put("BUY","Company pays exactly "+price+" Emeralds; "+carrots+" carrots enter company barrel.");
        return Collections.unmodifiableMap(choices);
    }
    static Map<String,Object> purchase(EmeraldEnterpriseState enterprises,UUID enterprise,EmeraldPaymentState payments,UUID companyAccount,UUID treasuryAccount,
            Inventory company,Inventory treasury,int reserved,int carrots,int price,UUID request,long tick){
        if(carrots<1||carrots>64||price<1||price>128||reserved<0||companyAccount.equals(treasuryAccount))throw new IllegalArgumentException("economy-invalid-procurement");
        var payment=new EmeraldPaymentState.Payment(request,companyAccount,treasuryAccount,price,tick,false,carrots);
        if(payments.check(payment,tick))return Map.of("status","duplicate","movedCarrots",0,"movedEmeralds",0);
        if(!enterprises.checkBusiness(enterprise,request,EmeraldEnterpriseState.Flow.PURCHASE,price))throw new IllegalStateException("economy-procurement-history-conflict");
        if(price>EmeraldAccountService.countEmeralds(company).emeraldCount()-reserved)throw new IllegalStateException("economy-procurement-reserved-cash");
        var result=EmeraldInventoryTrade.tradeSeedCarrots(company,treasury,carrots,price);if(!result.traded())throw new IllegalStateException("economy-"+result.reason());
        payments.record(payment);enterprises.recordBusiness(enterprise,request,EmeraldEnterpriseState.Flow.PURCHASE,price);
        return Map.of("status","traded","movedCarrots",result.carrots(),"movedEmeralds",result.emeralds(),"persistence","normal-game-save");
    }
    void finish(ServerWorld w,String result){var p=pending;if(p==null)return;pending=null;p.supplier.cancel(true);if(p.buyer!=null)p.buyer.answer().cancel(true);record(w,p,"END",result,"java-facts");}
    private static void record(ServerWorld w,Pending p,String stage,String result,String provider){EmeraldEnterpriseBrainState.get(w).roundEvent(p.openedTick,w.getTime(),p.source.enterprise().id(),p.source.operator().getUuid(),"PUBLIC_PROCUREMENT:"+stage,result,provider);}
    private static List<ItemStack> image(Inventory inventory){var rows=new ArrayList<ItemStack>();for(int i=0;i<inventory.size();i++)rows.add(inventory.getStack(i).copy());return List.copyOf(rows);}
    private static boolean same(Inventory inventory,List<ItemStack> rows){if(inventory.size()!=rows.size())return false;for(int i=0;i<rows.size();i++)if(!ItemStack.areEqual(inventory.getStack(i),rows.get(i)))return false;return true;}
    private static Inventory copy(Inventory source){var copy=new SimpleInventory(source.size());for(int i=0;i<source.size();i++)copy.setStack(i,source.getStack(i).copy());return copy;}
}
