package dev.zyzy.jev.city.durability;

import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/** Pure protocol reducer. Typed proofs are assertions supplied by the owner, not
 * evidence of real WAL, disk I/O, routing, inventory images or Minecraft events.
 * No food-clock fields are captured or restored. No world objects are retained. */
public final class FoodTransferState {
    public enum Stage { NEW, PREPARE_PENDING, PREPARED, COMMIT_PENDING, COMMITTED,
        APPLIED_QUARANTINED, SEAL_PENDING, SEALED_DELIVERED, CANCELLED, DESTROYED,
        SCATTERED, WAIT_LOADED, WAIT_CONTACT, CONFLICT, ABORT_PENDING }
    public enum Side { SOURCE, TARGET }
    public enum ProofKind { POSITIVE, NEGATIVE }
    public enum Outcome { DELIVERED, CANCELLED, DESTROYED, SCATTERED }
    public enum DeliveryEvidence { NEVER_APPLIED, APPLIED }
    public enum TerminalKind { CANCEL_UNDELIVERED, DESTROY_DELIVERED, SOURCE_SCATTER, SOURCE_DESTROYED, ITEM_DESTROYED }
    public record Stamp(UUID operationId, long expectedRevision) {
        public Stamp { Objects.requireNonNull(operationId); if (expectedRevision < 0) throw invalid(); }
    }
    public record Receipt(UUID endpointId, long revision, String headHash) {
        public Receipt {
            Objects.requireNonNull(endpointId);
            if (revision < 1 || headHash == null || !headHash.matches("[a-f0-9]{64}")) throw invalid();
        }
    }
    public record Proof(Receipt receipt, ProofKind kind) {
        public Proof { Objects.requireNonNull(receipt); Objects.requireNonNull(kind); }
    }
    public record Child(Proof expected, int quantity) {
        public Child { Objects.requireNonNull(expected); if (quantity < 1 || quantity > 2) throw invalid(); }
    }
    public record TerminalPlan(TerminalKind kind, DeliveryEvidence delivery,
                               Proof source, Proof target, Map<UUID, Child> children) {
        public TerminalPlan {
            Objects.requireNonNull(kind); Objects.requireNonNull(delivery);
            Objects.requireNonNull(source); Objects.requireNonNull(target);
            children = Map.copyOf(children);
            if (children.size() > 2) throw invalid();
            children.forEach((id, part) -> { if (!id.equals(part.expected.receipt.endpointId)) throw invalid(); });
        }
    }
    public sealed interface Input permits Prepare, PreparedAck, Commit, CommittedAck, Applied,
        Saved, BeginTerminal, TerminalAck, TerminalApplied, ChildSaved, Seal, SealedAck,
        Abort, AbortedAck, GenerationChanged, Wait, Resume, Conflict { Stamp stamp(); }
    public record Prepare(Stamp stamp, UUID operationId, Receipt source, Receipt target) implements Input { }
    public record PreparedAck(Stamp stamp) implements Input { }
    public record Commit(Stamp stamp, UUID operationId) implements Input { }
    public record CommittedAck(Stamp stamp) implements Input { }
    public record Applied(Stamp stamp, Side side, Receipt receipt) implements Input { }
    public record Saved(Stamp stamp, Side side, Proof proof) implements Input { }
    public record BeginTerminal(Stamp stamp, UUID operationId, TerminalPlan plan) implements Input { }
    public record TerminalAck(Stamp stamp) implements Input { }
    public record TerminalApplied(Stamp stamp) implements Input { }
    public record ChildSaved(Stamp stamp, UUID childId, Proof proof) implements Input { }
    public record Seal(Stamp stamp, UUID operationId) implements Input { }
    public record SealedAck(Stamp stamp) implements Input { }
    public record Abort(Stamp stamp, UUID operationId) implements Input { }
    public record AbortedAck(Stamp stamp) implements Input { }
    public record GenerationChanged(Stamp stamp, long generation) implements Input { }
    public record Wait(Stamp stamp, Stage reason) implements Input { }
    public record Resume(Stamp stamp) implements Input { }
    public record Conflict(Stamp stamp) implements Input { }

