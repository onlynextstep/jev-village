package dev.zyzy.jev.city.durability;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

import java.util.*;

/** Immutable PREPARE payload, validated against actual before receipts and complete slot images. */
public final class FoodPickupRecord {
    public static final int MAX_BYTES = 47 * 1024;
    private static final Set<String> FIELDS = Set.of("schema", "journal", "transaction", "operation", "sourceReceipt",
            "targetReceipt", "sourceBefore", "sourceAfter", "targetBefore", "targetAfter", "sourceSlot", "targetSlot",
            "quantity", "provider", "generation");
    private final UUID journalId, transactionId, operationId;
    private final FoodEndpointReceipt sourceBefore, targetBefore;
    private final FoodInventoryImage sourceBeforeImage, sourceAfterImage, targetBeforeImage, targetAfterImage;
    private final int sourceSlot, targetSlot, quantity;
    private final String provider;
    private final long controllerGeneration;
    private final byte[] encoded;

    private FoodPickupRecord(UUID journal, UUID tx, UUID op, FoodEndpointReceipt source, FoodEndpointReceipt target,
                             FoodInventoryImage sourceBeforeImage, FoodInventoryImage sourceAfterImage,
                             FoodInventoryImage targetBeforeImage, FoodInventoryImage targetAfterImage,
                             int sourceSlot, int targetSlot, int quantity, String provider, long generation) {
        journalId=journal; transactionId=tx; operationId=op; sourceBefore=source; targetBefore=target;
        this.sourceBeforeImage=sourceBeforeImage; this.sourceAfterImage=sourceAfterImage;
        this.targetBeforeImage=targetBeforeImage; this.targetAfterImage=targetAfterImage;
        this.sourceSlot=sourceSlot; this.targetSlot=targetSlot; this.quantity=quantity;
        this.provider=provider; controllerGeneration=generation;
        encoded=FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);
    }

    public UUID journalId() { return journalId; }
    public UUID transactionId() { return transactionId; }
    public UUID operationId() { return operationId; }
    public FoodEndpointReceipt sourceBefore() { return sourceBefore; }
    public FoodEndpointReceipt targetBefore() { return targetBefore; }
    public FoodInventoryImage sourceBeforeImage() { return sourceBeforeImage; }
    public FoodInventoryImage sourceAfterImage() { return sourceAfterImage; }
    public FoodInventoryImage targetBeforeImage() { return targetBeforeImage; }
    public FoodInventoryImage targetAfterImage() { return targetAfterImage; }
    public int sourceSlot() { return sourceSlot; }
    public int targetSlot() { return targetSlot; }
    public int quantity() { return quantity; }
    public String provider() { return provider; }
    public long controllerGeneration() { return controllerGeneration; }
    public byte[] encode() { return encoded.clone(); }

    public static FoodPickupRecord create(UUID journal, UUID tx, UUID operation, FoodEndpointReceipt source,
            FoodEndpointReceipt target, FoodInventoryImage sourceBefore, FoodInventoryImage sourceAfter,
            FoodInventoryImage targetBefore, FoodInventoryImage targetAfter, int sourceSlot, int targetSlot,
            int quantity, String provider, long generation, RegistryWrapper.WrapperLookup lookup) {
        if (journal==null || tx==null || operation==null || source==null || target==null
                || sourceBefore==null || sourceAfter==null || targetBefore==null || targetAfter==null
                || provider==null || !Set.of("jev","jev-test","rule-based").contains(provider) || generation<0 || quantity<1 || quantity>2
                || !journal.equals(source.journalId()) || !journal.equals(target.journalId())
                || source.identity().kind()!=FoodEndpointReceipt.Kind.BARREL || target.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT
                || !source.identity().cityId().equals(target.identity().cityId())
                || !source.identity().dimension().equals(target.identity().dimension())
                || source.identity().endpointId().equals(target.identity().endpointId())
                || terminal(source) || terminal(target)
                || sourceBefore.size()!=sourceAfter.size() || targetBefore.size()!=targetAfter.size()
                || sourceSlot<0 || sourceSlot>=sourceBefore.size() || targetSlot<0 || targetSlot>=targetBefore.size()) throw invalid();
        var beforeSource=sourceBefore.decodeStacks(lookup); var beforeTarget=targetBefore.decodeStacks(lookup);
        var cargo=beforeSource.get(sourceSlot);
        if (!cargo.isOf(Items.CARROT) || cargo.getCount()<quantity) throw invalid();
        var destination=beforeTarget.get(targetSlot);
        if ((!destination.isEmpty() && !ItemStack.areItemsAndComponentsEqual(cargo,destination))
                || destination.getCount()+quantity>cargo.getMaxCount()) throw invalid();
        beforeSource.set(sourceSlot,cargo.getCount()==quantity?ItemStack.EMPTY:cargo.copyWithCount(cargo.getCount()-quantity));
        beforeTarget.set(targetSlot,cargo.copyWithCount(destination.getCount()+quantity));
        // Every other slot and component must remain byte-exact; totals alone are insufficient.
        if (!Arrays.equals(FoodInventoryImage.fromStacks(beforeSource,lookup).bytes(),sourceAfter.bytes())
                || !Arrays.equals(FoodInventoryImage.fromStacks(beforeTarget,lookup).bytes(),targetAfter.bytes())) throw invalid();
        return new FoodPickupRecord(journal,tx,operation,source,target,sourceBefore,sourceAfter,targetBefore,targetAfter,
                sourceSlot,targetSlot,quantity,provider,generation);
    }

    /** No live change. Prefer compatible partial stack to an empty slot, using one source and target slot. */
    public static Optional<FoodPickupRecord> plan(UUID journal, UUID tx, UUID operation, FoodEndpointReceipt source,
            FoodEndpointReceipt target, Inventory sourceInventory, Inventory targetInventory, int maxQuantity,
            String provider, long generation, RegistryWrapper.WrapperLookup lookup) {
        if(maxQuantity<0 || maxQuantity>2)throw invalid();
        if(maxQuantity==0)return Optional.empty();
        if(sourceInventory==targetInventory)throw invalid();
        var sourceImage=FoodInventoryImage.capture(sourceInventory,lookup);
        var targetImage=FoodInventoryImage.capture(targetInventory,lookup);
        var sourceStacks=sourceImage.decodeStacks(lookup); var targetStacks=targetImage.decodeStacks(lookup);
        for(int from=0;from<sourceStacks.size();from++) {
            var cargo=sourceStacks.get(from); if(!cargo.isOf(Items.CARROT))continue;
            for(int pass=0;pass<2;pass++)for(int to=0;to<targetStacks.size();to++) {
                var current=targetStacks.get(to);
                if(pass==0?(current.isEmpty()||!ItemStack.areItemsAndComponentsEqual(cargo,current)):!current.isEmpty())continue;
                if(!targetInventory.isValid(to,cargo))continue;
                int amount=Math.min(maxQuantity,Math.min(cargo.getCount(),targetInventory.getMaxCount(cargo)-current.getCount()));
                if(amount<=0)continue;
                var nextSource=sourceImage.decodeStacks(lookup); var nextTarget=targetImage.decodeStacks(lookup);
                nextSource.set(from,cargo.getCount()==amount?ItemStack.EMPTY:cargo.copyWithCount(cargo.getCount()-amount));
                nextTarget.set(to,cargo.copyWithCount(current.getCount()+amount));
                return Optional.of(create(journal,tx,operation,source,target,sourceImage,FoodInventoryImage.fromStacks(nextSource,lookup),
                        targetImage,FoodInventoryImage.fromStacks(nextTarget,lookup),from,to,amount,provider,generation,lookup));
            }
        }
        return Optional.empty();
    }

    public static FoodPickupRecord decode(byte[] encoded, RegistryWrapper.WrapperLookup lookup) {
        var nbt=FoodInventoryImage.readCanonical(encoded,MAX_BYTES);
        if(!nbt.getKeys().equals(FIELDS)||!nbt.contains("schema",3)||nbt.getInt("schema")!=1)throw invalid();
        for(String name:new String[]{"journal","transaction","operation"})if(!nbt.containsUuid(name)||!nbt.contains(name,11))throw invalid();
        for(String name:new String[]{"sourceReceipt","targetReceipt"})if(!nbt.contains(name,10))throw invalid();
        for(String name:new String[]{"sourceBefore","sourceAfter","targetBefore","targetAfter"})if(!nbt.contains(name,7))throw invalid();
        for(String name:new String[]{"sourceSlot","targetSlot","quantity"})if(!nbt.contains(name,3))throw invalid();
        if(!nbt.contains("provider",8)||!nbt.contains("generation",4))throw invalid();
        return create(nbt.getUuid("journal"),nbt.getUuid("transaction"),nbt.getUuid("operation"),
                FoodEndpointReceipt.fromNbt(nbt.get("sourceReceipt")),FoodEndpointReceipt.fromNbt(nbt.get("targetReceipt")),
                FoodInventoryImage.fromBytes(nbt.getByteArray("sourceBefore")),FoodInventoryImage.fromBytes(nbt.getByteArray("sourceAfter")),
                FoodInventoryImage.fromBytes(nbt.getByteArray("targetBefore")),FoodInventoryImage.fromBytes(nbt.getByteArray("targetAfter")),
                nbt.getInt("sourceSlot"),nbt.getInt("targetSlot"),nbt.getInt("quantity"),nbt.getString("provider"),nbt.getLong("generation"),lookup);
    }

    private NbtCompound toNbt() {
        var n=new NbtCompound();n.putInt("schema",1);n.putUuid("journal",journalId);n.putUuid("transaction",transactionId);
        n.putUuid("operation",operationId);n.put("sourceReceipt",sourceBefore.toNbt());n.put("targetReceipt",targetBefore.toNbt());
        n.putByteArray("sourceBefore",sourceBeforeImage.bytes());n.putByteArray("sourceAfter",sourceAfterImage.bytes());
        n.putByteArray("targetBefore",targetBeforeImage.bytes());n.putByteArray("targetAfter",targetAfterImage.bytes());
        n.putInt("sourceSlot",sourceSlot);n.putInt("targetSlot",targetSlot);n.putInt("quantity",quantity);
        n.putString("provider",provider);n.putLong("generation",controllerGeneration);return n;
    }
    private static boolean terminal(FoodEndpointReceipt receipt) {
        return receipt.phase()==FoodEndpointReceipt.Phase.DESTROYED || receipt.phase()==FoodEndpointReceipt.Phase.SCATTERED;
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-pickup-record-invalid"); }
}
