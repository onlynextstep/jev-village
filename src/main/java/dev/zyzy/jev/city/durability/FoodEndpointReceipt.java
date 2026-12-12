package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

/** A historical endpoint fact. Neither an inventory nor a proof of WAL ancestry or disk durability. */
public record FoodEndpointReceipt(UUID journalId, Identity identity, long revision, UUID operationId,
                                  UUID transactionId, Phase phase, String parentHash, String imageHash,
                                  long requiredWalSequence, String headHash) {
    public static final String TAG = "jev_food_endpoint_v1";
    public static final int SCHEMA = 1;
    public static final String ZERO_HASH = "0".repeat(64);
    private static final Set<String> FIELDS = Set.of("schema", "journal", "identity", "revision", "operation",
            "transaction", "phase", "parentHash", "imageHash", "requiredWalSequence", "headHash");
    private static final Set<String> IDENTITY_FIELDS = Set.of("kind", "city", "dimension", "endpoint", "incarnation", "x", "y", "z");

    public enum Kind { RESIDENT, BARREL, ITEM }
    public enum Phase { ANCHOR, BASELINE, APPLIED, CANCELLED, DESTROYED, SCATTERED }

    /** Entity positions are the initial route identity, not a constraint against subsequent movement. */
    public record Identity(Kind kind, UUID cityId, String dimension, UUID endpointId, UUID incarnation,
                           int x, int y, int z) {
        public Identity {
            if (kind == null || cityId == null || endpointId == null || incarnation == null
                    || !"minecraft:overworld".equals(dimension))
                throw invalid("identity");
        }
    }

    public FoodEndpointReceipt {
        validate(journalId, identity, revision, operationId, transactionId, phase, parentHash, imageHash, requiredWalSequence);
        if (!hash(headHash) || !headHash.equals(digest(journalId, identity, revision, operationId,
                transactionId, phase, parentHash, imageHash, requiredWalSequence))) throw invalid("head-hash");
    }

    public static FoodEndpointReceipt create(UUID journalId, Identity identity, long revision, UUID operationId,
                                              UUID transactionId, Phase phase, String parentHash, String imageHash,
                                              long requiredWalSequence) {
        validate(journalId, identity, revision, operationId, transactionId, phase, parentHash, imageHash, requiredWalSequence);
        return new FoodEndpointReceipt(journalId, identity, revision, operationId, transactionId, phase,
                parentHash, imageHash, requiredWalSequence, digest(journalId, identity, revision, operationId,
                transactionId, phase, parentHash, imageHash, requiredWalSequence));
    }

    /** Only a direct link; a larger revision or WAL sequence does not establish coverage. */
    public boolean isSuccessorOf(FoodEndpointReceipt previous) {
        return previous != null && previous.revision != Long.MAX_VALUE
                && journalId.equals(previous.journalId) && identity.equals(previous.identity)
                && revision == previous.revision + 1 && parentHash.equals(previous.headHash)
                && requiredWalSequence > previous.requiredWalSequence;
    }

    private static void validate(UUID journal, Identity identity, long revision, UUID operation, UUID transaction,
                                 Phase phase, String parent, String image, long walSequence) {
        if (journal == null || identity == null || operation == null || phase == null
                || revision < 0 || walSequence < 1 || !hash(parent) || !hash(image)) throw invalid("fields");
        if (phase == Phase.ANCHOR) {
            if (revision != 0 || transaction != null || !ZERO_HASH.equals(parent)) throw invalid("anchor");
        } else if (revision == 0 || transaction == null) throw invalid("transaction");
    }

    private static boolean hash(String value) { return value != null && value.matches("[0-9a-f]{64}"); }

    /** Schema 1 canonical UTF-8: fixed ordered fields separated by LF, no trailing LF, '~' for null tx. */
    private static String digest(UUID journal, Identity identity, long revision, UUID operation, UUID transaction,
                                 Phase phase, String parent, String image, long walSequence) {
        String canonical = String.join("\n", TAG, Integer.toString(SCHEMA), journal.toString(), identity.kind.name(),
                identity.cityId.toString(), identity.dimension, identity.endpointId.toString(), identity.incarnation.toString(),
                Integer.toString(identity.x), Integer.toString(identity.y), Integer.toString(identity.z),
                Long.toString(revision), operation.toString(), transaction == null ? "~" : transaction.toString(),
                phase.name(), parent, image, Long.toString(walSequence));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("sha256-unavailable", impossible); }
    }

    public NbtCompound toNbt() {
        var nbt = new NbtCompound();
        nbt.putInt("schema", SCHEMA); nbt.putUuid("journal", journalId);
        var identityTag = new NbtCompound();
        identityTag.putString("kind", identity.kind.name()); identityTag.putUuid("city", identity.cityId);
        identityTag.putString("dimension", identity.dimension); identityTag.putUuid("endpoint", identity.endpointId);
        identityTag.putUuid("incarnation", identity.incarnation); identityTag.putInt("x", identity.x);
        identityTag.putInt("y", identity.y); identityTag.putInt("z", identity.z); nbt.put("identity", identityTag);
        nbt.putLong("revision", revision); nbt.putUuid("operation", operationId);
        if (transactionId != null) nbt.putUuid("transaction", transactionId);
        nbt.putString("phase", phase.name()); nbt.putString("parentHash", parentHash);
        nbt.putString("imageHash", imageHash); nbt.putLong("requiredWalSequence", requiredWalSequence);
        nbt.putString("headHash", headHash); return nbt;
    }

    public static FoodEndpointReceipt fromNbt(NbtElement element) {
        if (!(element instanceof NbtCompound nbt) || !FIELDS.containsAll(nbt.getKeys())) throw invalid("tag");
        require(nbt, "schema", 3); if (nbt.getInt("schema") != SCHEMA) throw invalid("schema");
        for (String name : new String[]{"journal", "operation"}) requireUuid(nbt, name);
        require(nbt, "identity", 10); require(nbt, "revision", 4); require(nbt, "requiredWalSequence", 4);
        for (String name : new String[]{"phase", "parentHash", "imageHash", "headHash"}) require(nbt, name, 8);
        var identityTag = nbt.getCompound("identity");
        if (!IDENTITY_FIELDS.equals(identityTag.getKeys())) throw invalid("identity-fields");
        for (String name : new String[]{"kind", "dimension"}) require(identityTag, name, 8);
        for (String name : new String[]{"city", "endpoint", "incarnation"}) requireUuid(identityTag, name);
        for (String name : new String[]{"x", "y", "z"}) require(identityTag, name, 3);
        var identity = new Identity(enumValue(Kind.class, identityTag.getString("kind")), identityTag.getUuid("city"),
                identityTag.getString("dimension"), identityTag.getUuid("endpoint"), identityTag.getUuid("incarnation"),
                identityTag.getInt("x"), identityTag.getInt("y"), identityTag.getInt("z"));
        UUID transaction = null;
        if (nbt.contains("transaction")) { requireUuid(nbt, "transaction"); transaction = nbt.getUuid("transaction"); }
        return new FoodEndpointReceipt(nbt.getUuid("journal"), identity, nbt.getLong("revision"),
                nbt.getUuid("operation"), transaction, enumValue(Phase.class, nbt.getString("phase")),
                nbt.getString("parentHash"), nbt.getString("imageHash"), nbt.getLong("requiredWalSequence"), nbt.getString("headHash"));
    }

    private static void require(NbtCompound nbt, String name, int type) {
        if (!nbt.contains(name, type)) throw invalid("field-type");
    }
    private static void requireUuid(NbtCompound nbt, String name) {
        if (!nbt.contains(name, 11) || !nbt.containsUuid(name)) throw invalid("uuid");
    }
    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException invalid) { throw invalid("enum"); }
    }
    private static IllegalArgumentException invalid(String suffix) {
        return new IllegalArgumentException("food-endpoint-" + suffix + "-invalid");
    }
}
