package dev.zyzy.jev.city.economy;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.MinecraftDedicatedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.entity.EntityIndex;
import net.minecraft.world.entity.SimpleEntityLookup;
import static org.junit.jupiter.api.Assertions.*;

/** Real service pending objects and public ownership queries; no game ticks or model/world acceptance. */
class EmeraldActorCoordinationChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static Field field(Class<?> type,String name)throws Exception{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static <T>T allocate(Class<T> type)throws Exception{var u=Class.forName("sun.misc.Unsafe");return type.cast(u.getMethod("allocateInstance",Class.class).invoke(field(u,"theUnsafe").get(null),type));}
    private static Object nested(Class<?> owner,String name)throws Exception{return allocate(Class.forName(owner.getName()+"$"+name));}
    private static void set(Object object,String name,Object value)throws Exception{field(object.getClass(),name).set(object,value);}
    @SuppressWarnings("unchecked") private static Map<MinecraftServer,Object> services(Class<?> type)throws Exception{return(Map<MinecraftServer,Object>)field(type,"SERVICES").get(null);}
    private static Object create(Class<?> type)throws Exception{var c=type.getDeclaredConstructor();c.setAccessible(true);return c.newInstance();}
    private static Object call(Object object,Class<?> owner,String name,Object...args)throws Exception{
        var m=Arrays.stream(owner.getDeclaredMethods()).filter(x->x.getName().equals(name)).findFirst().orElseThrow();m.setAccessible(true);
        try{return m.invoke(object,args);}catch(InvocationTargetException failure){if(failure.getCause() instanceof RuntimeException e)throw e;throw failure;}
    }
    private static final class Fixture implements AutoCloseable {
        final MinecraftServer server;final ServerWorld world;final VillagerEntity operator,first,second;
        final Object market;
        Fixture()throws Exception{
            server=allocate(MinecraftDedicatedServer.class);world=allocate(ServerWorld.class);
            field(MinecraftServer.class,"serverThread").set(server,Thread.currentThread());field(MinecraftServer.class,"worlds").set(server,Map.of(World.OVERWORLD,world));
            field(ServerWorld.class,"server").set(world,server);field(World.class,"registryKey").set(world,World.OVERWORLD);
            var manager=allocate(ServerEntityManager.class);field(ServerEntityManager.class,"lookup").set(manager,new SimpleEntityLookup<>(new EntityIndex<Entity>(),null));field(ServerWorld.class,"entityManager").set(world,manager);
            operator=actor();first=actor();second=actor();market=create(EmeraldEnterpriseMarket.class);services(EmeraldEnterpriseMarket.class).put(server,market);
        }
        VillagerEntity actor()throws Exception{var v=allocate(VillagerEntity.class);field(Entity.class,"world").set(v,world);v.setUuid(UUID.randomUUID());return v;}
        Object buyer(VillagerEntity v)throws Exception{var c=Class.forName(EmeraldEnterpriseMarket.class.getName()+"$Buyer").getDeclaredConstructors()[0];c.setAccessible(true);return c.newInstance(null,v);}
        Object negotiation()throws Exception{var n=nested(EmeraldEnterpriseMarket.class,"Negotiation");set(n,"operator",operator);set(n,"buyers",List.of(buyer(first),buyer(second)));set(n,"buyer",buyer(first));set(market,"pending",n);return n;}
        EmeraldEnterpriseState.Enterprise enterprise(UUID actor){return new EmeraldEnterpriseState.Enterprise(UUID.randomUUID(),UUID.randomUUID(),actor,actor,new BlockPos(1,64,1),new BlockPos(2,64,1),List.of(new BlockPos(3,64,1)),true,1);}
        Object labor()throws Exception{var c=EmeraldLaborService.class.getDeclaredConstructor(MinecraftServer.class);c.setAccessible(true);var s=c.newInstance(server);services(EmeraldLaborService.class).put(server,s);return s;}
        public void close()throws Exception{for(var type:List.of(EmeraldEnterpriseMarket.class,EmeraldEnterpriseInquiry.class,EmeraldEnterpriseService.class,EmeraldLaborService.class))services(type).remove(server);}
    }
    void realConversationParticipantsDoNotReserveTheCandidateList()throws Exception{
        try(var f=new Fixture()){
            var n=f.negotiation();
            assertTrue(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.operator.getUuid()));
            assertTrue(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.first.getUuid()));
            assertFalse(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.second.getUuid()),"An unselected visible buyer is not a party to this negotiation");
            set(n,"buyer",null);assertFalse(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.first.getUuid()));
            set(n,"buyerRequestedQuote",true);assertTrue(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.first.getUuid()),"An actual requester is a party before LOT picks the quote");
            assertFalse(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.second.getUuid()));
            set(f.market,"pending",null);assertFalse(EmeraldEnterpriseMarket.actorConversationBusy(f.world,f.operator.getUuid()));
            var management=create(EmeraldEnterpriseService.class);services(EmeraldEnterpriseService.class).put(f.server,management);
            var p=nested(EmeraldEnterpriseService.class,"Pending");set(p,"enterprise",f.enterprise(f.operator.getUuid()));set(p,"actor",f.operator.getUuid());
            set(p,"wageCandidates",List.of(new EmeraldEnterpriseService.WorkerCandidate(f.first.getUuid(),"farmer","ready"),new EmeraldEnterpriseService.WorkerCandidate(f.second.getUuid(),"farmer","ready")));set(management,"pending",p);
            assertTrue(EmeraldEnterpriseService.actorConversationBusy(f.world,f.operator.getUuid()));assertFalse(EmeraldEnterpriseService.actorConversationBusy(f.world,f.first.getUuid()));
            set(p,"worker",f.first.getUuid());assertTrue(EmeraldEnterpriseService.actorConversationBusy(f.world,f.first.getUuid()));assertFalse(EmeraldEnterpriseService.actorConversationBusy(f.world,f.second.getUuid()));
            set(management,"pending",null);
            var inquiry=create(EmeraldEnterpriseInquiry.class);services(EmeraldEnterpriseInquiry.class).put(f.server,inquiry);
            var constructor=Class.forName(EmeraldEnterpriseInquiry.class.getName()+"$Pending").getDeclaredConstructors()[0];constructor.setAccessible(true);
            set(inquiry,"pending",constructor.newInstance(f.first.getUuid(),UUID.randomUUID(),0L,Map.of(),Map.of(),List.of(f.enterprise(f.operator.getUuid())),null));
            assertTrue(EmeraldEnterpriseInquiry.actorConversationBusy(f.world,f.first.getUuid()));assertFalse(EmeraldEnterpriseInquiry.actorConversationBusy(f.world,f.operator.getUuid()));
            set(inquiry,"pending",null);var labor=f.labor();
            constructor=Class.forName(EmeraldLaborService.class.getName()+"$ChiefPending").getDeclaredConstructors()[0];constructor.setAccessible(true);
            set(labor,"chiefPending",constructor.newInstance(f.world,0L,UUID.randomUUID(),f.operator,null,List.of(),List.of(f.first),List.of(f.second),0L,System.nanoTime(),List.of(),new java.util.concurrent.CompletableFuture<>(),List.of(),List.of(),false,null));
            assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.operator.getUuid()));
            assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()));assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.second.getUuid()));
            set(labor,"chiefPending",null);var grant=nested(EmeraldLaborService.class,"GrantPending");set(grant,"chief",f.operator);set(grant,"recipient",f.first);set(labor,"grantPending",grant);
            assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()));assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.second.getUuid()));
            set(labor,"grantPending",null);
        }
    }
    void oppositeServicesRejectOccupiedActorsButTheirOwnPendingContinues()throws Exception{
        try(var f=new Fixture()){
            var labor=f.labor();var proposal=nested(EmeraldLaborService.class,"WorkerPending");set(proposal,"chief",f.operator);set(proposal,"worker",f.first);set(proposal,"contract",UUID.randomUUID());set(labor,"workerPending",proposal);
            assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()));assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.second.getUuid()));
            var failure=assertThrows(IllegalStateException.class,()->EmeraldEnterpriseMarket.start(f.world,UUID.randomUUID(),f.first.getUuid()));
            assertEquals("economy-enterprise-actor-public-busy",failure.getMessage(),"Public creation guard runs before market authority/asset access");
            EmeraldLaborService.requirePrivateConversationAvailable(f.world,f.first.getUuid(),f.operator.getUuid());
            var review=nested(EmeraldLaborService.class,"ReviewPending");set(review,"proposal",proposal);set(labor,"workerPending",null);set(labor,"reviewPending",review);
            assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()));EmeraldLaborService.requirePrivateConversationAvailable(f.world,f.first.getUuid());
            set(labor,"reviewPending",null);
            var procurement=field(EmeraldLaborService.class,"procurement").get(labor);
            var opportunityType=Class.forName(EmeraldPublicProcurement.class.getName()+"$Opportunity");var opportunityConstructor=opportunityType.getDeclaredConstructors()[0];opportunityConstructor.setAccessible(true);
            var opportunity=opportunityConstructor.newInstance(f.enterprise(f.operator.getUuid()),f.operator,f.first,null,null,0L);
            var pendingConstructor=Class.forName(EmeraldPublicProcurement.class.getName()+"$Pending").getDeclaredConstructors()[0];pendingConstructor.setAccessible(true);
            set(procurement,"pending",pendingConstructor.newInstance(opportunity,UUID.randomUUID(),0L,System.nanoTime(),List.of(),List.of(),new java.util.concurrent.CompletableFuture<>(),0L));
            assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.operator.getUuid()));assertTrue(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()));
            assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.second.getUuid()));
            failure=assertThrows(IllegalStateException.class,()->EmeraldEnterpriseMarket.start(f.world,UUID.randomUUID(),f.first.getUuid()));
            assertEquals("economy-enterprise-actor-public-busy",failure.getMessage(),"Actual public company quotation owns its supplier, not every resident");
            EmeraldLaborService.requirePrivateConversationAvailable(f.world,f.operator.getUuid(),f.first.getUuid());
            set(procurement,"pending",null);
            EmeraldLaborService.stopping(f.server);assertFalse(EmeraldLaborService.actorConversationBusy(f.world,f.first.getUuid()),"Normal service stop removes only its ephemeral participants");
            labor=f.labor();f.negotiation();
            failure=assertThrows(IllegalStateException.class,()->EmeraldLaborService.requirePrivateConversationAvailable(f.world,f.first.getUuid()));
            assertEquals("economy-actor-private-conversation-busy",failure.getMessage());
            EmeraldLaborService.requirePrivateConversationAvailable(f.world,f.second.getUuid());
            var captured=proposal;
            failure=assertThrows(IllegalStateException.class,()->call(null,EmeraldLaborService.class,"validateProposal",f.world,captured));
            assertEquals("economy-actor-private-conversation-busy",failure.getMessage(),"Actual public consumption rejects before any inventory or work effect");
            var management=nested(EmeraldEnterpriseService.class,"Pending");set(management,"enterprise",f.enterprise(f.first.getUuid()));
            assertDoesNotThrow(()->call(null,EmeraldEnterpriseService.class,"requirePublicActorsAvailable",f.world,management),"Private pending does not reject itself");
            assertFalse(EmeraldLaborService.actorUnavailableForPrivateConversation(f.world,f.second.getUuid()));
        }
    }
}
