package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtElement;

/** Same-NBT receipt and slot evidence. Parsing is passive; slot restore needs an external server-thread lease. */
public final class FoodEndpointState {
    public static final String INVENTORY_TAG = "jev_food_inventory_slots_v1";
    private FoodEndpointReceipt receipt;
    private FoodEndpointBirth birth;
    private FoodBirthCancellation cancellation;
    private NbtElement rejectedCancellation;
    private NbtElement rejectedBirth;
    private boolean birthConflict;
    private NbtElement rejected;
    private FoodInventoryImage loadedInventory;
    private NbtElement rejectedInventory;
    private boolean inventoryConflict;
    private String diagnostic = "absent";

    public FoodEndpointReceipt receipt() { return receipt; }
    public boolean writable() { return rejected == null && rejectedBirth == null && rejectedCancellation == null && !birthConflict && rejectedInventory == null && !inventoryConflict; }
    public FoodEndpointBirth birth() { return birth; }
    public FoodBirthCancellation cancellation() { return cancellation; }
    public boolean hasCancellationEvidence() { return cancellation != null || rejectedCancellation != null; }
    /** Includes malformed evidence; callers must never treat it as an untagged fresh endpoint. */
    public boolean birthPresent() { return birth != null || rejectedBirth != null; }
    public boolean hasBirthEvidence() { return birthPresent(); }
    public boolean birthWritable() { return writable(); }
    public FoodEndpointReceipt.Identity identity() { return receipt != null ? receipt.identity() : birth != null ? birth.identity() : cancellation != null ? cancellation.identity() : null; }
    /** Passive parsing never cancels a birth, identifies an original object or releases its hold. */
    public void readCancellation(NbtElement raw) {
        if (raw == null) return;
        try {
            cancellation = FoodBirthCancellation.fromNbt(raw);
            if (birth != null || present()) throw new IllegalArgumentException();
            diagnostic = "birth-cancellation-wal-and-save-unverified";
        } catch (IllegalArgumentException malformed) {
            rejectedCancellation = raw.copy(); diagnostic = "food-birth-cancellation-invalid-preserved";
        }
    }
    public NbtElement cancellationNbtForSave() {
        return rejectedCancellation != null ? rejectedCancellation.copy() : cancellation == null ? null : cancellation.toNbt();
    }
    /** Owner has independently forced a cleanup plan and checked actual image, route and lease. */
    public void installCancellation(FoodBirthCancellation next) {
        if (!writable() || present() || next == null || birth != null && !birth.equals(next.birth())
                || cancellation != null && !cancellation.equals(next)) throw new IllegalStateException("food-birth-cancellation-conflict");
        birth = null; cancellation = next; loadedInventory = null;
        diagnostic = "birth-cancellation-wal-and-save-unverified";
    }
    public void readBirth(NbtElement raw) {
        if (raw == null) return;
        try {
            birth = FoodEndpointBirth.fromNbt(raw);
            if (hasCancellationEvidence()) {
                rejectedBirth = raw.copy(); birthConflict = true; diagnostic = "food-endpoint-birth-cancellation-conflict"; return;
            }
            if (receipt == null) diagnostic = "birth-only-wal-and-save-unverified";
            if (receipt != null && (!receipt.journalId().equals(birth.journalId()) || !receipt.identity().equals(birth.identity()))) {
                rejectedBirth = raw.copy(); birthConflict = true; diagnostic = "food-endpoint-birth-scope-conflict";
            }
        } catch (IllegalArgumentException malformed) {
            rejectedBirth = raw.copy(); diagnostic = "food-endpoint-birth-invalid-preserved";
        }
    }
    public NbtElement birthNbtForSave() {
        if (rejectedBirth != null) return rejectedBirth.copy();
        return birth == null ? null : birth.toNbt();
    }
    /** Explicit owner mutation, never a loader migration for legacy financial heads. */
    public void applyBirth(FoodEndpointBirth next) {
        if (!writable()) throw new IllegalStateException(diagnostic);
        if (next == null) throw new IllegalArgumentException("food-endpoint-null-birth");
        if (hasCancellationEvidence()) throw new IllegalStateException("food-endpoint-cancellation-release-required");
        if (birth != null) {
            if (!birth.equals(next)) throw new IllegalStateException("food-endpoint-birth-changed");
            return;
        }
        if (receipt != null) throw new IllegalStateException("food-endpoint-legacy-birth-migration-required");
        birth = next; diagnostic = "birth-only-wal-and-save-unverified";
    }
    /** Explicit new registration after the owner proved and forced release of this exact marker.
     * No slots are restored, and deserialization never calls this transition. */
    public void applyBirthAfterRelease(FoodEndpointBirth next, FoodBirthAddressRelease release) {
        if (!writable() || present() || birth != null || next == null || release == null
                || cancellation == null || !cancellation.equals(release.plan().marker())
                || !next.journalId().equals(cancellation.journalId())
                || next.requiredWalSequence() <= release.requiredWalSequence()
                || next.identity().incarnation().equals(cancellation.identity().incarnation())
                || next.operationId().equals(cancellation.birth().operationId())
                || next.operationId().equals(cancellation.operationId())
                || next.operationId().equals(cancellation.cancellationOperation())
                || next.operationId().equals(release.releaseOperation())
                || !sameAddress(next.identity(), cancellation.identity()))
            throw new IllegalStateException("food-endpoint-released-birth-transition-conflict");
        cancellation = null; loadedInventory = null; birth = next;
        diagnostic = "birth-only-wal-and-save-unverified";
    }
    private static boolean sameAddress(FoodEndpointReceipt.Identity a, FoodEndpointReceipt.Identity b) {
        return a.kind() == b.kind() && a.dimension().equals(b.dimension())
                && (a.kind() == FoodEndpointReceipt.Kind.RESIDENT ? a.endpointId().equals(b.endpointId())
                : a.kind() == FoodEndpointReceipt.Kind.BARREL && a.x() == b.x() && a.y() == b.y() && a.z() == b.z());
    }
    public boolean present() { return receipt != null || rejected != null; }
    public boolean hasInventoryEvidence() { return loadedInventory != null || rejectedInventory != null || inventoryConflict; }
    public String diagnostic() { return diagnostic; }
    public void inventoryConflict(String reason) {
        inventoryConflict = true; diagnostic = reason;
    }