    // Private working copy; every reduction allocates a copy and immutable child maps.
    private static final class Model {
        UUID tx, sourceId, targetId; int quantity; long generation;
        Stage stage = Stage.NEW, resumed; Stamp stamp;
        boolean committed, sourceApplied, targetApplied, abortRequested;
        boolean terminalPending, terminalAcked, terminalApplied;
        Proof sourceExpected, targetExpected, sourceSaved, targetSaved;
        Outcome outcome = Outcome.DELIVERED;
        Map<UUID, Child> children = Map.of(); Map<UUID, Proof> childSaved = Map.of();
        Model() { }
        Model(Model old) {
            tx=old.tx; sourceId=old.sourceId; targetId=old.targetId; quantity=old.quantity;
            generation=old.generation; stage=old.stage; resumed=old.resumed; stamp=old.stamp;
            committed=old.committed; sourceApplied=old.sourceApplied; targetApplied=old.targetApplied;
            abortRequested=old.abortRequested; terminalPending=old.terminalPending;
            terminalAcked=old.terminalAcked; terminalApplied=old.terminalApplied;
            sourceExpected=old.sourceExpected; targetExpected=old.targetExpected;
            sourceSaved=old.sourceSaved; targetSaved=old.targetSaved; outcome=old.outcome;
            children=old.children; childSaved=old.childSaved;
        }
    }
    private final Model m;
    private FoodTransferState(Model model) { m=model; }
    public static FoodTransferState initial(UUID tx, UUID source, UUID target, long generation, int quantity) {
        Objects.requireNonNull(tx); Objects.requireNonNull(source); Objects.requireNonNull(target);
        if (source.equals(target) || generation < 0 || quantity < 1 || quantity > 2) throw invalid();
        Model model=new Model(); model.tx=tx; model.sourceId=source; model.targetId=target;
        model.generation=generation; model.quantity=quantity; model.stamp=new Stamp(tx,0);
        return new FoodTransferState(model);
    }
    public UUID transactionId() { return m.tx; }
    public Stage stage() { return m.stage; }
    public Stamp stamp() { return m.stamp; }
    public long generation() { return m.generation; }
    public boolean committed() { return m.committed; }
    public boolean sourceApplied() { return m.sourceApplied; }
    public boolean targetApplied() { return m.targetApplied; }
    public boolean abortRequested() { return m.abortRequested; }
    public Receipt sourceReceipt() { return m.sourceExpected == null ? null : m.sourceExpected.receipt; }
    public Receipt targetReceipt() { return m.targetExpected == null ? null : m.targetExpected.receipt; }
    public Map<UUID,Child> children() { return m.children; }
    public Outcome outcome() { return m.outcome; }
    public boolean unquarantined() { return finished(m.stage); }

