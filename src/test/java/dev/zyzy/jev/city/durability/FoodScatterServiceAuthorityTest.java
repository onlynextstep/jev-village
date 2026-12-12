package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterServiceAuthorityTest {
    private void run(String name) throws Throwable {
        MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterServiceAuthorityChecks", name);
    }
    @Test void defaultFrozenAdmissionReadsActualMixedRegisteredChildren() throws Throwable { run("defaultFrozenAdmissionReadsActualMixedRegisteredChildren"); }
    @Test void defaultFrozenAdmissionRejectsTransferredSourceRevivalAndMissingSibling() throws Throwable { run("defaultFrozenAdmissionRejectsTransferredSourceRevivalAndMissingSibling"); }
    @Test void defaultFrozenAdmissionCannotHideAnIncorrectOrMissingPeer() throws Throwable { run("defaultFrozenAdmissionCannotHideAnIncorrectOrMissingPeer"); }
    @Test void migrationWrapperRequiresActualOwnLegAndExactForcedOwner() throws Throwable { run("migrationWrapperRequiresActualOwnLegAndExactForcedOwner"); }
    @Test void retirementWrapperEnforcesActualMarkerCutAndEndsAtSeal() throws Throwable { run("retirementWrapperEnforcesActualMarkerCutAndEndsAtSeal"); }
    @Test void deathWrapperNeedsBothActualOwnLegAndFullForeignProjection() throws Throwable { run("deathWrapperNeedsBothActualOwnLegAndFullForeignProjection"); }
    @Test void activeOrdinaryDeathWrapperChecksActualSourceAndTargetLegs() throws Throwable { run("activeOrdinaryDeathWrapperChecksActualSourceAndTargetLegs"); }
    @Test void sealedDeathOwnerRequiresActualAbsenceAndKeepsEveryPeerStrict() throws Throwable { run("sealedDeathOwnerRequiresActualAbsenceAndKeepsEveryPeerStrict"); }
}

/** Actual service static admission and immutable original NBT, using the same
 * real fixed-version codec universe as the forced-index fixtures. A returned
 * permit is not native write/sync/fence evidence or a lifecycle integration test. */
