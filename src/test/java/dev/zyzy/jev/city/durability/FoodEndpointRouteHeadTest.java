package dev.zyzy.jev.city.durability;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIntArray;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointRouteHeadTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointRouteHeadTestChecks", method); }
    @Test void canonicalRoundTripBindsEveryFieldAndOwnsReturnedBytes() throws Throwable { run("canonicalRoundTripBindsEveryFieldAndOwnsReturnedBytes"); }
    @Test void historicalConsumptionImageIsDistinctFromAppliedReceiptImage() throws Throwable { run("historicalConsumptionImageIsDistinctFromAppliedReceiptImage"); }
    @Test void constructorRejectsForeignIdentityJournalRootDimensionAndInventorySize() throws Throwable { run("constructorRejectsForeignIdentityJournalRootDimensionAndInventorySize"); }
    @Test void constructorRejectsOldWatermarksEpochsAndReusedOperations() throws Throwable { run("constructorRejectsOldWatermarksEpochsAndReusedOperations"); }
    @Test void strictNbtRejectsMissingExtraWrongPrimitiveAndMalformedUuidFields() throws Throwable { run("strictNbtRejectsMissingExtraWrongPrimitiveAndMalformedUuidFields"); }
    @Test void digestRejectsTamperedCoordinatesComponentsAndForgedHead() throws Throwable { run("digestRejectsTamperedCoordinatesComponentsAndForgedHead"); }
    @Test void registryCodecRejectsUnknownItemsAndNoncanonicalStacksEvenWithRecomputedDigest() throws Throwable { run("registryCodecRejectsUnknownItemsAndNoncanonicalStacksEvenWithRecomputedDigest"); }
    @Test void decodeRejectsTruncatedOversizedAndNoncanonicalPayloads() throws Throwable { run("decodeRejectsTruncatedOversizedAndNoncanonicalPayloads"); }
}

class FoodEndpointRouteHeadTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private final UUID journal = UUID.randomUUID(), operation = UUID.randomUUID(), transaction = UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
            UUID.randomUUID(), "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 0, -60, 1);
    private final FoodEndpointBirth birth = FoodEndpointBirth.create(journal, identity, UUID.randomUUID(), 2);
    private final FoodEndpointSaveWitness.Route route = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    private final FoodEndpointReceipt receipt = FoodEndpointReceipt.create(journal, identity, 1, UUID.randomUUID(), transaction,
            FoodEndpointReceipt.Phase.APPLIED, FoodEndpointReceipt.ZERO_HASH, image(2, "approved").digest(), 5);

    private FoodInventoryImage image(int count, String origin) {
        var inventory = new SimpleInventory(8); inventory.setStack(1, new ItemStack(Items.WHEAT_SEEDS, 4));
        if (count > 0) {
            var stack = new ItemStack(Items.CARROT, count); var component = new NbtCompound(); component.putString("origin", origin);
            stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(component)); inventory.setStack(6, stack);
        }
        return FoodInventoryImage.capture(inventory, lookup);
    }
    private FoodEndpointRouteHead head() { return new FoodEndpointRouteHead(birth, receipt, image(1, "approved"), identity.endpointId(), route, 1, operation, 8); }
    private FoodEndpointRouteHead copy(FoodEndpointBirth b, FoodEndpointReceipt r, FoodInventoryImage i, UUID root,
                                      FoodEndpointSaveWitness.Route destination, long epoch, UUID op, long seq) {
        return new FoodEndpointRouteHead(b, r, i, root, destination, epoch, op, seq);
    }
    private static String digest(NbtCompound n) throws Exception {
        var unsigned = n.copy(); unsigned.remove("headHash");
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                FoodInventoryImage.canonicalBytes(unsigned, FoodTransactionWal.MAX_PAYLOAD_BYTES)));
    }
    private void rejectNbt(Consumer<NbtCompound> change) {
        var n = head().toNbt(); change.accept(n); assertThrows(IllegalArgumentException.class, () -> FoodEndpointRouteHead.fromNbt(n, lookup));
    }
    void canonicalRoundTripBindsEveryFieldAndOwnsReturnedBytes() throws Exception {
        var original = head(); byte[] bytes = original.encode(); var decoded = FoodEndpointRouteHead.decode(bytes, lookup);
        assertArrayEquals(bytes, decoded.encode()); assertEquals(original.headHash(), decoded.headHash()); assertEquals(digest(original.toNbt()), original.headHash());
        assertEquals(original.birth(), decoded.birth()); assertEquals(original.receipt(), decoded.receipt()); assertEquals(original.rootUuid(), decoded.rootUuid());
        assertEquals(original.route(), decoded.route()); assertEquals(1, decoded.epoch()); assertEquals(operation, decoded.operationId()); assertEquals(8, decoded.requiredWalSequence());
        byte[] expected = bytes.clone(); Arrays.fill(bytes, (byte) 0); assertArrayEquals(expected, decoded.encode());
        byte[] returnedImage = decoded.image().bytes(); Arrays.fill(returnedImage, (byte) 0); assertArrayEquals(expected, decoded.encode());
        var returnedTag = decoded.toNbt(); returnedTag.getCompound("receipt").putString("headHash", FoodEndpointReceipt.ZERO_HASH);
        returnedTag.getByteArray("image")[0] = 0; assertArrayEquals(expected, decoded.encode());
    }
    void historicalConsumptionImageIsDistinctFromAppliedReceiptImage() {
        var h = head(); assertNotEquals(h.receipt().imageHash(), h.image().digest());
        var roundTrip = FoodEndpointRouteHead.decode(h.encode(), lookup); assertArrayEquals(h.image().bytes(), roundTrip.image().bytes());
        var later = copy(birth, receipt, image(0, "approved"), identity.endpointId(), new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", -4, 3), 2, operation, 9);
        assertEquals(-4, FoodEndpointRouteHead.decode(later.encode(), lookup).route().chunkX()); assertNotEquals(h.headHash(), later.headHash());
        // This codec assertion does not establish SEALED state, native-save proof or a valid migration chain.
    }
    void constructorRejectsForeignIdentityJournalRootDimensionAndInventorySize() {
        var foreignBirth = FoodEndpointBirth.create(UUID.randomUUID(), identity, UUID.randomUUID(), 2);
        assertThrows(IllegalArgumentException.class, () -> copy(foreignBirth, receipt, image(1,"approved"), identity.endpointId(), route, 1, operation, 8));
        var otherIdentity = new FoodEndpointReceipt.Identity(identity.kind(), identity.cityId(), identity.dimension(), identity.endpointId(), UUID.randomUUID(), identity.x(), identity.y(), identity.z());
        var otherReceipt = FoodEndpointReceipt.create(journal, otherIdentity, 1, receipt.operationId(), transaction, FoodEndpointReceipt.Phase.APPLIED, receipt.parentHash(), receipt.imageHash(), 5);
        assertThrows(IllegalArgumentException.class, () -> copy(birth, otherReceipt, image(1,"approved"), identity.endpointId(), route, 1, operation, 8));
        assertThrows(IllegalArgumentException.class, () -> copy(birth, receipt, image(1,"approved"), UUID.randomUUID(), route, 1, operation, 8));
        for (var badRoute : List.of(new FoodEndpointSaveWitness.Route("minecraft:the_nether","entities",0,0), new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0)))
            assertThrows(IllegalArgumentException.class, () -> copy(birth, receipt, image(1,"approved"), identity.endpointId(), badRoute, 1, operation, 8));
        assertThrows(IllegalArgumentException.class, () -> copy(birth, receipt, FoodInventoryImage.capture(new SimpleInventory(27),lookup), identity.endpointId(), route, 1, operation, 8));
        var barrelIdentity = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, identity.cityId(), identity.dimension(), identity.endpointId(), identity.incarnation(),0,-60,1);
        var barrelBirth = FoodEndpointBirth.create(journal,barrelIdentity,UUID.randomUUID(),2);
        var barrelReceipt = FoodEndpointReceipt.create(journal,barrelIdentity,1,receipt.operationId(),transaction,FoodEndpointReceipt.Phase.APPLIED,receipt.parentHash(),receipt.imageHash(),5);
        assertThrows(IllegalArgumentException.class, () -> copy(barrelBirth,barrelReceipt,image(1,"approved"),identity.endpointId(),route,1,operation,8));
    }
    void constructorRejectsOldWatermarksEpochsAndReusedOperations() {
        for (long seq : new long[]{Long.MIN_VALUE,0,2,5}) assertThrows(IllegalArgumentException.class, () -> copy(birth,receipt,image(1,"approved"),identity.endpointId(),route,1,operation,seq));
        for (long epoch : new long[]{Long.MIN_VALUE,0}) assertThrows(IllegalArgumentException.class, () -> copy(birth,receipt,image(1,"approved"),identity.endpointId(),route,epoch,operation,8));
        for (UUID op : List.of(birth.operationId(),receipt.operationId(),transaction)) assertThrows(IllegalArgumentException.class, () -> copy(birth,receipt,image(1,"approved"),identity.endpointId(),route,1,op,8));
        var baseline = FoodEndpointReceipt.create(journal,identity,1,receipt.operationId(),transaction,FoodEndpointReceipt.Phase.BASELINE,receipt.parentHash(),receipt.imageHash(),5);
        assertThrows(IllegalArgumentException.class, () -> copy(birth,baseline,image(1,"approved"),identity.endpointId(),route,1,operation,8));
        var futureBirth = FoodEndpointBirth.create(journal,identity,birth.operationId(),9);
        assertThrows(IllegalArgumentException.class, () -> copy(futureBirth,receipt,image(1,"approved"),identity.endpointId(),route,1,operation,8));
    }
    void strictNbtRejectsMissingExtraWrongPrimitiveAndMalformedUuidFields() {
        for (String field : head().toNbt().getKeys()) rejectNbt(n -> n.remove(field));
        rejectNbt(n -> n.putString("unexpected", "untrusted")); rejectNbt(n -> n.putLong("schema",1)); rejectNbt(n -> n.putInt("schema",2));
        rejectNbt(n -> n.putInt("epoch",1)); rejectNbt(n -> n.putInt("requiredWalSequence",8)); rejectNbt(n -> n.putString("root",identity.endpointId().toString()));
        rejectNbt(n -> n.put("root",new NbtIntArray(new int[]{1,2,3}))); rejectNbt(n -> n.putString("operation",operation.toString()));
        rejectNbt(n -> n.getCompound("route").putLong("chunkX",0)); rejectNbt(n -> n.getCompound("route").putInt("extra",1));
    }
    void digestRejectsTamperedCoordinatesComponentsAndForgedHead() {
        rejectNbt(n -> n.putString("headHash",FoodEndpointReceipt.ZERO_HASH)); rejectNbt(n -> n.getCompound("route").putInt("chunkX",1));
        rejectNbt(n -> n.putLong("epoch",2)); rejectNbt(n -> n.putLong("requiredWalSequence",9));
        rejectNbt(n -> n.putByteArray("image",image(1,"different-components").bytes()));
        var h=head(); assertNotEquals(h.headHash(),copy(birth,receipt,image(1,"different-components"),identity.endpointId(),route,1,operation,8).headHash());
    }
    void registryCodecRejectsUnknownItemsAndNoncanonicalStacksEvenWithRecomputedDigest() throws Exception {
        for (String item : List.of("minecraft:missing_route_item", "carrot")) {
            var n=head().toNbt();var raw=FoodInventoryImage.readCanonical(n.getByteArray("image"),FoodInventoryImage.MAX_BYTES);
            raw.getList("slots",10).getCompound(6).getCompound("stack").putString("id",item);
            n.putByteArray("image",FoodInventoryImage.canonicalBytes(raw,FoodInventoryImage.MAX_BYTES));n.putString("headHash",digest(n));
            assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.fromNbt(n,lookup));
        }
    }
    void decodeRejectsTruncatedOversizedAndNoncanonicalPayloads() {
        byte[] valid=head().encode();assertTrue(valid.length<=FoodTransactionWal.MAX_PAYLOAD_BYTES);
        assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.decode(Arrays.copyOf(valid,valid.length-1),lookup));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.decode(Arrays.copyOf(valid,valid.length+1),lookup));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.decode(new byte[FoodTransactionWal.MAX_PAYLOAD_BYTES+1],lookup));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.decode(null,lookup));
        assertThrows(IllegalArgumentException.class,()->FoodEndpointRouteHead.fromNbt(head().toNbt(),null));
    }
}
