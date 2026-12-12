package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.nbt.*;

/** Actual native facts and exact physical transitional images. None grants IO
 * or inventory reconstruction authority. */
public final class FoodActiveChildPickupDeathRuntimeFacts {
    private FoodActiveChildPickupDeathRuntimeFacts() { }
    public static byte[] deadResident(VillagerEntity resident) {
        if (resident == null || resident.getHealth() > 0 || resident.hasVehicle() || resident.hasPassengers()) throw invalid();
        var node = new NbtCompound();
        if (!resident.saveSelfNbt(node)) {
            // The held original may have completed its native death animation
            // while the real asynchronous ACK drained. Read that same object;
            // it is not reconstructed from a journal image.
            if(!resident.isRemoved()||resident.getRemovalReason()!=Entity.RemovalReason.KILLED||!resident.getType().isSaveable())throw invalid();
            var id=EntityType.getId(resident.getType());if(id==null||!"minecraft:villager".equals(id.toString()))throw invalid();
            resident.writeNbt(node);node.putString("id",id.toString());
        }
        return FoodInventoryImage.canonicalBytes(node, FoodTransactionWal.MAX_PAYLOAD_BYTES);
    }
    public static void target(FoodActiveChildPickupDeathContext c, FoodEndpointSnapshot.Projection raw,
            byte[] bytes, boolean requireDead) {
        var p=c.plan();
        if (!raw.entities().contains(p.targetUuid())) {
            requireAbsent(raw,p.targetUuid()); return;
        }
        var endpoint=raw.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(p.targetUuid())).findFirst().orElseThrow(FoodActiveChildPickupDeathRuntimeFacts::invalid);
        boolean before=endpoint.receipt().equals(p.targetBefore()) && FoodSourceScatterPlan.same(endpoint.image(),p.targetBeforeImage());
        boolean after=c.committed()!=null && endpoint.receipt().equals(c.committed().targetAfter()) && FoodSourceScatterPlan.same(endpoint.image(),p.targetAfterImage());
        boolean observed=endpoint.receipt().equals(c.observedReceipt()) && FoodSourceScatterPlan.same(endpoint.image(),c.actualImage());
        if (requireDead ? !observed : !before&&!after&&!observed) throw invalid();
        if(raw.births().stream().noneMatch(b->b.birth().equals(c.actualBirth()))
                ||raw.cancellations().stream().anyMatch(x->x.cancellation().identity().endpointId().equals(p.targetUuid()))) throw invalid();
        p.requireTarget(raw,endpoint.receipt(),endpoint.image());
        var node=rootEntity(bytes,p.targetUuid(),"minecraft:villager");
        if(!node.contains("Health",5)||!Float.isFinite(node.getFloat("Health"))||!node.contains("DeathTime",2)
                ||node.getShort("DeathTime")<0||requireDead&&node.getFloat("Health")>0)throw invalid();
    }
    public static void source(FoodScatterChildPickupPlan p, FoodEndpointSnapshot.Projection raw, byte[] bytes) {
        var item=raw.scatterItems().items().get(p.sourceUuid());var pos=raw.positions().get(p.sourceUuid());
        if(item==null||!item.isFinal()||!item.origin().equals(p.originalOrigin())||!item.receipt().equals(p.sourceBefore())
                ||!FoodSourceScatterPlan.same(item.image(),p.sourceBeforeImage())||pos==null
                ||Double.compare(pos.x(),p.sourceX())!=0||Double.compare(pos.y(),p.sourceY())!=0||Double.compare(pos.z(),p.sourceZ())!=0
                ||raw.births().stream().anyMatch(b->b.birth().identity().endpointId().equals(p.sourceUuid()))
                ||raw.cancellations().stream().anyMatch(c->c.cancellation().identity().endpointId().equals(p.sourceUuid())))throw invalid();
        var root=rootEntity(bytes,p.sourceUuid(),"minecraft:item");
        if(!root.contains("Health",2)||root.getShort("Health")<=0||!root.contains("PickupDelay",2)||root.getShort("PickupDelay")!=0)throw invalid();
    }
    public static void requireAbsent(FoodEndpointSnapshot.Projection raw,UUID id){
        if(raw.entities().contains(id)||raw.endpoints().stream().anyMatch(e->e.receipt().identity().endpointId().equals(id))
                ||raw.births().stream().anyMatch(e->e.birth().identity().endpointId().equals(id))
                ||raw.cancellations().stream().anyMatch(e->e.cancellation().identity().endpointId().equals(id)))throw invalid();
    }
    public static NbtCompound rootEntity(byte[] bytes,UUID id,String nativeId){
        final NbtCompound root;try{root=FoodSaveAdmissionBridge.decode(bytes);}catch(java.io.IOException e){throw invalid();}
        if(!(root.get("Entities") instanceof NbtList entities)||entities.getHeldType()!=10)throw invalid();
        NbtCompound found=null;
        for(var value:entities){var n=(NbtCompound)value;if(!n.containsUuid("UUID")||!n.getUuid("UUID").equals(id))continue;
            if(found!=null||!nativeId.equals(n.getString("id"))||n.contains("Passengers")&&(!(n.get("Passengers") instanceof NbtList ps)||!ps.isEmpty()))throw invalid();found=n;}
        if(found==null)throw invalid();return found;
    }
    private static IllegalStateException invalid(){return new IllegalStateException("food-child-death-native-facts");}
}
