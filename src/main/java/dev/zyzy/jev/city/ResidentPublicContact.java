package dev.zyzy.jev.city;

import dev.zyzy.jev.debug.NavigationPreviewAccess;
import java.util.*;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** One actor's finite trip to the exact institutionally known point, never a purchase or chief order. */
public final class ResidentPublicContact {
    public record Target(ServerWorld world,UUID city,UUID leader,long epoch,long noticeVersion,long goalRevision,BlockPos point,UUID token,UUID nomination){
        public Target(ServerWorld world,UUID city,UUID leader,long epoch,long noticeVersion,long goalRevision,BlockPos point,UUID token){this(world,city,leader,epoch,noticeVersion,goalRevision,point,token,null);}
        public Target{Objects.requireNonNull(world);Objects.requireNonNull(city);point=point.toImmutable();Objects.requireNonNull(token);if(epoch<0||noticeVersion<1||(nomination==null?goalRevision<1:goalRevision!=0))throw new IllegalArgumentException("public-contact-target");}
    }
    public record Completion(UUID token,String result,boolean moved) { }
    private final VillagerEntity actor;
    private final OwnedRouteDoors doors=new OwnedRouteDoors();
    private final OwnedRouteRecalculation.Diagnostic recalculation=new OwnedRouteRecalculation.Diagnostic();
    private String lastInstall="unknown";
    private Long lastDiagnosticTick;
    private Boolean lastOwnWalk,lastOwnBrainPath,lastOwnNativePath;
    private BlockPos lastSelected,lastNativeTarget,lastPathTarget,lastPathEnd;
    private Target target;
    private WalkTarget walk;private Path path;private Vec3d start;
    private long until,accepted,moved,arrived,cancelled,previewChecks,previewChanges;
    private boolean movementRecorded;
    private Completion completion;
    private String outcome="none",candidate="unknown";
    public ResidentPublicContact(VillagerEntity actor){this.actor=actor;}
    public boolean active(){return target!=null;}
    public Target current(){return target;}
    public Completion completion(UUID token){return completion!=null&&completion.token().equals(token)?completion:null;}
    public boolean moved(UUID token){return active()&&target.token().equals(token)&&movementRecorded;}
    public Target candidate(){
        if(active()||!(actor.getWorld() instanceof ServerWorld world)){candidate="busy";return null;}
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(actor.getUuid());
        var notice=registry==null?null:registry.knownPublicPoint(actor.getUuid());
        if(notice==null){candidate="address-unknown";return null;}
        var plan=((ResidentFoodPlanAccess)actor).jev$foodPlanState();
        var selected=new Target(world,city.id(),city.leader(),registry.knowledgeEpoch(city.id()),notice.version(),plan.view().revision(),notice.point(),UUID.randomUUID());
        if(!authorized(selected)){candidate="unavailable";return null;}
        double distance=actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(selected.point()));
        if(distance<=4){candidate="at-point";return null;}
        if(preview(selected)==null){candidate="route-unavailable";return null;}
        candidate="route-available";return selected;
    }
    public Target successionCandidate(UUID nomination){
        if(active()||!(actor.getWorld() instanceof ServerWorld world))return null;
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(actor.getUuid());var point=registry==null?null:registry.knownPublicPoint(actor.getUuid());
        if(point==null||!CityLeaderSuccession.invitationMatches(world,actor,nomination))return null;
        var target=new Target(world,city.id(),city.leader(),registry.knowledgeEpoch(city.id()),point.version(),0,point.point(),UUID.randomUUID(),nomination);
        if(!authorized(target)||actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(point.point()))<=4||preview(target)==null)return null;return target;
    }
    public boolean authorized(Target selected){
        if(selected==null||selected.world()!=selected.world().getServer().getOverworld()||actor.getWorld()!=selected.world()||!selected.world().getServer().isOnThread()
                ||selected.world().getEntity(actor.getUuid())!=actor||!CityFoodScope.leaderAvailable(actor))return false;
        var registry=CityRegistryState.lookup(selected.world());var city=registry==null?null:registry.residentOwner(actor.getUuid());
        var notice=registry==null?null:registry.knownPublicPoint(actor.getUuid());var plan=((ResidentFoodPlanAccess)actor).jev$foodPlanState();
        return registry!=null&&registry.writable()&&city!=null&&city.foodEnabled()&&city.id().equals(selected.city())
                &&Objects.equals(city.leader(),selected.leader())&&city.contains(actor.getBlockPos())
                &&registry.knowledgeEpoch(city.id())==selected.epoch()&&notice!=null&&notice.version()==selected.noticeVersion()
                &&notice.point().equals(selected.point())
                &&(selected.nomination()!=null?CityLeaderSuccession.invitationMatches(selected.world(),actor,selected.nomination()):city.id().equals(plan.city())&&!plan.view().goal().equals("UNPLANNED")&&plan.view().revision()==selected.goalRevision())
                &&validDestination(selected,city);
    }
    private boolean validDestination(Target selected,CityRegistryState.City city){
        return city.allowsEdit(selected.point())&&selected.world().isChunkLoaded(selected.point())
                &&selected.world().getWorldBorder().contains(selected.point())
                &&actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(selected.point()))<=48*48;
    }
    private Path preview(Target selected){
        if(!authorized(selected))return null;
        var city=CityRegistryState.get(selected.world()).residentOwner(actor.getUuid());var navigation=actor.getNavigation();
        var access=(NavigationPreviewAccess)navigation;var before=access.jev$navigationPreviewSnapshot();
        var beforePath=navigation.getCurrentPath();var beforeWalk=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        try{return access.jev$withNavigationPreview(()->{
            var found=navigation.findPathTo(selected.point(),0);
            if(found==null||!found.reachesTarget()||found.getEnd()==null||!found.getEnd().getBlockPos().equals(selected.point())||found.getLength()>128)return null;
            for(int i=0;i<found.getLength();i++){var node=found.getNodePos(i);
                if(!city.allowsEdit(node)||!selected.world().isChunkLoaded(node)||!selected.world().getWorldBorder().contains(node))return null;}
            return found;
        });}finally{previewChecks++;
            if(!before.equals(access.jev$navigationPreviewSnapshot())||beforePath!=navigation.getCurrentPath()
                    ||beforeWalk!=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null))previewChanges++;
        }
    }
    private boolean validPath(Target selected,CityRegistryState.City city,Path found){
        if(!authorized(selected)||found==null||!found.reachesTarget()||found.getEnd()==null||found.getLength()<1||found.getLength()>128
                ||!selected.point().equals(found.getTarget())||!selected.point().equals(found.getEnd().getBlockPos()))return false;
        for(int i=0;i<found.getLength();i++){var node=found.getNodePos(i);
            if(!city.allowsEdit(node)||!selected.world().isChunkLoaded(node)||!selected.world().getWorldBorder().contains(node))return false;}
        return true;
    }
    public boolean routeAvailable(Target selected){return !active()&&preview(selected)!=null;}
    public boolean start(Target selected){
        if(active()||!authorized(selected))return false;
        var city=CityRegistryState.get(selected.world()).residentOwner(actor.getUuid());
        var installation=OwnedRouteInstallation.install(actor.getNavigation(),selected.point(),.5,found->validPath(selected,city,found));
        lastInstall=installation.diagnostic();captureDiagnostic(selected.point());
        var installed=installation.installed();if(installed==null){lastNativeTarget=installation.nativeTarget();lastPathTarget=installation.pathTarget();lastPathEnd=installation.pathEnd();return false;}
        var ownedWalk=new WalkTarget(selected.point(),.5F,1);
        target=selected;walk=ownedWalk;path=installed;start=actor.getPos();until=selected.world().getTime()+600;
        movementRecorded=false;completion=null;accepted++;outcome="moving";
        actor.getBrain().remember(MemoryModuleType.WALK_TARGET,walk);actor.getBrain().remember(MemoryModuleType.PATH,path);return true;
    }
    public void runDoors(boolean context){
        if(!holdsNavigation(context))return;
        var world=target.world();var city=CityRegistryState.get(world).residentOwner(actor.getUuid());
        doors.attempt(actor,world,walk,path,pos->city.allowsEdit(pos)&&!world.isOutOfHeightLimit(pos)&&world.isChunkLoaded(pos)&&world.getWorldBorder().contains(pos));
    }
    private void captureDiagnostic(BlockPos selected){
        lastDiagnosticTick=actor.getWorld() instanceof ServerWorld currentWorld?currentWorld.getTime():null;
        var current=actor.getNavigation().getCurrentPath();lastSelected=selected;lastNativeTarget=actor.getNavigation().getTargetPos();
        lastPathTarget=current==null?null:current.getTarget();lastPathEnd=current==null||current.getEnd()==null?null:current.getEnd().getBlockPos();
        if(active()){lastOwnWalk=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk;
            lastOwnBrainPath=actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path;lastOwnNativePath=current==path;}
        else lastOwnWalk=lastOwnBrainPath=lastOwnNativePath=null;
    }
    private boolean routeContext(boolean context){return active()&&context&&authorized(target)&&target.world().getTime()<until;}
    public boolean holdsNavigation(boolean context){
        return routeContext(context)
                &&actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk
                &&actor.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path
                &&actor.getNavigation().getCurrentPath()==path;
    }
    public OwnedRouteRecalculation.Permit nativeRecalculation(java.util.function.BooleanSupplier context){
        if(!active()||!holdsNavigation(context.getAsBoolean()))return null;
        var selected=target;var oldPath=path;var oldWalk=walk;
        return new OwnedRouteRecalculation.Permit(actor,oldWalk,oldPath,selected.point(),
                ()->target==selected&&path==oldPath&&walk==oldWalk,
                ()->routeContext(context.getAsBoolean()),
                found->validPath(selected,CityRegistryState.get(selected.world()).residentOwner(actor.getUuid()),found),
                found->path=found,()->cancel(selected.token(),"unavailable"),recalculation);
    }
    public boolean tick(boolean context){
        if(!active())return false;
        if(!context||!authorized(target)){cancel(target.token(),"unavailable");return false;}
        var brain=actor.getBrain();var current=actor.getNavigation().getCurrentPath();
        var remembered=brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);
        if(brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=walk
                ||current!=null&&current!=path||remembered!=null&&remembered!=path){cancel(target.token(),"replaced");return false;}
        double distance=actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(target.point()));
        if(!movementRecorded&&start.squaredDistanceTo(Vec3d.ofBottomCenter(target.point()))-distance>1){movementRecorded=true;moved++;}
        if(distance<=4){arrived++;finish("arrived");return true;}
        if(target.world().getTime()>=until){cancel(target.token(),"timeout");return false;}
        if(current==null){cancel(target.token(),"unavailable");return false;}return true;
    }
    public void cancel(UUID token,String reason){if(!active()||!target.token().equals(token))return;cancelled++;finish(reason);}
    private void finish(String result){
        captureDiagnostic(target.point());doors.finish();
        var brain=actor.getBrain();if(result.equals("water-survival"))NativeWaterSurvival.releaseExact(actor,walk,path);
        else if(brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk){
            brain.forget(MemoryModuleType.WALK_TARGET);if(actor.getNavigation().getCurrentPath()==path)actor.getNavigation().stop();
            if(brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path)brain.forget(MemoryModuleType.PATH);
        }
        completion=new Completion(target.token(),result,movementRecorded);outcome=result;target=null;walk=null;path=null;start=null;
    }
    public String debug(){return " publicContactActive="+active()+" publicContactCandidate="+candidate+" publicContactResult="+outcome
            +" publicContactAccepted="+accepted+" publicContactMoved="+moved+" publicContactArrived="+arrived+" publicContactCancelled="+cancelled
            +" publicContactPreviewChecks="+previewChecks+" publicContactPreviewChanges="+previewChanges
            +" publicContactDiagnosticTick="+lastDiagnosticTick+" publicContactInstall="+lastInstall+" publicContactOwnWalk="+lastOwnWalk+" publicContactOwnBrainPath="+lastOwnBrainPath+" publicContactOwnNativePath="+lastOwnNativePath
            +" publicContactSelected="+lastSelected+" publicContactNativeTarget="+lastNativeTarget+" publicContactPathTarget="+lastPathTarget+" publicContactPathEnd="+lastPathEnd
            +doors.debug("publicContact")+recalculation.debug("publicContact");}
}
