package dev.zyzy.jev.city;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.brain.task.*;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** Only vanilla door interaction during one still-owned route, never a replacement Brain scheduler. */
final class OwnedRouteDoors {
    private Task<LivingEntity> task=OpenDoorsTask.create();
    private ServerWorld lastWorld;private long lastTick=Long.MIN_VALUE,runs,skips;
    private String result="unknown";
    void attempt(VillagerEntity actor,ServerWorld world,WalkTarget walk,Path path,Predicate<BlockPos> legal){
        if(lastWorld==world&&lastTick==world.getTime())return;
        lastWorld=world;lastTick=world.getTime();
        var brain=actor.getBrain();
        if(actor.getWorld()!=world||!world.getServer().isOnThread()||world.getEntity(actor.getUuid())!=actor
                ||brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=walk
                ||brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)!=path||actor.getNavigation().getCurrentPath()!=path){result="ownership-lost";skips++;return;}
        try {
            var remembered=brain.getOptionalRegisteredMemory(MemoryModuleType.DOORS_TO_CLOSE).orElse(Set.of());
            if(!allowedReads(path,remembered,world.getRegistryKey(),actor.getPos(),legal)){result="unresolved-unsafe-or-idle";skips++;return;}
            boolean ran=task.tryStarting(world,actor,world.getTime());
            if(ran)runs++;else skips++;result=ran?"native-task-ran":"native-task-idle";
        }catch(RuntimeException failed){result="unresolved-native-task";skips++;}
        finally{task.stop(world,actor,world.getTime());}
    }
    /** Position metadata only; no BlockState is read until every native access is inside the allowed loaded scope. */
    static boolean allowedReads(Path path,Set<GlobalPos> remembered,RegistryKey<World> dimension,Vec3d actor,Predicate<BlockPos> legal){
        if(path==null||path.getLength()<1||path.getLength()>128||path.isStart()||path.isFinished()||remembered.size()>128)return false;
        for(int i=0;i<path.getLength();i++)if(!legal.test(path.getNodePos(i)))return false;
        var last=path.getLastNode();var current=path.getCurrentNode();if(last==null||current==null)return false;
        var positions=new HashSet<BlockPos>();positions.add(last.getBlockPos());positions.add(current.getBlockPos());
        for(var pos:positions)if(!pos.isWithinDistance(actor,3))return false;
        for(var door:remembered)if(door.dimension()==dimension&&door.pos().isWithinDistance(actor,3))positions.add(door.pos());
        // Either referenced node may be the lower or upper half. Never discover its kind before this guard.
        for(var pos:positions)if(!legal.test(pos)||!legal.test(pos.up())||!legal.test(pos.down()))return false;
        return true;
    }
    void finish(){task=OpenDoorsTask.create();lastWorld=null;lastTick=Long.MIN_VALUE;result="inactive";}
    String debug(String prefix){return " "+prefix+"DoorTaskResult="+result+" "+prefix+"DoorTaskRuns="+runs+" "+prefix+"DoorTaskSkipped="+skips;}
}