    /** NBT parser only: no registry resolution, entity lookup or inventory mutation. */
    public void readInventoryMirror(NbtElement raw) {
        if (raw == null) {
            if ((birth != null || cancellation != null) && receipt == null) inventoryConflict("food-endpoint-birth-mirror-missing");
            return;
        }
        try {
            var identity = identity();
            if (identity == null || (identity.kind() != FoodEndpointReceipt.Kind.RESIDENT
                    && identity.kind() != FoodEndpointReceipt.Kind.BARREL && identity.kind() != FoodEndpointReceipt.Kind.ITEM)
                    || !(raw instanceof net.minecraft.nbt.NbtByteArray bytes)) throw new IllegalArgumentException();
            loadedInventory = FoodInventoryImage.fromBytes(bytes.getByteArray());
            if (loadedInventory.size() != (identity.kind() == FoodEndpointReceipt.Kind.BARREL ? 27 : identity.kind() == FoodEndpointReceipt.Kind.ITEM ? 1 : 8)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException malformed) {
            rejectedInventory = raw.copy(); diagnostic = "food-endpoint-inventory-invalid-preserved";
        }
    }

    /** Preserves malformed or conflicting mirror evidence rather than replacing it with current slots. */
    public NbtElement inventoryMirrorForSave(net.minecraft.inventory.Inventory inventory,
                                             net.minecraft.registry.RegistryWrapper.WrapperLookup lookup) {
        if (rejectedInventory != null) return rejectedInventory.copy();
        if (!writable() && loadedInventory != null)
            return new net.minecraft.nbt.NbtByteArray(loadedInventory.bytes());
        if (inventoryConflict && loadedInventory == null) return null;
        if (receipt == null && birth == null && cancellation == null) return null;
        return new net.minecraft.nbt.NbtByteArray(FoodInventoryImage.capture(inventory, lookup).bytes());
    }

    /** Called only before server tracking, after a lease is acquired. This reorders the same contents. */
    public boolean restoreLoadedInventory(net.minecraft.inventory.Inventory inventory,
                                           net.minecraft.registry.RegistryWrapper.WrapperLookup lookup) {
        if (!writable()) return false;
        // Item entities keep their real vanilla stack. A mirror is evidence, never an item restoration instruction.
        if (identity() != null && identity().kind() == FoodEndpointReceipt.Kind.ITEM) {
            if (loadedInventory != null && !loadedInventory.matches(inventory, lookup)) {
                inventoryConflict("food-endpoint-item-native-image-conflict"); return false;
            }
            return true;
        }
        if (loadedInventory == null) return true;
        boolean same = identity() != null && identity().kind() == FoodEndpointReceipt.Kind.BARREL
                ? loadedInventory.matches(inventory, lookup) : loadedInventory.matchesContents(inventory, lookup);
        if (!same) {
            inventoryConflict = true; diagnostic = "food-endpoint-inventory-contents-conflict"; return false;
        }
        loadedInventory.restoreExact(inventory, lookup);
        loadedInventory = null;
        return true;
    }

    /** Initial mutation requires an anchor; a loaded valid head need not reintroduce its history. */
    public void apply(FoodEndpointReceipt next) {
        if (!writable()) throw new IllegalStateException(diagnostic);
        if (next == null) throw new IllegalArgumentException("food-endpoint-null-receipt");
        if (hasCancellationEvidence()) throw new IllegalStateException("food-endpoint-cancellation-release-required");
        if (birth != null && (!birth.journalId().equals(next.journalId()) || !birth.identity().equals(next.identity())))
            throw new IllegalStateException("food-endpoint-birth-receipt-scope-changed");
        if (receipt == null ? next.phase() != FoodEndpointReceipt.Phase.ANCHOR : !next.isSuccessorOf(receipt))
            throw new IllegalStateException("food-endpoint-chain-or-scope-changed");
        receipt = next; diagnostic = "receipt-only-wal-and-save-unverified";
    }

    /** Restricted installation under a separately forced death plan and external inventory lease.
     * No generic stale-head adoption: only the parent's exact known predecessor or exact final head. */
    public void installDeathSource(FoodActiveResidentDeathContext context) {
        if(context==null||!writable()||hasCancellationEvidence()||!java.util.Objects.equals(birth,context.sourceBirth())||receipt==null
                ||!java.util.Objects.equals(receipt,context.parent().sourceBefore())
                    &&!(context.committed()!=null&&receipt.equals(context.committed().source()))
                    &&!receipt.equals(context.sourceFinalReceipt()))throw new IllegalStateException("food-death-source-install-conflict");
        receipt=context.sourceFinalReceipt();diagnostic="death-source-wal-and-save-unverified";
    }
    public NbtElement toNbt() {
        if (rejected != null) return rejected.copy();
        if (receipt == null) throw new IllegalStateException("food-endpoint-absent");
        return receipt.toNbt();
    }

    /** Can run on the entity deserializer: only validates and owns an immutable receipt/raw copy. */
    public static FoodEndpointState fromNbt(NbtElement element) {
        var state = new FoodEndpointState();
        if (element == null) return state;
        try {
            state.receipt = FoodEndpointReceipt.fromNbt(element);
            state.diagnostic = "receipt-only-wal-and-save-unverified";
        } catch (IllegalArgumentException malformed) {
            state.rejected = element.copy(); state.diagnostic = "food-endpoint-invalid-preserved";
        }
        return state;
    }
}
