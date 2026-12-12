package dev.zyzy.jev.city;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Native block-drop context only. No preview loot roll and no global villager gathering change. */
public final class WoodMaterialDrops {
    private WoodMaterialDrops(){}
    public record Origin(UUID city,UUID resource,UUID harvester,BlockPos source,String item){
        public Origin{source=source.toImmutable();if(city==null||resource==null||!Set.of("minecraft:oak_log","minecraft:oak_sapling").contains(item)
                ||item.equals("minecraft:oak_log")!=(harvester!=null))throw new IllegalArgumentException("wood-origin");}
        public NbtCompound nbt(){var n=new NbtCompound();n.putInt("schema",1);n.putUuid("city",city);n.putUuid("resource",resource);if(harvester!=null)n.putUuid("harvester",harvester);n.putLong("source",source.asLong());n.putString("item",item);return n;}
        public static Origin read(NbtCompound n){try{if(!n.contains("schema",3)||n.getInt("schema")!=1||!n.contains("source",4)||!n.contains("item",8)
                ||!n.getKeys().equals(n.containsUuid("harvester")?Set.of("schema","city","resource","harvester","source","item"):Set.of("schema","city","resource","source","item")))return null;
            return new Origin(n.getUuid("city"),n.getUuid("resource"),n.containsUuid("harvester")?n.getUuid("harvester"):null,BlockPos.fromLong(n.getLong("source")),n.getString("item"));}catch(RuntimeException invalid){return null;}}
    }
    public interface Access {Origin jev$woodOrigin();void jev$woodOrigin(Origin origin);UUID jev$woodPickupOwner();UUID jev$woodThrower();}
    private record Context(BlockState state,World world,BlockPos pos,Entity actor){}
    private static final ThreadLocal<Context> CURRENT=new ThreadLocal<>();
    public static void drop(BlockState state,World world,BlockPos pos,Entity actor,Runnable nativeDrop){var before=CURRENT.get();CURRENT.set(new Context(state,world,pos.toImmutable(),actor));try{nativeDrop.run();}finally{if(before==null)CURRENT.remove();else CURRENT.set(before);}}
    public static boolean spawn(World world,Entity entity,Supplier<Boolean> nativeSpawn){
        var c=CURRENT.get();Origin origin=null;
        if(c!=null&&c.world()==world&&world instanceof ServerWorld w&&w==w.getServer().getOverworld()&&w.getServer().isOnThread()&&entity instanceof ItemEntity item
                &&entity.getPos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(c.pos()))<=2.25){
            var state=WoodMaterialState.lookup(w);
            if(state!=null&&state.writable()&&((c.actor()==null&&c.state().isOf(Blocks.OAK_LEAVES)&&WoodMaterialItems.plain(item.getStack(),Items.OAK_SAPLING))
                    ||c.actor()!=null&&c.state().isOf(Blocks.OAK_LOG)&&WoodMaterialItems.plain(item.getStack(),Items.OAK_LOG))){
                var cities=CityRegistryState.lookup(w);
                for(var city:cities==null?List.<CityRegistryState.City>of():cities.all())for(var resource:state.forCity(city.id())){
                    if(resource.contains(c.pos())&&WoodMaterialState.allowed(w,city,c.pos())&&(c.actor()==null||resource.logs().containsKey(c.pos())&&c.actor().getUuid().equals(WoodMaterialWork.currentHarvester(w,c.pos()))))
                        origin=new Origin(city.id(),resource.id(),c.actor()==null?null:c.actor().getUuid(),c.pos(),net.minecraft.registry.Registries.ITEM.getId(item.getStack().getItem()).toString());
                }
            }
        }
        if(origin!=null)((Access)entity).jev$woodOrigin(origin);boolean spawned=nativeSpawn.get();
        if(!spawned&&origin!=null)((Access)entity).jev$woodOrigin(null);return spawned;
    }
}