    public FoodTransferState reduce(Input input) {
        Objects.requireNonNull(input); Objects.requireNonNull(input.stamp());
        if (!m.stamp.equals(input.stamp())) return this;
        if (finished(m.stage)) return this; // Duplicate ACKs cannot recreate operations.
        Model n=new Model(m);
        if (input instanceof GenerationChanged event) {
            if (event.generation <= n.generation) return this;
            n.generation=event.generation;
            if (!n.committed) n.abortRequested=true;
        } else if (input instanceof Prepare event) {
            require(n.stage==Stage.NEW && !n.abortRequested);
            identity(event.source,n.sourceId); identity(event.target,n.targetId);
            start(n,event.operationId); n.sourceExpected=new Proof(event.source,ProofKind.POSITIVE);
            n.targetExpected=new Proof(event.target,ProofKind.POSITIVE); n.stage=Stage.PREPARE_PENDING;
        } else if (input instanceof PreparedAck) {
            require(n.stage==Stage.PREPARE_PENDING); n.stage=Stage.PREPARED;
        } else if (input instanceof Commit event) {
            require(n.stage==Stage.PREPARED && !n.abortRequested);
            start(n,event.operationId); n.stage=Stage.COMMIT_PENDING;
        } else if (input instanceof CommittedAck) {
            require(n.stage==Stage.COMMIT_PENDING); n.committed=true; n.stage=Stage.COMMITTED;
        } else if (input instanceof Abort event) {
            require(!n.committed && (n.stage==Stage.NEW || n.stage==Stage.PREPARED));
            start(n,event.operationId); n.stage=Stage.ABORT_PENDING;
        } else if (input instanceof AbortedAck) {
            require(n.stage==Stage.ABORT_PENDING && !n.committed);
            n.outcome=Outcome.CANCELLED; n.stage=Stage.CANCELLED;
        } else if (input instanceof Applied event) {
            require(n.committed && !n.terminalPending && !n.abortRequested
                    && (n.stage==Stage.COMMITTED || n.stage==Stage.APPLIED_QUARANTINED));
            Proof expected=expected(n,event.side);
            require(expected.kind==ProofKind.POSITIVE && expected.receipt.equals(event.receipt));
            if (event.side==Side.SOURCE) n.sourceApplied=true; else n.targetApplied=true;
            n.stage=Stage.APPLIED_QUARANTINED;
        } else if (input instanceof Saved event) {
            require(n.committed && event.proof.equals(expected(n,event.side)));
            if (n.terminalPending) require(n.terminalAcked && n.terminalApplied);
            else require(event.side==Side.SOURCE ? n.sourceApplied : n.targetApplied);
            if (event.side==Side.SOURCE) n.sourceSaved=event.proof; else n.targetSaved=event.proof;
        } else if (input instanceof BeginTerminal event) {
            require(n.committed && n.stage!=Stage.CONFLICT
                    && (!n.terminalPending || n.terminalApplied));
            terminal(n,event.plan); start(n,event.operationId);
            n.terminalPending=true; n.terminalAcked=false; n.terminalApplied=false;
            n.sourceSaved=null; n.targetSaved=null; n.childSaved=Map.of();
            n.stage=Stage.COMMITTED;
        } else if (input instanceof TerminalAck) {
            require(n.terminalPending && (n.stage==Stage.COMMITTED
                    || ((n.stage==Stage.WAIT_LOADED || n.stage==Stage.WAIT_CONTACT) && n.resumed==Stage.COMMITTED)));
            n.terminalAcked=true;
        } else if (input instanceof TerminalApplied) {
            require(n.terminalPending && n.terminalAcked
                    && (n.stage==Stage.COMMITTED || n.stage==Stage.APPLIED_QUARANTINED));
            n.terminalApplied=true; n.stage=Stage.APPLIED_QUARANTINED;
        } else if (input instanceof ChildSaved event) {
            require(n.terminalPending && n.terminalAcked && n.terminalApplied);
            Child child=n.children.get(event.childId);
            require(child!=null && child.expected.equals(event.proof));
            Map<UUID,Proof> next=new LinkedHashMap<>(n.childSaved); next.put(event.childId,event.proof);
            n.childSaved=Map.copyOf(next);
        } else if (input instanceof Seal event) {
            require(n.stage==Stage.APPLIED_QUARANTINED && sealable(n));
            start(n,event.operationId); n.stage=Stage.SEAL_PENDING;
        } else if (input instanceof SealedAck) {
            require(n.stage==Stage.SEAL_PENDING && sealable(n));
            n.stage=switch(n.outcome) {
                case DELIVERED -> Stage.SEALED_DELIVERED;
                case CANCELLED -> Stage.CANCELLED;
                case DESTROYED -> Stage.DESTROYED;
                case SCATTERED -> Stage.SCATTERED;
            };
        } else if (input instanceof Wait event) {
            require(event.reason==Stage.WAIT_LOADED || event.reason==Stage.WAIT_CONTACT);
            require(n.stage==Stage.COMMITTED || n.stage==Stage.APPLIED_QUARANTINED);
            n.resumed=n.stage; n.stage=event.reason;
        } else if (input instanceof Resume) {
            require(n.stage==Stage.WAIT_LOADED || n.stage==Stage.WAIT_CONTACT);
            n.stage=n.resumed; n.resumed=null;
        } else if (input instanceof Conflict) n.stage=Stage.CONFLICT;
        else throw invalid();
        return new FoodTransferState(n);
    }
    private static void terminal(Model n, TerminalPlan plan) {
        Objects.requireNonNull(plan);
        identity(plan.source.receipt,n.sourceId); identity(plan.target.receipt,n.targetId);
        if(plan.kind==TerminalKind.CANCEL_UNDELIVERED && n.sourceApplied && !n.targetApplied
                && n.sourceExpected.kind==ProofKind.POSITIVE) {
            // An observed source debit needs a distinct compensation receipt;
            // merely saving its old positive head does not restore that lot.
            require(plan.source.kind==ProofKind.POSITIVE
                    && plan.source.receipt.revision>n.sourceExpected.receipt.revision
                    && !plan.source.receipt.headHash.equals(n.sourceExpected.receipt.headHash));
        }
        // A planned APPLIED head is not a historical receipt. Before that side
        // was applied/observed, cancellation may append directly to its anchor
        // at the same planned revision, with a different phase and head hash.
        supersede(n.sourceExpected,plan.source,n.sourceApplied || n.terminalApplied || n.sourceSaved!=null);
        supersede(n.targetExpected,plan.target,n.targetApplied || n.terminalApplied || n.targetSaved!=null);
        if (n.targetApplied) require(plan.delivery==DeliveryEvidence.APPLIED);
        if (plan.delivery==DeliveryEvidence.APPLIED && !n.targetApplied) {
            require(n.children.isEmpty()); // A prior undelivered scatter cannot also become a delivery.
            n.targetApplied=true;
        }
        if (plan.kind==TerminalKind.CANCEL_UNDELIVERED) require(!n.targetApplied);
        if (plan.kind==TerminalKind.DESTROY_DELIVERED)
            require(n.targetApplied && plan.target.kind==ProofKind.NEGATIVE);
        if (plan.kind==TerminalKind.SOURCE_SCATTER) require(plan.source.kind==ProofKind.NEGATIVE);
        if (plan.kind==TerminalKind.SOURCE_DESTROYED) require(plan.source.kind==ProofKind.NEGATIVE);
        if (n.sourceExpected.kind==ProofKind.NEGATIVE) require(plan.source.kind==ProofKind.NEGATIVE);
        if (n.targetExpected.kind==ProofKind.NEGATIVE) require(plan.target.kind==ProofKind.NEGATIVE);
        Map<UUID,Child> next=new LinkedHashMap<>(n.children);
        plan.children.forEach((id,child) -> {
            require(!id.equals(n.sourceId) && !id.equals(n.targetId));
            Child previous=next.get(id);
            if (previous!=null) {
                require(previous.quantity==child.quantity); successor(previous.expected,child.expected);
                if(previous.expected.kind==ProofKind.NEGATIVE) require(child.expected.kind==ProofKind.NEGATIVE);
            } else require(plan.kind==TerminalKind.SOURCE_SCATTER && !n.targetApplied);
            next.put(id,child);
        });
        require(next.size()<=2);
        int parts=next.values().stream().mapToInt(Child::quantity).sum();
        require(parts<=n.quantity);
        if(plan.kind==TerminalKind.SOURCE_SCATTER && !n.targetApplied) require(parts==n.quantity);
        if(plan.kind==TerminalKind.ITEM_DESTROYED)
            require(plan.children.values().stream().anyMatch(c -> c.expected.kind==ProofKind.NEGATIVE));
        if(!n.targetApplied && plan.source.kind==ProofKind.NEGATIVE && next.isEmpty())
            require(plan.kind==TerminalKind.SOURCE_DESTROYED);
        n.children=Map.copyOf(next); n.sourceExpected=plan.source; n.targetExpected=plan.target;
        n.outcome=n.targetApplied ? (plan.target.kind==ProofKind.NEGATIVE?Outcome.DESTROYED:Outcome.DELIVERED)
                : (plan.source.kind==ProofKind.NEGATIVE
                    ? (next.values().stream().allMatch(c -> c.expected.kind==ProofKind.NEGATIVE)
                        ? Outcome.DESTROYED : Outcome.SCATTERED) : Outcome.CANCELLED);
    }
    private static boolean sealable(Model n) {
        if(!Objects.equals(n.sourceExpected,n.sourceSaved) || !Objects.equals(n.targetExpected,n.targetSaved)) return false;
        if(!n.terminalPending) return n.sourceApplied && n.targetApplied;
        return n.terminalAcked && n.terminalApplied && n.children.entrySet().stream()
                .allMatch(e -> e.getValue().expected.equals(n.childSaved.get(e.getKey())));
    }
    private static Proof expected(Model n, Side side) {
        Objects.requireNonNull(side); return side==Side.SOURCE?n.sourceExpected:n.targetExpected;
    }
    private static void start(Model n, UUID operation) {
        Objects.requireNonNull(operation); require(!operation.equals(n.stamp.operationId));
        n.stamp=new Stamp(operation,Math.addExact(n.stamp.expectedRevision,1));
    }
    private static void identity(Receipt receipt,UUID id) { require(receipt!=null && id.equals(receipt.endpointId)); }
    /** Revision monotonicity only. The owner must verify direct receipt/WAL
     * ancestry and the required postimage; a larger revision proves no coverage. */
    private static void successor(Proof old,Proof next) {
        require(next.receipt.revision>=old.receipt.revision);
        if(next.receipt.revision==old.receipt.revision) require(next.equals(old));
    }
    private static void supersede(Proof old,Proof next,boolean historical) {
        if(historical) successor(old,next);
        else require(next.receipt.revision>=old.receipt.revision);
    }
    private static boolean finished(Stage stage) {
        return stage==Stage.SEALED_DELIVERED || stage==Stage.CANCELLED || stage==Stage.DESTROYED || stage==Stage.SCATTERED;
    }
    private static void require(boolean condition) { if(!condition) throw invalid(); }
    private static IllegalStateException invalid() { return new IllegalStateException("food-transfer-invalid-transition-or-proof"); }
}
