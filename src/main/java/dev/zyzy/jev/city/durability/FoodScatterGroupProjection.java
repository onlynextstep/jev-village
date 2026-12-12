package dev.zyzy.jev.city.durability;

import java.util.*;
import java.io.IOException;
import net.minecraft.nbt.*;

/** Pure projection of explicitly registered native scatter items. No inventory restoration or save authority. */
public final class FoodScatterGroupProjection {
    private FoodScatterGroupProjection() { }
    public static final int MAX_MEMBERS = 302, MAX_OPERATIONS = 64, MAX_REGISTERED = MAX_MEMBERS * MAX_OPERATIONS;
    public static final int MAX_NATIVE_ITEM_BYTES = 64 * 1024;

    public record Member(FoodScatterItemOrigin provisionalOrigin, FoodScatterItemOrigin finalOrigin,
                         FoodEndpointReceipt finalReceipt, FoodInventoryImage image) {
        public Member(FoodScatterItemOrigin provisionalOrigin, FoodInventoryImage image) {
            this(provisionalOrigin, null, null, image);
        }
        public Member {
            if (provisionalOrigin == null || !provisionalOrigin.provisional() || image == null || image.size() != 1
                    || !image.digest().equals(provisionalOrigin.imageHash()) || (finalOrigin == null) != (finalReceipt == null)) throw invalid();
            if(!FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).contains("stack",10))throw invalid();
            if (finalOrigin != null) {
                if (finalOrigin.provisional() || !sameOrigin(provisionalOrigin, finalOrigin)) throw invalid();
                finalOrigin.requireReceipt(finalReceipt);
                var id = finalReceipt.identity();
                if (id.kind() != FoodEndpointReceipt.Kind.ITEM || !id.endpointId().equals(finalOrigin.childUuid())
                        || !id.incarnation().equals(finalOrigin.incarnation()) || !id.cityId().equals(finalOrigin.sourceIdentity().cityId())
                        || !id.dimension().equals(finalOrigin.originalRoute().dimension()) || !finalReceipt.journalId().equals(finalOrigin.journalId())
                        || !finalReceipt.imageHash().equals(image.digest()) || finalReceipt.requiredWalSequence() < finalOrigin.requiredWalSequence()
                        || finalReceipt.phase() == FoodEndpointReceipt.Phase.DESTROYED || finalReceipt.phase() == FoodEndpointReceipt.Phase.SCATTERED) throw invalid();
            }
        }
        public UUID uuid() { return provisionalOrigin.childUuid(); }
        public FoodEndpointSaveWitness.Route route() { return provisionalOrigin.originalRoute(); }
    }

    public static final class Scope {
        public static final Scope EMPTY = new Scope(List.of());
        private final Map<UUID, Member> members;
        public Scope(Collection<Member> input) {
            if (input == null || input.size() > MAX_REGISTERED) throw invalid();
            var owned = new LinkedHashMap<UUID, Member>(); var operations = new HashMap<UUID, Integer>();
            var ordinals=new HashSet<String>();var incarnations=new HashSet<UUID>();var sources=new HashMap<UUID,FoodScatterItemOrigin>();
            var finalPlans=new HashMap<UUID,FoodScatterItemOrigin>();
            for (var member : input) {
                if (member == null || owned.putIfAbsent(member.uuid(), member) != null) throw invalid();
                var origin=member.provisionalOrigin();
                if(!ordinals.add(origin.scatterOperation()+":"+origin.role()+":"+origin.ordinal())||!incarnations.add(origin.incarnation()))throw invalid();
                var source=sources.putIfAbsent(origin.scatterOperation(),origin);
                if(source!=null&&(!source.journalId().equals(origin.journalId())||!source.sourceIdentity().equals(origin.sourceIdentity())||!source.sourceHeadHash().equals(origin.sourceHeadHash())))throw invalid();
                if(member.finalOrigin()!=null){
                    var previous=finalPlans.putIfAbsent(origin.scatterOperation(),member.finalOrigin());
                    if(previous!=null&&(!previous.planHash().equals(member.finalOrigin().planHash())
                            ||previous.requiredWalSequence()!=member.finalOrigin().requiredWalSequence()))throw invalid();
                }
                int count = operations.merge(origin.scatterOperation(), 1, Integer::sum);
                if (count > MAX_MEMBERS || operations.size() > MAX_OPERATIONS) throw invalid();
            }
            members = Collections.unmodifiableMap(owned);
        }
        public Map<UUID, Member> members() { return members; }
        public Member member(UUID id) { return members.get(id); }
        public Scope at(FoodEndpointSaveWitness.Route route) {
            return new Scope(members.values().stream().filter(member -> member.route().equals(route)).toList());
        }
    }

    public static final class Item {
        private final FoodScatterItemOrigin origin;
        private final FoodEndpointReceipt receipt;
        private final FoodInventoryImage image;
        private final byte[] nativeNbt;
        private Item(FoodScatterItemOrigin origin, FoodEndpointReceipt receipt, FoodInventoryImage image, byte[] nativeNbt) {
            this.origin = origin; this.receipt = receipt; this.image = image; this.nativeNbt = nativeNbt.clone();
        }
        public FoodScatterItemOrigin origin() { return origin; }
        public FoodEndpointReceipt receipt() { return receipt; }
        public FoodInventoryImage image() { return image; }
        public byte[] nativeNbt() { return nativeNbt.clone(); }
        public boolean isFinal() { return !origin.provisional(); }
    }
    public record Projection(Map<UUID, Item> items) {
        public static final Projection EMPTY = new Projection(Map.of());
        public Projection { items = Map.copyOf(items); if (items.size() > MAX_REGISTERED) throw invalid(); }
    }

    /** Both provisional and final versions are recognized as facts; only matchesFinal can prove a final group. */
    public static Item project(NbtCompound node, FoodEndpointSaveWitness.Route route, Scope scope, boolean passenger) {
        if (scope == null || node == null || !node.contains(FoodScatterItemOrigin.TAG)
                || !node.contains("UUID", 11) || !node.containsUuid("UUID") || !"minecraft:item".equals(node.getString("id"))
                || passenger || node.contains("Passengers") && (!(node.get("Passengers") instanceof NbtList list) || !list.isEmpty())
                || node.contains(FoodEndpointBirth.TAG) || node.contains(FoodBirthCancellation.TAG) || node.contains(FoodResidentMigrationMarker.TAG)) throw invalid();
        var origin = FoodScatterItemOrigin.fromNbt(node.get(FoodScatterItemOrigin.TAG));
        UUID uuid = node.getUuid("UUID"); var member = scope.member(uuid);
        if (member == null || !uuid.equals(origin.childUuid()) || !route.equals(member.route()) || !route.equals(origin.originalRoute())) throw invalid();
        var positions = node.get("Pos");
        if (!(positions instanceof NbtList pos) || pos.size() != 3 || pos.getHeldType() != 6) throw invalid();
        for (int axis = 0; axis < 3; axis++) if (!Double.isFinite(pos.getDouble(axis))) throw invalid();
        if (chunk(pos.getDouble(0)) != route.chunkX() || chunk(pos.getDouble(2)) != route.chunkZ()) throw invalid();
        if (!node.contains("Item", 10)) throw invalid();
        var slot = FoodInventoryImage.readCanonical(member.image().bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10).getCompound(0);
        if (!slot.contains("stack", 10) || !Arrays.equals(FoodInventoryImage.canonicalBytes(slot.getCompound("stack"), FoodInventoryImage.MAX_BYTES),
                FoodInventoryImage.canonicalBytes(node.getCompound("Item"), FoodInventoryImage.MAX_BYTES))) throw invalid();
        FoodEndpointReceipt receipt = null;
        if (origin.provisional()) {
            if (!origin.equals(member.provisionalOrigin()) || node.contains(FoodEndpointReceipt.TAG) || node.contains(FoodEndpointState.INVENTORY_TAG)) throw invalid();
        } else {
            if (!origin.equals(member.finalOrigin()) || !node.contains(FoodEndpointReceipt.TAG) || !(node.get(FoodEndpointState.INVENTORY_TAG) instanceof NbtByteArray mirror)
                    || !Arrays.equals(member.image().bytes(), mirror.getByteArray())) throw invalid();
            receipt = FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
            if (!receipt.equals(member.finalReceipt())) throw invalid();
        }
        final byte[] nativeBytes;
        try { nativeBytes=FoodSaveAdmissionBridge.encodeNative(node); }
        catch(IOException rejected) { throw invalid(); }
        if(nativeBytes.length>MAX_NATIVE_ITEM_BYTES)throw invalid();
        return new Item(origin, receipt, member.image(), nativeBytes);
    }
    public static boolean matchesFinal(Projection actual, Scope expected) {
        if (actual == null || expected == null || expected.members().isEmpty() || expected.members().size() > MAX_MEMBERS) return false;
        for (var member : expected.members().values()) {
            var item = actual.items().get(member.uuid());
            if (member.finalOrigin() == null || item == null || !item.isFinal() || !member.finalOrigin().equals(item.origin())
                    || !member.finalReceipt().equals(item.receipt()) || !Arrays.equals(member.image().bytes(),item.image().bytes())) return false;
        }
        return true;
    }
    private static boolean sameOrigin(FoodScatterItemOrigin a, FoodScatterItemOrigin b) {
        return a.journalId().equals(b.journalId()) && a.scatterOperation().equals(b.scatterOperation()) && a.sourceIdentity().equals(b.sourceIdentity())
                && a.sourceHeadHash().equals(b.sourceHeadHash()) && a.role() == b.role() && a.ordinal() == b.ordinal()
                && a.childUuid().equals(b.childUuid()) && a.incarnation().equals(b.incarnation()) && a.originalRoute().equals(b.originalRoute())
                && a.imageHash().equals(b.imageHash());
    }
    private static int chunk(double coordinate) {
        double floor = Math.floor(coordinate); if (floor < Integer.MIN_VALUE || floor > Integer.MAX_VALUE) throw invalid();
        return ((int) floor) >> 4;
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("food-scatter-group-projection-invalid"); }
}