class FoodScatterServiceAuthorityChecks {
    private static Class<?> ownerClass, viewClass, fixtureClass;
    static void initializeRegistries() throws Exception {
        FoodScatterChildAuthorityProjectionChecks.initializeRegistries();
        fixtureClass = Class.forName("dev.zyzy.jev.city.durability.FoodScatterChildAuthorityProjectionChecks$Fixture");
        var loader = new ClassLoader(FoodScatterServiceAuthorityChecks.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals("dev.zyzy.jev.city.CityFoodTransactionService") && !name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))
                    return super.loadClass(name, resolve);
                var found = findLoadedClass(name);
                if (found == null) try (var in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (in == null) throw new ClassNotFoundException(name);
                    byte[] bytes = in.readAllBytes(); found = defineClass(name, bytes, 0, bytes.length);
                } catch (java.io.IOException e) { throw new ClassNotFoundException(name, e); }
                if (resolve) resolveClass(found); return found;
            }
        };
        ownerClass = loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");
        viewClass = loader.loadClass(ownerClass.getName() + "$AuthorizationView");
    }
    private static Object invoke(Class<?> type, Object receiver, String name, Class<?>[] signature, Object... arguments) throws Exception {
        var method = type.getDeclaredMethod(name, signature); method.setAccessible(true);
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw e;
        }
    }
    private static <T> T field(Object instance, String name, Class<T> type) throws Exception {
        var field = instance.getClass().getDeclaredField(name); field.setAccessible(true); return type.cast(field.get(instance));
    }
    private static Object fixture(boolean finished) throws Exception {
        var ctor = fixtureClass.getDeclaredConstructor(); ctor.setAccessible(true); var f = ctor.newInstance();
        if (finished) checks("finish", new Class<?>[]{fixtureClass}, f); return f;
    }
    private static Object checks(String method, Class<?>[] signature, Object... args) throws Exception {
        return invoke(FoodScatterChildAuthorityProjectionChecks.class, null, method, signature, args);
    }
    private static FoodSourceScatterTestChecks.F original(Object f) throws Exception { return field(f, "f", FoodSourceScatterTestChecks.F.class); }
    private static FoodEndpointSaveWitness.Route route(Object f) throws Exception { return field(f, "targetRoute", FoodEndpointSaveWitness.Route.class); }
    private static FoodScatterChildPickupPlan plan(Object f) throws Exception { return field(f, "plan", FoodScatterChildPickupPlan.class); }
    private static FoodTransactionJournalIndex.ChildPickup pickup(Object f) throws Exception { return original(f).index.childPickup(plan(f).transactionId()); }
    private static byte[] raw(Object f, FoodEndpointReceipt receipt, FoodInventoryImage image, boolean sourcePresent) throws Exception {
        return (byte[]) invoke(fixtureClass, f, "raw", new Class<?>[]{FoodEndpointSaveWitness.Route.class, FoodEndpointReceipt.class, FoodInventoryImage.class, boolean.class}, route(f), receipt, image, sourcePresent);
    }
    private static OrderedSaveAdmission.Capture capture(FoodEndpointSaveWitness.Route route, byte[] actual) {
        var gate = new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(), route.dimension(), route.storageType()),
                2, 8 * 1024 * 1024, Runnable::run);
        return gate.submit(new OrderedSaveAdmission.Chunk(route.chunkX(), route.chunkZ()), UUID.randomUUID(), OrderedSaveAdmission.Kind.SNAPSHOT,
                actual, c -> new CompletableFuture<>(), c -> CompletableFuture.completedFuture(null)).capture();
    }
    private static Object view(FoodTransactionJournalIndex index) throws Exception {
        var routes = new HashMap<UUID, FoodEndpointSaveWitness.Route>();
        for (var head : index.routeHeads().values()) routes.put(head.rootUuid(), head.route());
        var ctor = viewClass.getDeclaredConstructor(FoodTransactionJournalIndex.class, Map.class, String.class); ctor.setAccessible(true);
        return ctor.newInstance(index, Map.copyOf(routes), "none");
    }
    private static OrderedSaveAdmission.Permit authorize(FoodTransactionJournalIndex index, FoodEndpointSaveWitness.Route route, byte[] actual) throws Exception {
        return (OrderedSaveAdmission.Permit) invoke(ownerClass, null, "authorizeFrozenCapture",
                new Class<?>[]{OrderedSaveAdmission.Capture.class, viewClass}, capture(route, actual), view(index));
    }
    private static FoodScatterChildAuthorityProjection.ChangingTarget changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind kind, Object f, UUID op) throws Exception {
        return new FoodScatterChildAuthorityProjection.ChangingTarget(kind, plan(f).targetUuid(), op);
    }
    private static OrderedSaveAdmission.Permit authorizeChanging(FoodTransactionJournalIndex index, FoodEndpointSaveWitness.Route route,
            byte[] actual, FoodScatterChildAuthorityProjection.ChangingTarget owner, long markerCut) throws Exception {
        return authorizeChanging(index, capture(route, actual), owner, markerCut);
    }
    private static OrderedSaveAdmission.Permit authorizeChanging(FoodTransactionJournalIndex index, OrderedSaveAdmission.Capture capture,
            FoodScatterChildAuthorityProjection.ChangingTarget owner, long markerCut) throws Exception {
        return (OrderedSaveAdmission.Permit) invoke(ownerClass, null, "authorizeFrozenChangingCapture",
                new Class<?>[]{OrderedSaveAdmission.Capture.class, viewClass, FoodScatterChildAuthorityProjection.ChangingTarget.class, long.class},
                capture, view(index), owner, markerCut);
    }
    private static FoodEndpointSnapshot.Projection projection(FoodTransactionJournalIndex index, FoodEndpointSaveWitness.Route route, byte[] actual) {
        return FoodEndpointSnapshot.capture(route.dimension(), route.storageType(), route.chunkX(), route.chunkZ(), actual, false,
                FoodScatterChildAuthorityProjection.freeze(index).registeredScope());
    }
    private static NbtCompound entity(byte[] actual, UUID uuid) throws Exception {
        for (var value : FoodSaveAdmissionBridge.decode(actual).getList("Entities", 10)) {
            var node = (NbtCompound) value; if (node.containsUuid("UUID") && node.getUuid("UUID").equals(uuid)) return node;
        }
        throw new AssertionError("missing actual fixture entity " + uuid);
    }
    private static byte[] health(byte[] actual, UUID uuid, float value) throws Exception {
        var root = FoodSaveAdmissionBridge.decode(actual);
        for (var item : root.getList("Entities", 10)) {
            var node = (NbtCompound) item; if (node.containsUuid("UUID") && node.getUuid("UUID").equals(uuid)) node.putFloat("Health", value);
        }
        return FoodSaveAdmissionBridge.encode(root);
    }
    private static byte[] remove(byte[] actual, UUID uuid) throws Exception {
        var root = FoodSaveAdmissionBridge.decode(actual); var nodes = root.getList("Entities", 10);
        for (int i = nodes.size() - 1; i >= 0; i--) if (nodes.getCompound(i).containsUuid("UUID") && nodes.getCompound(i).getUuid("UUID").equals(uuid)) nodes.remove(i);
        return FoodSaveAdmissionBridge.encode(root);
    }
    void defaultFrozenAdmissionReadsActualMixedRegisteredChildren() throws Exception {
        var f = fixture(false); var before = field(f, "targetBefore", FoodEndpointReceipt.class); var image = field(f, "targetBeforeImage", FoodInventoryImage.class);
        var actual = raw(f, before, image, true); var index = original(f).index; var capture = capture(route(f), actual);
        var permit = (OrderedSaveAdmission.Permit) invoke(ownerClass, null, "authorizeFrozenCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, viewClass}, capture, view(index));
        assertEquals(index.sequence(), permit.forcedJournalSequence()); assertEquals(capture.digest(), permit.digest());
        assertArrayEquals(actual, capture.payload());
        // Without the registered scope this same real mixed raw is malformed;
        // the production default must derive its scope from the frozen index.
        assertThrows(RuntimeException.class, () -> FoodEndpointSnapshot.capture(route(f).dimension(), "entities", 0, 0, actual, false));
    }
    void defaultFrozenAdmissionRejectsTransferredSourceRevivalAndMissingSibling() throws Exception {
        var f = fixture(true); var p = pickup(f); var index = original(f).index;
        var actual = raw(f, p.seal().targetAfter(), plan(f).targetAfterImage(), false);
        assertEquals(index.sequence(), authorize(index, route(f), actual).forcedJournalSequence());
        var revived = raw(f, p.seal().targetAfter(), plan(f).targetAfterImage(), true);
        assertThrows(RuntimeException.class, () -> authorize(index, route(f), revived));
        var missing = remove(actual, original(f).plan.child(2).childUuid());
        assertThrows(RuntimeException.class, () -> authorize(index, route(f), missing));
        assertArrayEquals(actual, capture(route(f), actual).payload());
    }
    void defaultFrozenAdmissionCannotHideAnIncorrectOrMissingPeer() throws Exception {
        var f = fixture(true); var peer = checks("secondTransferredTarget", new Class<?>[]{fixtureClass}, f);
        var peerPlan = (FoodScatterChildPickupPlan) invoke(peer.getClass(), peer, "plan", new Class<?>[0]);
        var birth = (FoodEndpointBirth) invoke(peer.getClass(), peer, "birth", new Class<?>[0]);
        var after = (FoodEndpointReceipt) invoke(peer.getClass(), peer, "after", new Class<?>[0]);
        var actual = (byte[]) checks("peersRaw", new Class<?>[]{fixtureClass, FoodEndpointBirth.class, FoodEndpointReceipt.class, FoodInventoryImage.class, boolean.class, boolean.class},
                f, birth, after, peerPlan.targetAfterImage(), false, true);
        var index = original(f).index; assertEquals(index.sequence(), authorize(index, route(f), actual).forcedJournalSequence());
        var absent = remove(actual, peerPlan.targetUuid()); assertThrows(RuntimeException.class, () -> authorize(index, route(f), absent));
        var wrong = FoodSaveAdmissionBridge.decode(actual);
        for (var value : wrong.getList("Entities", 10)) {
            var node = (NbtCompound) value;
            if (node.containsUuid("UUID") && node.getUuid("UUID").equals(peerPlan.targetUuid())) {
                var forged = FoodEndpointReceipt.create(after.journalId(), after.identity(), after.revision(), UUID.randomUUID(), UUID.randomUUID(),
                        after.phase(), after.parentHash(), after.imageHash(), after.requiredWalSequence());
                node.put(FoodEndpointReceipt.TAG, forged.toNbt());
            }
        }
        var bad = FoodSaveAdmissionBridge.encode(wrong); assertThrows(RuntimeException.class, () -> authorize(index, route(f), bad));
        var death = (FoodResidentDeathPlan) checks("prepareDeath", new Class<?>[]{fixtureClass}, f);
        var deathIndex = original(f).index; var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH, f, death.operationId());
        var changingAbsent = remove(actual, plan(f).targetUuid());
        assertEquals(deathIndex.sequence(), authorizeChanging(deathIndex, route(f), changingAbsent, owner, 0).forcedJournalSequence());
        var missingPeer = remove(changingAbsent, peerPlan.targetUuid());
        var wrongPeer = remove(bad, plan(f).targetUuid());
        var scope = FoodScatterChildAuthorityProjection.freeze(deathIndex).registeredScope();
        assertEquals(false, invoke(ownerClass, null, "validateDeathCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, FoodResidentDeathPlan.class, FoodScatterGroupProjection.Scope.class}, capture(route(f), missingPeer), death, scope));
        assertEquals(false, invoke(ownerClass, null, "validateDeathCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, FoodResidentDeathPlan.class, FoodScatterGroupProjection.Scope.class}, capture(route(f), wrongPeer), death, scope));
        assertThrows(RuntimeException.class, () -> authorizeChanging(deathIndex, route(f), missingPeer, owner, 0));
        assertThrows(RuntimeException.class, () -> authorizeChanging(deathIndex, route(f), wrongPeer, owner, 0));
    }
    void migrationWrapperRequiresActualOwnLegAndExactForcedOwner() throws Exception {
        var f = fixture(true); var migration = (FoodResidentMigrationPlan) checks("migrating", new Class<?>[]{fixtureClass}, f);
        var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION, f, migration.operationId());
        var destination = (byte[]) checks("migrationDestination", new Class<?>[]{fixtureClass, FoodResidentMigrationPlan.class, boolean.class}, f, migration, true);
        assertThrows(RuntimeException.class, () -> authorizeChanging(original(f).index, migration.to(), destination, owner, 0));
        original(f).append(FoodTransactionWal.Kind.MIGRATION_PREPARED, migration.operationId(), null, migration.encode());
        var index = original(f).index;
        assertEquals(index.sequence(), authorizeChanging(index, migration.to(), destination, owner, 0).forcedJournalSequence());
        var wrong = FoodSaveAdmissionBridge.decode(destination); var node = wrong.getList("Entities", 10).getCompound(0);
        node.getList("Pos", 6).set(0, NbtDouble.of(40.5)); var badPosition = FoodSaveAdmissionBridge.encode(wrong);
        // Financial image and the exact changing owner are not enough: its
        // actual own leg must remain on the promised destination route.
        FoodScatterChildAuthorityProjection.freeze(index).requireForeignChangingRoute(index, migration.to(), projection(index, migration.to(), badPosition), owner);
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, migration.to(), badPosition, owner, 0));
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, migration.to(), destination,
                changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION, f, UUID.randomUUID()), 0));
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, migration.to(), destination,
                changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RETIREMENT, f, migration.operationId()), 0));
        checks("migrationSeal", new Class<?>[]{fixtureClass, FoodResidentMigrationPlan.class}, f, migration);
        assertThrows(RuntimeException.class, () -> authorizeChanging(original(f).index, migration.to(), destination, owner, 0));
    }
    void retirementWrapperEnforcesActualMarkerCutAndEndsAtSeal() throws Exception {
        var f = fixture(true); var migration = (FoodResidentMigrationPlan) checks("migrating", new Class<?>[]{fixtureClass}, f);
        original(f).append(FoodTransactionWal.Kind.MIGRATION_PREPARED, migration.operationId(), null, migration.encode());
        checks("migrationSeal", new Class<?>[]{fixtureClass, FoodResidentMigrationPlan.class}, f, migration);
        var bound = original(f).index.routeHead(plan(f).targetUuid());
        var retirement = new FoodResidentMarkerRetirementPlan(bound, migration.birth(), migration.receipt(), migration.image(), migration.marker(), UUID.randomUUID(), original(f).next());
        var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RETIREMENT, f, retirement.operationId());
        var marked = (byte[]) checks("migrationDestination", new Class<?>[]{fixtureClass, FoodResidentMigrationPlan.class, boolean.class}, f, migration, true);
        var clear = (byte[]) checks("migrationDestination", new Class<?>[]{fixtureClass, FoodResidentMigrationPlan.class, boolean.class}, f, migration, false);
        assertThrows(RuntimeException.class, () -> authorizeChanging(original(f).index, bound.route(), clear, owner, 0));
        original(f).append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED, retirement.operationId(), null, retirement.encode());
        var index = original(f).index; var capture = capture(bound.route(), marked);
        assertEquals(index.sequence(), authorizeChanging(index, capture, owner, capture.sequence()).forcedJournalSequence());
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, capture, owner, capture.sequence() - 1));
        assertEquals(index.sequence(), authorizeChanging(index, bound.route(), clear, owner, 0).forcedJournalSequence());
        var sha = FoodEndpointSaveWitness.snapshotDigest(clear);
        var seal = new FoodResidentMarkerRetirementSeal(retirement.headHash(), retirement.operationId(),
                new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(), UUID.randomUUID(), bound.route(), sha, sha, 7, 8),
                new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(), UUID.randomUUID(), bound.route(), 1, 900), original(f).next());
        original(f).append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED, retirement.operationId(), null, seal.encode());
        assertThrows(RuntimeException.class, () -> authorizeChanging(original(f).index, bound.route(), clear, owner, 0));
        assertEquals(original(f).index.sequence(), authorize(original(f).index, bound.route(), clear).forcedJournalSequence());
    }
    void deathWrapperNeedsBothActualOwnLegAndFullForeignProjection() throws Exception {
        var f = fixture(true); var death = (FoodResidentDeathPlan) checks("prepareDeath", new Class<?>[]{fixtureClass}, f);
        var index = original(f).index; var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH, f, death.operationId());
        var animation = health(raw(f, death.before(), death.currentImage(), false), death.rootUuid(), 0);
        var absent = (byte[]) checks("survivingChildren", new Class<?>[]{fixtureClass}, f);
        assertEquals(index.sequence(), authorizeChanging(index, route(f), animation, owner, 0).forcedJournalSequence());
        assertEquals(index.sequence(), authorizeChanging(index, route(f), absent, owner, 0).forcedJournalSequence());
        assertThrows(RuntimeException.class, () -> authorize(index, route(f), animation));
        var revivedHealth = health(animation, death.rootUuid(), 20);
        FoodScatterChildAuthorityProjection.freeze(index).requireForeignChangingRoute(index, route(f), projection(index, route(f), revivedHealth), owner);
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, route(f), revivedHealth, owner, 0));
        var missingSibling = remove(absent, original(f).plan.child(2).childUuid());
        var scope = FoodScatterChildAuthorityProjection.freeze(index).registeredScope();
        assertEquals(false, invoke(ownerClass, null, "validateDeathCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, FoodResidentDeathPlan.class, FoodScatterGroupProjection.Scope.class}, capture(route(f), missingSibling), death, scope));
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, route(f), missingSibling, owner, 0));
        var revivedSource = health(raw(f, death.before(), death.currentImage(), true), death.rootUuid(), 0);
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, route(f), revivedSource, owner, 0));
    }
    void activeOrdinaryDeathWrapperChecksActualSourceAndTargetLegs() throws Exception {
        var f = fixture(true); var baseline = (FoodEndpointAnchorRecord) checks("nextBaseline", new Class<?>[]{fixtureClass, FoodInventoryImage.class}, f, empty(8));
        var source = (FoodEndpointAnchorRecord) checks("freshBarrel", new Class<?>[]{fixtureClass, int.class}, f, 9);
        var sourceBirth = original(f).index.birth(source.receipt().identity().endpointId()).birth();
        var sourceRoute = new FoodEndpointSaveWitness.Route(route(f).dimension(), "chunk", 0, 0);
        var stacks = new ArrayList<>(Collections.nCopies(8, ItemStack.EMPTY)); stacks.set(0, new ItemStack(Items.CARROT));
        var after = FoodInventoryImage.fromStacks(stacks, lookup());
        var parent = FoodPickupRecord.create(original(f).journal, UUID.randomUUID(), UUID.randomUUID(), source.receipt(), baseline.receipt(), source.image(), empty(27), empty(8), after, 0, 0, 1, "jev-test", 0, lookup());
        original(f).append(FoodTransactionWal.Kind.PREPARE, parent.transactionId(), null, parent.encode());
        var committed = FoodTransactionJournalIndex.Transition.applied(parent, original(f).next());
        original(f).append(FoodTransactionWal.Kind.COMMIT, parent.transactionId(), null, committed.encode());
        var op = UUID.randomUUID(); long sequence = original(f).next();
        var ctx = FoodActiveResidentDeathContext.create(parent, FoodTransactionJournalIndex.Stage.COMMITTED, committed, sourceBirth, sourceRoute,
                committed.source(), parent.sourceAfterImage(), committed.target(), after, op, sequence, null);
        var destroyed = FoodEndpointReceipt.create(original(f).journal, baseline.receipt().identity(), committed.target().revision() + 1,
                op, parent.transactionId(), FoodEndpointReceipt.Phase.DESTROYED, committed.target().headHash(), after.digest(), sequence);
        var animation = health(raw(f, committed.target(), after, false), plan(f).targetUuid(), 0);
        var death = new FoodResidentDeathPlan(original(f).index.routeHead(plan(f).targetUuid()), committed.target(), destroyed, after, op, 66,
                sequence, FoodResidentDeathPlan.canonicalResidentNbt(entity(animation, plan(f).targetUuid())), ctx);
        original(f).append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, op, parent.transactionId(), death.encode());
        var index = original(f).index; var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH, f, op);
        assertEquals(index.sequence(), authorizeChanging(index, route(f), animation, owner, 0).forcedJournalSequence());
        var finalSource = (byte[]) checks("barrelRaw", new Class<?>[]{FoodEndpointBirth.class, FoodEndpointReceipt.class, FoodInventoryImage.class}, sourceBirth, ctx.sourceFinalReceipt(), ctx.sourceFinalImage());
        assertEquals(index.sequence(), authorizeChanging(index, sourceRoute, finalSource, owner, 0).forcedJournalSequence());
        var sourceBefore = (byte[]) checks("barrelRaw", new Class<?>[]{FoodEndpointBirth.class, FoodEndpointReceipt.class, FoodInventoryImage.class}, sourceBirth, source.receipt(), source.image());
        FoodScatterChildAuthorityProjection.freeze(index).requireForeignChangingRoute(index, sourceRoute, projection(index, sourceRoute, sourceBefore), owner);
        assertEquals(index.sequence(), authorizeChanging(index, sourceRoute, sourceBefore, owner, 0).forcedJournalSequence());
        var changedStacks = new ArrayList<>(Collections.nCopies(27, ItemStack.EMPTY)); changedStacks.set(0, new ItemStack(Items.CARROT, 2));
        var changedImage = FoodInventoryImage.fromStacks(changedStacks, lookup());
        var wrongSource = (byte[]) checks("barrelRaw", new Class<?>[]{FoodEndpointBirth.class, FoodEndpointReceipt.class, FoodInventoryImage.class}, sourceBirth, source.receipt(), changedImage);
        FoodScatterChildAuthorityProjection.freeze(index).requireForeignChangingRoute(index, sourceRoute, projection(index, sourceRoute, wrongSource), owner);
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, sourceRoute, wrongSource, owner, 0));
        var resurrected = health(animation, plan(f).targetUuid(), 20); assertThrows(RuntimeException.class, () -> authorizeChanging(index, route(f), resurrected, owner, 0));
    }
    private static RegistryWrapper.WrapperLookup lookup() throws Exception {
        var field = FoodScatterChildAuthorityProjectionChecks.class.getDeclaredField("lookup"); field.setAccessible(true); return (RegistryWrapper.WrapperLookup) field.get(null);
    }
    private static FoodInventoryImage empty(int size) throws Exception { return FoodInventoryImage.fromStacks(Collections.nCopies(size, ItemStack.EMPTY), lookup()); }
    private static OrderedSaveAdmission.Permit authorizeDeathOwner(FoodTransactionJournalIndex index, FoodResidentDeathPlan plan,
            FoodEndpointSaveWitness.Route route, byte[] raw) throws Exception {
        var type = ownerClass.getClassLoader().loadClass(ownerClass.getName() + "$DeathAuthority");
        var constructor = type.getDeclaredConstructor(viewClass, FoodResidentDeathPlan.class); constructor.setAccessible(true);
        var authority = constructor.newInstance(view(index), plan);
        return (OrderedSaveAdmission.Permit) invoke(ownerClass, null, "authorizeDeathOwnerCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, type},
                capture(route, raw), authority);
    }
    void sealedDeathOwnerRequiresActualAbsenceAndKeepsEveryPeerStrict() throws Exception {
        var f = fixture(true); var peer = checks("secondTransferredTarget", new Class<?>[]{fixtureClass}, f);
        var peerPlan = (FoodScatterChildPickupPlan) invoke(peer.getClass(), peer, "plan", new Class<?>[0]);
        var peerBirth = (FoodEndpointBirth) invoke(peer.getClass(), peer, "birth", new Class<?>[0]);
        var peerReceipt = (FoodEndpointReceipt) invoke(peer.getClass(), peer, "after", new Class<?>[0]);
        var death = (FoodResidentDeathPlan) checks("prepareDeath", new Class<?>[]{fixtureClass}, f);
        checks("sealDeath", new Class<?>[]{fixtureClass, FoodResidentDeathPlan.class}, f, death);
        var index = original(f).index;
        var absent = (byte[]) checks("peersRaw", new Class<?>[]{fixtureClass, FoodEndpointBirth.class, FoodEndpointReceipt.class, FoodInventoryImage.class, boolean.class, boolean.class},
                f, peerBirth, peerReceipt, peerPlan.targetAfterImage(), false, false);
        assertEquals(index.sequence(), authorizeDeathOwner(index, death, route(f), absent).forcedJournalSequence());
        // A strict animation is legal to the active validator, but the sealed
        // owner's own leg must reject even Health0 resurrection.
        var corpse = (NbtCompound) invoke(fixtureClass, f, "target", new Class<?>[]{FoodEndpointReceipt.class, FoodInventoryImage.class}, death.before(), death.currentImage());
        corpse.putFloat("Health", 0); var root = FoodSaveAdmissionBridge.decode(absent); root.getList("Entities", 10).add(corpse);
        var copiedCorpse = FoodSaveAdmissionBridge.encode(root);
        var scope = FoodScatterChildAuthorityProjection.freeze(index).registeredScope();
        assertEquals(true, invoke(ownerClass, null, "validateDeathCapture", new Class<?>[]{OrderedSaveAdmission.Capture.class, FoodResidentDeathPlan.class, FoodScatterGroupProjection.Scope.class},
                capture(route(f), copiedCorpse), death, scope));
        var rejection = assertThrows(IllegalStateException.class, () -> authorizeDeathOwner(index, death, route(f), copiedCorpse));
        assertEquals("sealed-death-owner-not-absence", rejection.getMessage());
        assertThrows(RuntimeException.class, () -> authorizeDeathOwner(index, death, route(f), health(copiedCorpse, death.rootUuid(), 20)));
        var missing = remove(absent, peerPlan.targetUuid()); assertThrows(RuntimeException.class, () -> authorizeDeathOwner(index, death, route(f), missing));
        var wrongRoot = FoodSaveAdmissionBridge.decode(absent);
        var forged = FoodEndpointReceipt.create(peerReceipt.journalId(), peerReceipt.identity(), peerReceipt.revision(), UUID.randomUUID(), UUID.randomUUID(),
                peerReceipt.phase(), peerReceipt.parentHash(), peerReceipt.imageHash(), peerReceipt.requiredWalSequence());
        for (var item : wrongRoot.getList("Entities", 10)) {
            var node = (NbtCompound) item; if (node.containsUuid("UUID") && node.getUuid("UUID").equals(peerPlan.targetUuid())) node.put(FoodEndpointReceipt.TAG, forged.toNbt());
        }
        var wrong = FoodSaveAdmissionBridge.encode(wrongRoot); assertThrows(RuntimeException.class, () -> authorizeDeathOwner(index, death, route(f), wrong));
        var changedPlan = new FoodResidentDeathPlan(death.routeHead(), death.before(), death.destroyed(), death.currentImage(), death.operationId(),
                death.worldTick() + 1, death.requiredWalSequence(), death.residentNbt(), death.activeParent());
        assertThrows(IllegalStateException.class, () -> authorizeDeathOwner(index, changedPlan, route(f), absent));
        assertThrows(RuntimeException.class, () -> authorizeChanging(index, route(f), absent,
                changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH, f, death.operationId()), 0));
    }
}
