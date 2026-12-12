package dev.zyzy.jev.city.durability;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import java.security.*;
import java.util.*;

/** Immutable terminal observation payload, NOT proof of an actual Minecraft event,
 * WAL durability, route absence or disk write. The server owner must compare the
 * frozen actual save payload and native split/spawn observations before authorizing it.
 * This first codec is an append payload; journal replay support must be added by its owner.
 */
public final class FoodTerminalRecord {
    public enum Kind { CANCEL_UNDELIVERED, DESTROY_DELIVERED, SOURCE_SCATTER, SOURCE_DESTROYED, ITEM_DESTROYED }
    public enum Presence { PRESENT, ABSENT }
    public record Route(UUID workerGeneration,String storageType,String dimension,int chunkX,int chunkZ,
                        long captureOrdinal,long worldTick,String payloadHash) {
        public Route {
            Objects.requireNonNull(workerGeneration);
            if (!Set.of("chunk","entities").contains(storageType) || !"minecraft:overworld".equals(dimension)
                    || captureOrdinal<1 || worldTick<0 || !hash(payloadHash)) throw invalid();
        }
    }
    public record Endpoint(FoodEndpointReceipt before,FoodEndpointReceipt after,
                           FoodInventoryImage beforeImage,FoodInventoryImage afterImage,
                           Presence presence,Route route) {
        public Endpoint {
            Objects.requireNonNull(before);Objects.requireNonNull(after);Objects.requireNonNull(beforeImage);
            Objects.requireNonNull(presence);Objects.requireNonNull(route);
            if (!before.identity().equals(after.identity()) || !before.journalId().equals(after.journalId())
                    || (!before.equals(after) && !after.isSuccessorOf(before))
                    || !route.dimension.equals(after.identity().dimension())
                    || (presence==Presence.PRESENT)!=(afterImage!=null)
                    || (afterImage!=null && beforeImage.size()!=afterImage.size())) throw invalid();
            if(presence==Presence.PRESENT && (after.phase()==FoodEndpointReceipt.Phase.DESTROYED
                    || after.phase()==FoodEndpointReceipt.Phase.SCATTERED))throw invalid();
            if(presence==Presence.ABSENT
                    && after.phase()!=FoodEndpointReceipt.Phase.DESTROYED && after.phase()!=FoodEndpointReceipt.Phase.SCATTERED) throw invalid();
        }
    }
    /** Full actual ItemEntity stack, including ordinary material sharing that stack.
     * lotQuantity is a provenance-assigned share, never inferred from stack count.
     */
    public record Drop(FoodEndpointReceipt receipt,FoodInventoryImage actualStack,int lotQuantity,Presence presence,Route route) {
        public Drop {
            Objects.requireNonNull(receipt);Objects.requireNonNull(actualStack);Objects.requireNonNull(presence);Objects.requireNonNull(route);
            if(receipt.identity().kind()!=FoodEndpointReceipt.Kind.ITEM || actualStack.size()!=1
                    || lotQuantity<1 || lotQuantity>2 || !"entities".equals(route.storageType)
                    || !route.dimension.equals(receipt.identity().dimension())
                    || (presence==Presence.PRESENT && receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED)
                    || (presence==Presence.ABSENT && receipt.phase()!=FoodEndpointReceipt.Phase.DESTROYED)) throw invalid();
        }
    }
    /** Native split provenance for the original reserved source slot, in actual execution order. */
    public record Split(int sourceSlot,int beforeCount,int afterCount,UUID actualItemUuid,FoodInventoryImage actualStack) {
        public Split {
            Objects.requireNonNull(actualItemUuid);Objects.requireNonNull(actualStack);
            if(sourceSlot<0 || beforeCount<1 || afterCount<0 || afterCount>=beforeCount || actualStack.size()!=1) throw invalid();
        }
    }
    private final UUID transaction,operation;
    private final long ordinal;
    private final boolean delivered;
    private final Kind kind;
    private final Endpoint source,target;
    private final Map<UUID,Drop> drops;
    private final String parentHash,previousHash,headHash;
    private final byte[] encoded;
    private FoodTerminalRecord(FoodPickupRecord parent,FoodTerminalRecord previous,UUID operation,long ordinal,
                               Kind kind,boolean delivered,Endpoint source,Endpoint target,Map<UUID,Drop> drops,List<Split> splits) {
        transaction=parent.transactionId();this.operation=operation;this.ordinal=ordinal;this.kind=kind;this.delivered=delivered;
        this.source=source;this.target=target;this.drops=Map.copyOf(drops);
        parentHash=digest(parent.encode());previousHash=previous==null?FoodEndpointReceipt.ZERO_HASH:previous.headHash;
        var n=new NbtCompound();n.putInt("schema",1);n.putUuid("transaction",transaction);n.putUuid("operation",operation);
        n.putLong("ordinal",ordinal);n.putString("kind",kind.name());n.putBoolean("delivered",delivered);
        n.putString("parent",parentHash);n.putString("previous",previousHash);n.put("source",endpoint(source));n.put("target",endpoint(target));
        var children=new NbtList();drops.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry->{
            var d=entry.getValue();var tag=new NbtCompound();tag.putUuid("uuid",entry.getKey());tag.put("receipt",d.receipt.toNbt());
            tag.putByteArray("stack",d.actualStack.bytes());tag.putInt("share",d.lotQuantity);tag.putString("presence",d.presence.name());
            tag.put("route",route(d.route));children.add(tag);
        });n.put("drops",children);
        var provenance=new NbtList();for(var split:splits){var tag=new NbtCompound();tag.putInt("slot",split.sourceSlot);
            tag.putInt("before",split.beforeCount);tag.putInt("after",split.afterCount);tag.putUuid("uuid",split.actualItemUuid);
            // Components are already retained by the parent source slot. Repeating
            // a large component payload for every ordinary native split is unnecessary.
            tag.putString("stackHash",split.actualStack.digest());provenance.add(tag);}n.put("splits",provenance);
        encoded=FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES);headHash=digest(encoded);
    }
    public static FoodTerminalRecord create(FoodPickupRecord parent,FoodTerminalRecord previous,UUID operation,long ordinal,
            Kind kind,boolean delivered,Endpoint source,Endpoint target,List<Drop> manifest,List<Split> splits,
            RegistryWrapper.WrapperLookup lookup) {
        Objects.requireNonNull(parent);Objects.requireNonNull(operation);Objects.requireNonNull(kind);
        Objects.requireNonNull(source);Objects.requireNonNull(target);Objects.requireNonNull(manifest);Objects.requireNonNull(splits);
        if(ordinal<1 || manifest.size()>2 || splits.size()>16 || !source.after.identity().equals(parent.sourceBefore().identity())
                || !target.after.identity().equals(parent.targetBefore().identity())
                || !source.after.journalId().equals(parent.journalId()) || !target.after.journalId().equals(parent.journalId())
                || (previous==null?ordinal!=1:ordinal!=previous.ordinal+1 || !previous.transaction.equals(parent.transactionId())
                    || !previous.parentHash.equals(digest(parent.encode())) || previous.operation.equals(operation)
                    || previous.delivered && !delivered)) throw invalid();
        if(previous!=null){continued(previous.source,source);continued(previous.target,target);}
        if(parent.transactionId().equals(target.before.transactionId()) && target.before.phase()==FoodEndpointReceipt.Phase.APPLIED && !delivered)throw invalid();
        if(parent.transactionId().equals(source.before.transactionId()) && source.before.phase()==FoodEndpointReceipt.Phase.APPLIED
                && !exact(source.beforeImage,parent.sourceAfterImage()))throw invalid();
        if(!"chunk".equals(source.route.storageType) || !"entities".equals(target.route.storageType)
                || source.route.chunkX!=(source.after.identity().x()>>4) || source.route.chunkZ!=(source.after.identity().z()>>4)
                || (!exact(source.beforeImage,parent.sourceBeforeImage()) && !exact(source.beforeImage,parent.sourceAfterImage()))
                || !exact(target.beforeImage,delivered?parent.targetAfterImage():parent.targetBeforeImage())
                || (source.afterImage!=null && !exact(source.afterImage,kind==Kind.CANCEL_UNDELIVERED?parent.sourceBeforeImage():parent.sourceAfterImage()))
                || (target.afterImage!=null && !exact(target.afterImage,delivered?parent.targetAfterImage():parent.targetBeforeImage())))throw invalid();
        var drops=new LinkedHashMap<UUID,Drop>();
        var cargo=parent.sourceBeforeImage().decodeStacks(lookup).get(parent.sourceSlot());
        for(var drop:manifest){
            var stack=drop.actualStack.decodeStacks(lookup).getFirst();var identity=drop.receipt.identity();
            if(drops.put(identity.endpointId(),drop)!=null || !drop.receipt.journalId().equals(parent.journalId())
                    || !parent.transactionId().equals(drop.receipt.transactionId()) || !identity.cityId().equals(source.after.identity().cityId())
                    || identity.endpointId().equals(source.after.identity().endpointId()) || identity.endpointId().equals(target.after.identity().endpointId())
                    || !ItemStack.areItemsAndComponentsEqual(cargo,stack) || stack.getCount()<drop.lotQuantity) throw invalid();
        }
        if(previous!=null)for(var old:previous.drops.entrySet()){
            var next=drops.get(old.getKey());
            if(next==null || next.lotQuantity!=old.getValue().lotQuantity || !exact(next.actualStack,old.getValue().actualStack)
                    || (!next.receipt.equals(old.getValue().receipt) && !next.receipt.isSuccessorOf(old.getValue().receipt))
                    || (old.getValue().presence==Presence.ABSENT && next.presence!=Presence.ABSENT)) throw invalid();
        }
        if(drops.values().stream().mapToInt(Drop::lotQuantity).sum()>parent.quantity())throw invalid();
        if(kind==Kind.CANCEL_UNDELIVERED && (delivered || !drops.isEmpty() || source.presence!=Presence.PRESENT
                || !exact(source.afterImage,parent.sourceBeforeImage())))throw invalid();
        if(kind==Kind.DESTROY_DELIVERED && (!delivered || target.presence!=Presence.ABSENT))throw invalid();
        if(kind==Kind.SOURCE_DESTROYED && source.presence!=Presence.ABSENT)throw invalid();
        if(kind==Kind.SOURCE_SCATTER){
            if(delivered || source.presence!=Presence.ABSENT || !exact(source.beforeImage,parent.sourceBeforeImage())
                    || previous!=null && !previous.drops.isEmpty())throw invalid();
            int remaining=cargo.getCount(),reserved=parent.quantity();Set<UUID> seen=new HashSet<>();
            for(var split:splits){
                var stack=split.actualStack.decodeStacks(lookup).getFirst();int share=Math.min(reserved,stack.getCount());
                if(split.sourceSlot!=parent.sourceSlot() || split.beforeCount!=remaining || !seen.add(split.actualItemUuid)
                        || stack.getCount()!=split.beforeCount-split.afterCount || !ItemStack.areItemsAndComponentsEqual(cargo,stack))throw invalid();
                var drop=drops.get(split.actualItemUuid);
                if(share>0 && (drop==null || drop.lotQuantity!=share || !exact(drop.actualStack,split.actualStack)
                        || drop.presence!=Presence.PRESENT))throw invalid();
                if(share==0 && drop!=null)throw invalid();
                remaining=split.afterCount;reserved-=share;
            }
            if(remaining!=0 || reserved!=0 || drops.values().stream().mapToInt(Drop::lotQuantity).sum()!=parent.quantity())throw invalid();
        }else if(!splits.isEmpty())throw invalid();
        if(kind==Kind.ITEM_DESTROYED && (previous==null || drops.size()!=previous.drops.size()
                || drops.entrySet().stream().noneMatch(e->e.getValue().presence==Presence.ABSENT
                   && previous.drops.get(e.getKey()).presence==Presence.PRESENT)))throw invalid();
        if(kind!=Kind.SOURCE_SCATTER && (previous==null?!drops.isEmpty():drops.size()!=previous.drops.size()))throw invalid();
        return new FoodTerminalRecord(parent,previous,operation,ordinal,kind,delivered,source,target,drops,List.copyOf(splits));
    }
    private static void continued(Endpoint old,Endpoint next){
        if(!next.before.equals(old.after) || (old.presence==Presence.ABSENT && next.presence!=Presence.ABSENT)
                || (old.afterImage!=null && !exact(old.afterImage,next.beforeImage)))throw invalid();
    }
    public byte[] encode(){return encoded.clone();}
    public String headHash(){return headHash;}
    public long ordinal(){return ordinal;}
    public UUID operation(){return operation;}
    public Kind kind(){return kind;}
    public boolean delivered(){return delivered;}
    public Endpoint source(){return source;}
    public Endpoint target(){return target;}
    public Map<UUID,Drop> drops(){return drops;}
    private static boolean exact(FoodInventoryImage a,FoodInventoryImage b){return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());}
    private static NbtCompound endpoint(Endpoint endpoint){var n=new NbtCompound();n.put("before",endpoint.before.toNbt());n.put("after",endpoint.after.toNbt());
        n.putByteArray("beforeImage",endpoint.beforeImage.bytes());if(endpoint.afterImage!=null)n.putByteArray("afterImage",endpoint.afterImage.bytes());
        n.putString("presence",endpoint.presence.name());n.put("route",route(endpoint.route));return n;}
    private static NbtCompound route(Route route){var n=new NbtCompound();n.putUuid("worker",route.workerGeneration);n.putString("storage",route.storageType);
        n.putString("dimension",route.dimension);n.putInt("x",route.chunkX);n.putInt("z",route.chunkZ);n.putLong("ordinal",route.captureOrdinal);
        n.putLong("tick",route.worldTick);n.putString("payload",route.payloadHash);return n;}
    private static String digest(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
    private static boolean hash(String value){return value!=null&&value.matches("[a-f0-9]{64}");}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-terminal-record-invalid");}
}
