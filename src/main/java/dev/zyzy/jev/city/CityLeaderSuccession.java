package dev.zyzy.jev.city;

import dev.zyzy.jev.JevMinecraft;
import dev.zyzy.jev.network.JevServerService;
import dev.zyzy.jev.village.*;
import dev.zyzy.jev.city.economy.EmeraldLaborService;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.Vec3d;

/** Current-map public nomination. Resident decisions remain in the ordinary Jev Controller. */
public final class CityLeaderSuccession {
    private static final Map<MinecraftServer,CityLeaderSuccession> SERVICES=new IdentityHashMap<>();
    private final Map<UUID,UUID> readers=new HashMap<>();
    private Pending pending;
    private record Pending(ServerWorld world,UUID city,CitySuccession.Vacancy vacancy,long epoch,long pointVersion,
                           List<VillagerEntity> candidates,long tick,long nanos,VillageChiefService.SuccessionRequest request) { }
    private static CityLeaderSuccession get(ServerWorld w){return SERVICES.computeIfAbsent(w.getServer(),s->new CityLeaderSuccession());}
    public static boolean busy(ServerWorld w,UUID actor){var s=SERVICES.get(w.getServer());return s!=null&&s.readers.containsKey(actor);}
    public static boolean reserve(ServerWorld w,UUID actor,UUID token){return get(w).readers.putIfAbsent(actor,token)==null;}
    public static void release(ServerWorld w,UUID actor,UUID token){var s=SERVICES.get(w.getServer());if(s!=null)s.readers.remove(actor,token);}
    public static boolean owns(ServerWorld w,UUID actor,UUID token){var s=SERVICES.get(w.getServer());return s!=null&&token.equals(s.readers.get(actor));}
    public static void release(MinecraftServer server){var s=SERVICES.remove(server);if(s!=null&&s.pending!=null)s.pending.request().answer().cancel(false);}
    public static Map<String,Object> configure(ServerWorld w,String name,boolean enabled){
        var registry=CityRegistryState.get(w);var city=registry.find(name);
        if(city==null||w!=w.getServer().getOverworld()||!w.getServer().isOnThread())throw new IllegalArgumentException("succession-city-unavailable");
        if(enabled&&(city.leader()==null||!VillageChiefService.get(w.getServer()).remoteMode()||!JevServerService.get(w.getServer()).foodRemoteRequired()
                ||!EmeraldLaborService.enabled(w,city.id())||!(w.getEntity(city.leader()) instanceof VillagerEntity leader)
                ||!CityFoodScope.leaderAvailable(leader)||!leader.getCommandTags().contains(VillageChiefService.CHIEF_TAG)))throw new IllegalArgumentException("succession-real-model-city-required");
        registry.configureSuccession(name,enabled);return registry.succession(city.id()).view();
    }
    private static boolean cityAvailable(ServerWorld w,CityRegistryState registry,CityRegistryState.City city){
        if(registry==null||!registry.writable()||city==null||city.leader()!=null||!city.foodEnabled())return false;
        var office=registry.succession(city.id());if(!office.enabled()||office.vacancy()==null)return false;
        if(!EmeraldLaborService.enabled(w,city.id())||!VillageChiefService.get(w.getServer()).remoteMode()||!JevServerService.get(w.getServer()).foodRemoteRequired())return false;
        var point=registry.publicPointNotice(city.id());
        return Boolean.FALSE.equals(city.residents().get(office.vacancy().former()))
                &&point!=null&&point.active()&&point.point().equals(city.center())&&city.allowsEdit(point.point());
    }
    private static boolean candidate(ServerWorld w,CityRegistryState.City city,VillagerEntity actor){
        return actor.getWorld()==w&&w.getEntity(actor.getUuid())==actor&&Boolean.TRUE.equals(city.residents().get(actor.getUuid()))
                &&city.contains(actor.getBlockPos())&&w.isChunkLoaded(actor.getBlockPos())&&VillageChiefService.get(w.getServer()).canAppointSuccessor(actor);
    }
    public static CitySuccession.Nomination invitation(ServerWorld w,VillagerEntity actor){
        var r=CityRegistryState.lookup(w);var city=r==null?null:r.residentOwner(actor.getUuid());if(!cityAvailable(w,r,city))return null;
        var n=r.succession(city.id()).nomination();var point=r.knownPublicPoint(actor.getUuid());
        return n!=null&&n.open(w.getTime())&&n.candidate().equals(actor.getUuid())&&point!=null&&point.version()==n.pointVersion()&&candidate(w,city,actor)?n:null;
    }
    public static boolean invitationMatches(ServerWorld w,VillagerEntity actor,UUID nomination){var n=invitation(w,actor);return n!=null&&n.id().equals(nomination);}
    public static boolean atPoint(ServerWorld w,VillagerEntity actor){
        var r=CityRegistryState.lookup(w);var point=r==null?null:r.knownPublicPoint(actor.getUuid());
        return point!=null&&w.isChunkLoaded(point.point())&&w.getWorldBorder().contains(point.point())
                &&actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(point.point()))<=4&&CityFoodScope.visible(w,actor,point.point());
    }
    public static Map<String,Object> publicInvitation(ServerWorld w,VillagerEntity actor){
        var n=invitation(w,actor);if(n==null)return null;var r=CityRegistryState.get(w);var city=r.residentOwner(actor.getUuid());var office=r.succession(city.id());
        var out=new LinkedHashMap<String,Object>();out.put("source","public-city-succession");out.put("city",city.id().toString());out.put("vacancy",office.vacancy().id().toString());
        out.put("nominationId",n.id().toString());out.put("charterVersion",office.charter());out.put("candidate",actor.getUuid().toString());out.put("publicPoint",r.knownPublicPoint(actor.getUuid()).publicView());
        out.put("publishedTick",n.published());out.put("expiresTick",n.expires());out.put("office","public city chief; no promised wage, private property or old permissions");return Collections.unmodifiableMap(out);
    }
    public static void residentResult(ServerWorld w,UUID city,UUID actor,UUID nomination,String stage,String result){
        var r=CityRegistryState.get(w);r.recordSuccessionResult(city,nomination+":"+stage+":"+result);
        JevMinecraft.LOGGER.info("Jev succession actor={} nomination={} stage={} result={} tick={}",actor,nomination,stage,result,w.getTime());
        if(result.equals("DECLINED"))r.finishSuccession(city,nomination,"DECLINED",w.getTime());
    }
    private static boolean fresh(Pending p){
        var w=p.world();var r=CityRegistryState.lookup(w);var city=r==null?null:r.all().stream().filter(c->c.id().equals(p.city())).findFirst().orElse(null);
        return cityAvailable(w,r,city)&&r.succession(p.city()).vacancy().equals(p.vacancy())&&r.knowledgeEpoch(p.city())==p.epoch()
                &&r.publicPointNotice(p.city()).version()==p.pointVersion()&&w.getTime()>=p.tick()&&w.getTime()-p.tick()<=200&&System.nanoTime()-p.nanos()<TimeUnit.SECONDS.toNanos(10)
                &&p.candidates().stream().allMatch(v->candidate(w,city,v));
    }
    public static void tick(MinecraftServer server){
        var w=server.getOverworld();var r=CityRegistryState.lookup(w);if(r==null||!r.writable())return;
        var service=get(w);var p=service.pending;
        if(p!=null){
            var city=r.all().stream().filter(c->c.id().equals(p.city())).findFirst().orElse(null);
            boolean fresh=fresh(p);
            if(!fresh){p.request().answer().cancel(false);service.pending=null;r.deferSuccession(p.city(),w.getTime()+1200);}
            else if(p.request().answer().isDone()&&server.getTickManager().shouldTick()){
                service.pending=null;r.deferSuccession(p.city(),w.getTime()+1200);
                try{
                    var answer=p.request().answer().join();
                    if(answer.waiting())r.recordSuccessionResult(p.city(),"institution:WAIT");
                    else{var v=p.candidates().get(answer.candidate());var id=v.getUuid();
                        if(candidate(w,city,v)){
                            var n=r.nominateSuccessor(p.city(),p.vacancy().id(),id,p.pointVersion(),w.getTime());
                            r.recordSuccessionResult(p.city(),n.id()+":NOMINATED");
                            JevMinecraft.LOGGER.info("Jev succession city={} vacancy={} nomination={} candidate={} institutionRequest={} tick={}",p.city(),p.vacancy().id(),n.id(),id,p.request().ordinal(),w.getTime());
                        }else r.recordSuccessionResult(p.city(),"institution:candidate-changed");}
                }catch(RuntimeException failed){r.recordSuccessionResult(p.city(),"institution:not-established");}
            }
        }
        for(var city:r.all()){
            var office=r.succession(city.id());var n=office.nomination();
            if(n!=null&&(!cityAvailable(w,r,city)||!n.open(w.getTime())||r.publicPointNotice(city.id()).version()!=n.pointVersion()
                    ||!Boolean.TRUE.equals(city.residents().get(n.candidate()))))r.finishSuccession(city.id(),n.id(),"INVALIDATED",w.getTime());
            if(!server.getTickManager().shouldTick()||service.pending!=null||!cityAvailable(w,r,city)||r.succession(city.id()).nomination()!=null||w.getTime()<r.succession(city.id()).nextRequest())continue;
            var chief=VillageChiefService.get(server);if(!chief.availableLabor())continue;
            var ids=new ArrayList<VillagerEntity>();for(var member:city.residents().entrySet())if(member.getValue()&&w.getEntity(member.getKey()) instanceof VillagerEntity v&&candidate(w,city,v))ids.add(v);
            if(ids.isEmpty())continue;
            var point=r.publicPointNotice(city.id());var snap=new SuccessionSnapshot(city.id(),office.vacancy().id(),office.vacancy().former(),office.charter(),point.version(),w.getTime(),
                    java.util.stream.IntStream.range(0,ids.size()).mapToObj(i->"n"+i).toList(),office.results());
            var request=chief.requestSuccession(snap,()->service.pending!=null&&fresh(service.pending));if(request!=null){service.pending=new Pending(w,city.id(),office.vacancy(),r.knowledgeEpoch(city.id()),point.version(),List.copyOf(ids),w.getTime(),System.nanoTime(),request);break;}
        }
    }
}
