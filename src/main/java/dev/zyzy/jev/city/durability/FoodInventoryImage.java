package dev.zyzy.jev.city.durability;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Full slot/component historical image; never includes food-clock fields or retains live stacks. */
public final class FoodInventoryImage {
    public static final int MAX_SLOTS = 54, MAX_BYTES = 10 * 1024;
    private final byte[] bytes;
    private final int size;
    private final String digest;
    private FoodInventoryImage(byte[] bytes, int size) {
        this.bytes = bytes.clone(); this.size = size;
        try { digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this.bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("sha256-unavailable", impossible); }
    }
    public byte[] bytes() { return bytes.clone(); }
    public String digest() { return digest; }
    public int size() { return size; }

    /** Server thread only. The immutable result is safe to pass to a byte-only WAL writer. */
    public static FoodInventoryImage capture(Inventory inventory, RegistryWrapper.WrapperLookup lookup) {
        Objects.requireNonNull(inventory); requireSize(inventory.size());
        var stacks = new ArrayList<ItemStack>(inventory.size());
        for (int i = 0; i < inventory.size(); i++) stacks.add(inventory.getStack(i).copy());
        return fromStacks(stacks, lookup);
    }

    public static FoodInventoryImage fromStacks(List<ItemStack> stacks, RegistryWrapper.WrapperLookup lookup) {
        Objects.requireNonNull(stacks); Objects.requireNonNull(lookup); requireSize(stacks.size());
        var root = new NbtCompound(); root.putInt("schema", 1); root.putInt("size", stacks.size());
        var slots = new NbtList();
        for (var stack : stacks) {
            if (stack == null) throw invalid();
            var slot = new NbtCompound();
            if (stack.isEmpty()) slot.putBoolean("empty", true);
            else {
                try { slot.put("stack", ItemStack.VALIDATED_CODEC.encodeStart(lookup.getOps(NbtOps.INSTANCE), stack.copy()).getOrThrow()); }
                catch (RuntimeException malformed) { throw invalid(); }
            }
            slots.add(slot);
        }
        root.put("slots", slots);
        return fromBytes(canonicalBytes(root, MAX_BYTES));
    }

    /** Structural/bounded decoding only; resolving item registries is deliberately separate. */
    public static FoodInventoryImage fromBytes(byte[] input) {
        if (input == null || input.length < 4 || input.length > MAX_BYTES) throw invalid();
        // Validate and retain the same private snapshot, even if the caller mutates its buffer.
        byte[] owned = input.clone();
        var root = readCanonical(owned, MAX_BYTES);
        if (!root.getKeys().equals(Set.of("schema", "size", "slots")) || !root.contains("schema", 3)
                || root.getInt("schema") != 1 || !root.contains("size", 3) || !root.contains("slots", 9)) throw invalid();
        int size = root.getInt("size"); requireSize(size);
        var slots = (NbtList) root.get("slots");
        if (slots.size() != size || slots.getHeldType() != 10) throw invalid();
        for (int i = 0; i < size; i++) {
            var slot = slots.getCompound(i);
            if (slot.getKeys().equals(Set.of("empty"))) {
                if (!slot.contains("empty", 1) || slot.getByte("empty") != 1) throw invalid();
            } else {
                if (!slot.getKeys().equals(Set.of("stack")) || !slot.contains("stack", 10)) throw invalid();
                var stack = slot.getCompound("stack");
                if (!stack.contains("id", 8) || !stack.contains("count", 3)
                        || stack.getInt("count") < 1 || stack.getInt("count") > 99
                        || !Set.of("id", "count", "components").containsAll(stack.getKeys())
                        || (stack.contains("components") && !stack.contains("components", 10))) throw invalid();
            }
        }
        return new FoodInventoryImage(owned, size);
    }

    /** New detached stacks; caller owns these copies. Requires actual server registry lookup. */
    public List<ItemStack> decodeStacks(RegistryWrapper.WrapperLookup lookup) {
        Objects.requireNonNull(lookup);
        var slots = readCanonical(bytes, MAX_BYTES).getList("slots", 10);
        var result = new ArrayList<ItemStack>(size);
        for (int i = 0; i < size; i++) {
            var slot = slots.getCompound(i);
            if (slot.contains("empty")) result.add(ItemStack.EMPTY);
            else {
                try {
                    var stack = ItemStack.VALIDATED_CODEC.parse(lookup.getOps(NbtOps.INSTANCE), slot.get("stack")).getOrThrow();
                    if (stack.isEmpty()) throw invalid();
                    result.add(stack.copy());
                } catch (RuntimeException malformed) { throw invalid(); }
            }
        }
        // Codec success can normalize IDs or discard unknown fields. Such an image must never
        // reach restoreExact: canonical registry encoding must preserve every original byte.
        if (!Arrays.equals(bytes, fromStacks(result, lookup).bytes)) throw invalid();
        return result;
    }

