package dev.zyzy.jev.city;

import java.util.function.*;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;

/** One synchronous native call, not a saved route, destination-based claim or retry. */
public final class OwnedRouteRecalculation {
    private OwnedRouteRecalculation() { }
    public static final class Diagnostic {
        private String result="unknown";private Long tick;private long accepted;
        private String phase="unknown";private Boolean beforeWalk,beforeBrain,beforeNative,resultIsQuery;
        private BlockPos selected,nativeTarget,pathTarget,pathEnd;
        public long accepted(){return accepted;}
        private void entering(Permit p,EntityNavigation navigation){
            beforeWalk=p.actor().getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==p.walk();
            beforeBrain=p.actor().getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==p.path();
            beforeNative=navigation.getCurrentPath()==p.path();selected=p.point();record(p,navigation,"entered","entry",false,null);
        }
        private void record(Permit p,EntityNavigation navigation,String value,String samplePhase,boolean queryKnown,Path produced){
            result=value;phase=samplePhase;tick=p.actor().getWorld().getTime();if(value.equals("accepted-native"))accepted++;
            var current=navigation.getCurrentPath();resultIsQuery=queryKnown?current==produced:null;
            nativeTarget=copy(navigation.getTargetPos());pathTarget=current==null?null:copy(current.getTarget());pathEnd=current==null||current.getEnd()==null?null:copy(current.getEnd().getBlockPos());
        }
        private static BlockPos copy(BlockPos point){return point==null?null:point.toImmutable();}
        public String debug(String prefix){return " "+prefix+"RecalculationResult="+result+" "+prefix+"RecalculationTick="+tick+" "+prefix+"RecalculationAccepted="+accepted
                +" "+prefix+"RecalculationPhase="+phase+" "+prefix+"RecalculationBefore="+beforeWalk+"/"+beforeBrain+"/"+beforeNative
                +" "+prefix+"RecalculationResultIsQuery="+resultIsQuery+" "+prefix+"RecalculationSelected="+selected
                +" "+prefix+"RecalculationNativeTarget="+nativeTarget+" "+prefix+"RecalculationPathTarget="+pathTarget+" "+prefix+"RecalculationPathEnd="+pathEnd;}
    }
    /** The closures bind the original intent/token; neither can retarget a later intent. */
    public record Permit(VillagerEntity actor,WalkTarget walk,Path path,BlockPos point,BooleanSupplier sameIntent,
                         BooleanSupplier authorized,Predicate<Path> allowed,Consumer<Path> adopt,Runnable cancel,Diagnostic diagnostic){
        public Permit {point=point.toImmutable();}
    }
    public static Call begin(EntityNavigation navigation,Permit permit){
        if(permit!=null)permit.diagnostic().entering(permit,navigation);
        if(permit!=null&&(!permit.sameIntent().getAsBoolean()||!permit.authorized().getAsBoolean()
                ||!brainOwned(permit)||navigation!=permit.actor().getNavigation()||navigation.getCurrentPath()!=permit.path()
                ||!targetOwned(navigation,permit))){permit.diagnostic().record(permit,navigation,"ownership-lost-before","entry",false,null);permit=null;}
        return new Call(navigation,permit);
    }
    private static boolean brainOwned(Permit p){
        return p.actor().getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==p.walk()
                &&p.actor().getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==p.path();
    }
    private static boolean targetOwned(EntityNavigation navigation,Permit p){
        return p.point().equals(navigation.getTargetPos())&&((OwnedRouteInstallation.Access)navigation).jev$ownedRouteState().distance()==0;
    }
    private static boolean exact(Path candidate,BlockPos point){
        return candidate!=null&&candidate.reachesTarget()&&candidate.getLength()>0&&candidate.getLength()<=128&&candidate.getEnd()!=null
                &&point.equals(candidate.getTarget())&&point.equals(candidate.getEnd().getBlockPos());
    }
    public static final class Call implements AutoCloseable {
        private final EntityNavigation navigation;private Permit permit;private Path produced;
        private boolean queryRecorded,invalid,finished,closed;
        private Call(EntityNavigation navigation,Permit permit){this.navigation=navigation;this.permit=permit;}
        /** Called only by the native recalculatePath findPathTo invocation wrapper. */
        public void produced(Path actual){if(closed||finished)return;if(queryRecorded)invalid=true;queryRecorded=true;produced=actual;}
        public void invalidate(){invalid=true;}
        public void finish(){
            if(closed||finished)return;complete();finished=true;
        }
        private void complete(){
            var p=permit;if(p==null)return;
            var current=navigation.getCurrentPath();
            if(invalid){reject(p,"rejected-reentry");return;}
            if(!p.sameIntent().getAsBoolean()||!brainOwned(p)||!p.authorized().getAsBoolean()||!targetOwned(navigation,p)){
                reject(p,"rejected-authorization");return;
            }
            if(current==p.path()){p.diagnostic().record(p,navigation,"no-update","return",queryRecorded,produced);return;}
            // A later same-endpoint write is foreign unless it is this exact native query result.
            if(!queryRecorded||current!=produced){reject(p,"ownership-lost-result");return;}
            if(!exact(current,p.point())||!p.allowed().test(current)){reject(p,"rejected-path");return;}
            p.actor().getBrain().remember(MemoryModuleType.PATH,current);p.adopt().accept(current);
            p.diagnostic().record(p,navigation,"accepted-native","return",queryRecorded,produced);
        }
        private void reject(Permit p,String reason){
            p.diagnostic().record(p,navigation,reason,reason.equals("native-exception")?"exception":"return",queryRecorded,produced);
            // Never stop a result that was not actually returned by this invocation, or a later owner's path.
            if(queryRecorded&&produced!=null&&navigation.getCurrentPath()==produced&&p.sameIntent().getAsBoolean()&&brainOwned(p))navigation.stop();
            if(p.sameIntent().getAsBoolean())p.cancel().run();
        }
        @Override public void close(){
            if(closed)return;closed=true;
            try{if(!finished&&permit!=null)reject(permit,"native-exception");}
            finally{permit=null;produced=null;queryRecorded=false;}
        }
    }
}
