package dev.zyzy.jev.city.durability;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodRouteOwnerAuthorityTest {
    private void run(String name) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodRouteOwnerAuthorityTestChecks", name);
    }
    @Test void decodedHeadWithIndependentImagePassesActualOwnerComparison() throws Throwable { run("decodedHeadWithIndependentImagePassesActualOwnerComparison"); }
    @Test void sameReceiptWithDifferentCurrentQuantityOrSlotIsRejected() throws Throwable { run("sameReceiptWithDifferentCurrentQuantityOrSlotIsRejected"); }
    @Test void sameReceiptAndQuantityWithDifferentComponentsIsRejected() throws Throwable { run("sameReceiptAndQuantityWithDifferentComponentsIsRejected"); }
    @Test void differentRouteAndEpochAreRejected() throws Throwable { run("differentRouteAndEpochAreRejected"); }
    @Test void differentOperationAndForcedSequenceAreRejected() throws Throwable { run("differentOperationAndForcedSequenceAreRejected"); }
    @Test void nullHeadDoesNotAcquireAuthority() throws Throwable { run("nullHeadDoesNotAcquireAuthority"); }
}

/** Tests the actual owner value comparator, not a full force-ACK, entity-lease or game recovery. */
class FoodRouteOwnerAuthorityTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Method comparison;
    static void initializeRegistries() throws Exception {
        SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup();
        var loader = new ClassLoader(FoodRouteOwnerAuthorityTestChecks.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")
                        && !name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$")) return super.loadClass(name, resolve);
                var found = findLoadedClass(name);
                if (found == null) try (var stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (stream == null) throw new ClassNotFoundException(name);
                    byte[] bytes = stream.readAllBytes(); found = defineClass(name, bytes, 0, bytes.length);
                } catch (java.io.IOException failure) { throw new ClassNotFoundException(name, failure); }
                if (resolve) resolveClass(found); return found;
            }
        };
        comparison = loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService")
                .getDeclaredMethod("sameRouteHead", FoodEndpointRouteHead.class, FoodEndpointRouteHead.class);
        comparison.setAccessible(true);
    }

    private final UUID journal = UUID.randomUUID(), city = UUID.randomUUID(), entity = UUID.randomUUID();
    private final UUID transaction = UUID.randomUUID(), operation = UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity = new FoodEndpointReceipt.Identity(
            FoodEndpointReceipt.Kind.RESIDENT, city, "minecraft:overworld", entity, UUID.randomUUID(), 2, -60, 3);
    private final FoodEndpointBirth birth = FoodEndpointBirth.create(journal, identity, UUID.randomUUID(), 2);
    private final FoodEndpointSaveWitness.Route route = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    private final FoodEndpointReceipt receipt = FoodEndpointReceipt.create(journal, identity, 1, UUID.randomUUID(), transaction,
            FoodEndpointReceipt.Phase.APPLIED, FoodEndpointReceipt.ZERO_HASH, image(2, 6, "approved").digest(), 5);

    private FoodInventoryImage image(int count, int slot, String component) {
        var inventory = new SimpleInventory(8); inventory.setStack(1, new ItemStack(Items.WHEAT_SEEDS, 4));
        var carrot = new ItemStack(Items.CARROT, count); var data = new NbtCompound(); data.putString("origin", component);
        carrot.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data)); inventory.setStack(slot, carrot);
        return FoodInventoryImage.capture(inventory, lookup);
    }
    private FoodEndpointRouteHead head() { return head(image(1, 6, "approved"), route, 1, operation, 8); }
    private FoodEndpointRouteHead head(FoodInventoryImage image, FoodEndpointSaveWitness.Route destination, long epoch, UUID op, long sequence) {
        return new FoodEndpointRouteHead(birth, receipt, image, entity, destination, epoch, op, sequence);
    }
    private boolean matches(FoodEndpointRouteHead left, FoodEndpointRouteHead right) throws Throwable {
        try { return (boolean) comparison.invoke(null, left, right); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }

    void decodedHeadWithIndependentImagePassesActualOwnerComparison() throws Throwable {
        var original = head(); var decoded = FoodEndpointRouteHead.decode(original.encode(), lookup);
        assertNotSame(original.image(), decoded.image());
        assertNotEquals(original.receipt().imageHash(), original.image().digest(), "Current image can reflect lawful post-SEALED consumption");
        assertTrue(matches(original, decoded)); assertTrue(matches(decoded, original)); assertTrue(matches(original, original));
        assertArrayEquals(original.encode(), decoded.encode());
    }
    void sameReceiptWithDifferentCurrentQuantityOrSlotIsRejected() throws Throwable {
        var original = head();
        assertEquals(original.receipt(), head(image(2, 6, "approved"), route, 1, operation, 8).receipt());
        assertFalse(matches(original, head(image(2, 6, "approved"), route, 1, operation, 8)));
        assertFalse(matches(original, head(image(1, 7, "approved"), route, 1, operation, 8)));
    }
    void sameReceiptAndQuantityWithDifferentComponentsIsRejected() throws Throwable {
        var original = head(); var changed = head(image(1, 6, "foreign"), route, 1, operation, 8);
        assertEquals(original.receipt(), changed.receipt());
        assertFalse(matches(original, changed)); assertFalse(matches(changed, original));
    }
    void differentRouteAndEpochAreRejected() throws Throwable {
        var original = head();
        assertFalse(matches(original, head(original.image(), new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 1, 0), 1, operation, 8)));
        assertFalse(matches(original, head(original.image(), route, 2, operation, 8)));
    }
    void differentOperationAndForcedSequenceAreRejected() throws Throwable {
        var original = head();
        assertFalse(matches(original, head(original.image(), route, 1, UUID.randomUUID(), 8)));
        assertFalse(matches(original, head(original.image(), route, 1, operation, 9)));
    }
    void nullHeadDoesNotAcquireAuthority() throws Throwable {
        assertFalse(matches(null, null)); assertFalse(matches(head(), null)); assertFalse(matches(null, head()));
    }
}