    public boolean matches(Inventory inventory, RegistryWrapper.WrapperLookup lookup) {
        return inventory.size() == size && Arrays.equals(bytes, capture(inventory, lookup).bytes);
    }

    /** Vanilla resident NBT compacts/merges slots; compare complete item/components multiset, not carrot totals. */
    public boolean matchesContents(Inventory inventory, RegistryWrapper.WrapperLookup lookup) {
        return inventory.size() == size && contents(decodeStacks(lookup), lookup)
                .equals(contents(capture(inventory, lookup).decodeStacks(lookup), lookup));
    }
    private static Map<String, Integer> contents(List<ItemStack> stacks, RegistryWrapper.WrapperLookup lookup) {
        var totals = new HashMap<String, Integer>();
        for (var stack : stacks) if (!stack.isEmpty()) {
            var encoded = ItemStack.VALIDATED_CODEC.encodeStart(lookup.getOps(NbtOps.INSTANCE), stack.copyWithCount(1)).getOrThrow();
            if (!(encoded instanceof NbtCompound compound)) throw invalid();
            // Exact canonical bytes as key: no hash-collision assumption or loss of any component.
            String key = HexFormat.of().formatHex(canonicalBytes(compound, MAX_BYTES));
            totals.merge(key, stack.getCount(), Math::addExact);
        }
        return Map.copyOf(totals);
    }

    /** Owner must hold the endpoint operation permit. This is not rollback or a two-end atomic operation. */
    public void restoreExact(Inventory inventory, RegistryWrapper.WrapperLookup lookup) {
        if (inventory.size() != size) throw invalid();
        var decoded = decodeStacks(lookup); // Validate every slot before the first mutation.
        for (int i = 0; i < size; i++) {
            var stack = decoded.get(i);
            if (!stack.isEmpty() && (!inventory.isValid(i, stack) || stack.getCount() > inventory.getMaxCount(stack))) throw invalid();
        }
        for (int i = 0; i < size; i++) inventory.setStack(i, decoded.get(i).copy());
        inventory.markDirty();
        if (!matches(inventory, lookup)) throw new IllegalStateException("food-image-restore-not-exact");
    }

    private static void requireSize(int size) { if (size < 1 || size > MAX_SLOTS) throw invalid(); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-image-invalid-or-over-capacity"); }

    /** Package-local shared canonical NBT framing, with no lossy InvalidUtfSkippingDataOutput. */
    static byte[] canonicalBytes(NbtCompound root, int limit) {
        var buffer = new LimitedOutput(limit);
        try (var out = new DataOutputStream(buffer)) {
            out.writeByte(10); out.writeUTF(""); writePayload(root, out, 0, new int[]{0});
        } catch (IOException malformed) { throw invalid(); }
        return buffer.bytes();
    }
    private static void writePayload(NbtElement element, DataOutput out, int depth, int[] nodes) throws IOException {
        if (depth >= 64 || ++nodes[0] > 4096) throw invalid();
        if (element instanceof NbtCompound compound) {
            var names = new ArrayList<>(compound.getKeys()); Collections.sort(names);
            for (String name : names) {
                var child = compound.get(name); out.writeByte(child.getType()); out.writeUTF(name);
                writePayload(child, out, depth + 1, nodes);
            }
            out.writeByte(0);
        } else if (element instanceof NbtList list) {
            out.writeByte(list.getHeldType()); out.writeInt(list.size());
            for (int i = 0; i < list.size(); i++) writePayload(list.get(i), out, depth + 1, nodes);
        } else element.write(out);
    }
    static NbtCompound readCanonical(byte[] input, int limit) {
        if (input == null || input.length < 4 || input.length > limit) throw invalid();
        byte[] own = input.clone();
        try (var in = new DataInputStream(new ByteArrayInputStream(own))) {
            var root = NbtIo.readCompound(in, new NbtSizeTracker(256 * 1024, 64));
            if (in.available() != 0 || !Arrays.equals(own, canonicalBytes(root, limit))) throw invalid();
            return root;
        } catch (IOException | RuntimeException malformed) { throw invalid(); }
    }
    private static final class LimitedOutput extends OutputStream {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final int limit;
        LimitedOutput(int limit) { this.limit = limit; }
        @Override public void write(int value) throws IOException {
            if (buffer.size() >= limit) throw new IOException("capacity"); buffer.write(value);
        }
        @Override public void write(byte[] input, int offset, int length) throws IOException {
            if (length > limit - buffer.size()) throw new IOException("capacity"); buffer.write(input, offset, length);
        }
        byte[] bytes() { return buffer.toByteArray(); }
    }
}
