package dev.zyzy.jev.city;

import java.lang.reflect.InvocationTargetException;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.Entity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityComingOfAgeTest {
    @Test void explicitChildRecruitmentKeepsMembershipWhileLeadershipStillRequiresAnAdult() throws Throwable {
        var runtime=Class.forName("dev.zyzy.jev.city.economy.EmeraldCodecTestRuntime");
        var method=runtime.getDeclaredMethod("run",String.class,String.class);method.setAccessible(true);
        try { method.invoke(null,"dev.zyzy.jev.city.CityComingOfAgeChecks","childMembershipAndAdultBoundary"); }
        catch(InvocationTargetException failure) { throw failure.getCause(); }
    }
}

/** Actual native age/data tracker plus the command validator and ordinary membership codec; no running world. */
class CityComingOfAgeChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private static java.lang.reflect.Field field(Class<?> type,String name)throws Exception{
        var value=type.getDeclaredField(name);value.setAccessible(true);return value;
    }
    private static <T> T allocate(Class<T> type)throws Exception{
        var access=field(sun.misc.Unsafe.class,"theUnsafe");
        return type.cast(((sun.misc.Unsafe)access.get(null)).allocateInstance(type));
    }
    void childMembershipAndAdultBoundary()throws Exception{
        var world=allocate(ServerWorld.class);var child=allocate(VillagerEntity.class);
        field(Entity.class,"world").set(child,world);field(Entity.class,"uuid").set(child,new UUID(71,72));
        var pos=new BlockPos(0,65,0);field(Entity.class,"blockPos").set(child,pos);
        var tracker=new DataTracker.Builder(child);
        // Entity's constructor registers these base values before the native virtual initializer.
        for(var row:java.util.Map.of("FLAGS",(Object)(byte)0,"AIR",300,"NAME_VISIBLE",false,
                "CUSTOM_NAME",java.util.Optional.empty(),"SILENT",false,"NO_GRAVITY",false,
                "POSE",net.minecraft.entity.EntityPose.STANDING,"FROZEN_TICKS",0).entrySet()) {
            @SuppressWarnings("unchecked") var key=(net.minecraft.entity.data.TrackedData<Object>)field(Entity.class,row.getKey()).get(null);
            tracker.add(key,row.getValue());
        }
        var init=VillagerEntity.class.getDeclaredMethod("initDataTracker",DataTracker.Builder.class);
        init.setAccessible(true);init.invoke(child,tracker);field(Entity.class,"dataTracker").set(child,tracker.build());
        field(PassiveEntity.class,"breedingAge").setInt(child,-1);
        assertTrue(child.isBaby());assertTrue(child.isAlive());
        assertSame(child,CityCommands.recruitable(child,world));
        assertThrows(IllegalArgumentException.class,()->CityCommands.adultResident(child,world));
        var members=new CityRegistryState();var city=members.create("ComingOfAge",pos,32,"plains",false);
        members.recruit(city.name(),child.getUuid(),child.getBlockPos());
        var saved=members.writeNbt(new NbtCompound(),null);
        members=CityRegistryState.fromNbt(saved,null);
        assertEquals(city.id(),members.residentOwner(child.getUuid()).id());
        assertTrue(members.find(city.name()).residents().get(child.getUuid()));
        assertNull(members.residentOwner(new UUID(81,82)),"Nearby outsiders are not enrolled by membership lookup");
        field(PassiveEntity.class,"breedingAge").setInt(child,0);
        assertFalse(child.isBaby());assertSame(child,CityCommands.adultResident(child,world));
        assertEquals(saved,members.writeNbt(new NbtCompound(),null),"An age observation does not rewrite membership or invent assets");
        var otherWorld=allocate(ServerWorld.class);
        assertThrows(IllegalArgumentException.class,()->CityCommands.recruitable(child,otherWorld));
        assertThrows(IllegalArgumentException.class,()->CityCommands.recruitable(null,world));
    }
}
