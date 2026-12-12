package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Immutable owner-thread business replay of already-forced WAL frames. Frame ACKs and
 * SEALED assertions do not independently prove endpoint disk saves; the real owner must
 * establish those witnesses before appending PREPARE/SEALED. No unlocking or compensation.
 */
public final class FoodTransactionJournalIndex {
    public static final int MAX_ENDPOINTS=256,MAX_ACTIVE_TRANSACTIONS=128;
    public enum Stage { PREPARED, COMMITTED, APPLIED, SEALED, ABORTED, TERMINATING, TERMINATED }
    public enum SnapshotMatch { EXACT_BEFORE, EXACT_AFTER, HISTORICAL_SEALED, CONFLICT, UNKNOWN }
    public record Endpoint(FoodEndpointReceipt receipt,FoodInventoryImage image,UUID activeTransaction,
                           boolean historical) { }
    public record Transaction(FoodPickupRecord record,Stage stage,Transition committed,long sealedSequence) {
        public Transaction(FoodPickupRecord record,Stage stage,Transition committed){this(record,stage,committed,0);}
    }
    public record KnownHead(FoodEndpointReceipt receipt,FoodInventoryImage image,boolean historical) { }
    public enum MigrationStage { PREPARED, DEST_SAVED, SEALED }
    public record Retirement(FoodResidentMarkerRetirementPlan plan,FoodResidentMarkerRetirementSeal seal) {
        public Retirement {Objects.requireNonNull(plan);}
        public boolean active(){return seal==null;}
    }
    /** Irreversible real-event claim, not a disk-absence proof or refund. */
    public record Death(FoodResidentDeathPlan plan,List<FoodResidentDeathAbsence> absences,FoodResidentDeathSeal seal,List<FoodActiveResidentDeathSourceSaved> sources) {
        public Death(FoodResidentDeathPlan p,List<FoodResidentDeathAbsence> a,FoodResidentDeathSeal s){this(p,a,s,List.of());}
        public Death {Objects.requireNonNull(plan);absences=List.copyOf(absences);sources=List.copyOf(sources);}
        public FoodActiveResidentDeathSourceSaved latestSourceSaved(){return sources.isEmpty()?null:sources.getLast();}
        public FoodResidentDeathAbsence latestAbsence(){return absences.isEmpty()?null:absences.getLast();}
        public boolean active(){return seal==null;}
    }
    public record Migration(FoodResidentMigrationPlan plan,FoodResidentMigrationSaved saved,FoodResidentMigrationSeal seal,List<FoodResidentMigrationSaved> savedHistory) {
        public Migration {savedHistory=List.copyOf(savedHistory);}
        public Migration(FoodResidentMigrationPlan plan,FoodResidentMigrationSaved saved,FoodResidentMigrationSeal seal){this(plan,saved,seal,saved==null?List.of():List.of(saved));}
        public MigrationStage stage(){return seal!=null?MigrationStage.SEALED:saved!=null?MigrationStage.DEST_SAVED:MigrationStage.PREPARED;}
    }
    public static final int MAX_SCATTER_PLANS=64,MAX_SCATTER_CHILDREN=64*302;
    public record ScatterDraft(UUID parentId,List<FoodSourceScatterRecords.Part> parts){public ScatterDraft{parts=List.copyOf(parts);}}
    public record ScatterChild(UUID operationId,int ordinal,UUID incarnation) {}
    public enum ChildAuthorityState { ORIGINAL, IN_PICKUP, TRANSFERRED, CANCELLED, DESTROYED }
    /** Latest ownership view. The original scatter origin and seal never change. */
    public record ChildAuthority(ChildAuthorityState state,FoodSourceScatterPlan.Child original,
            FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointSaveWitness.Route route,
            UUID successorTransaction,FoodEndpointReceipt targetFinal,long sealedSequence) { }
    public record ChildPickup(FoodScatterChildPickupPlan plan,FoodScatterChildPickupRecords.Committed committed,
            List<FoodScatterChildPickupRecords.TargetSaved> targetSaves,FoodScatterChildPickupRecords.SourceIntent sourceIntent,
            List<FoodScatterChildPickupRecords.SourceAbsence> absences,List<FoodScatterChildPickupRecords.Capture> captures,FoodScatterChildPickupRecords.Sealed seal,String latestHash,ChildPickupDeath death) {
        public ChildPickup {targetSaves=List.copyOf(targetSaves);absences=List.copyOf(absences);captures=List.copyOf(captures);}
        public ChildPickup(FoodScatterChildPickupPlan p,FoodScatterChildPickupRecords.Committed c,List<FoodScatterChildPickupRecords.TargetSaved> t,FoodScatterChildPickupRecords.SourceIntent i,List<FoodScatterChildPickupRecords.SourceAbsence> a,List<FoodScatterChildPickupRecords.Capture> k,FoodScatterChildPickupRecords.Sealed s,String h){this(p,c,t,i,a,k,s,h,null);}
        public boolean active(){return seal==null&&(death==null||death.seal()==null);}
        public FoodActiveChildPickupDeathContext.Outcome deathOutcome(){return death==null||death.seal()==null?null:death.plan().outcome();}
        public FoodScatterChildPickupRecords.TargetSaved latestTargetSaved(){return targetSaves.isEmpty()?null:targetSaves.getLast();}
        public FoodScatterChildPickupRecords.SourceAbsence latestAbsence(){return absences.isEmpty()?null:absences.getLast();}
        public FoodScatterChildPickupRecords.Capture latestCapture(FoodScatterChildPickupRecords.CaptureRole role){for(int i=captures.size()-1;i>=0;i--)if(captures.get(i).captureRole()==role)return captures.get(i);return null;}
    }
    public record ChildPickupDeath(FoodActiveChildPickupDeathPlan plan,List<FoodActiveChildPickupDeathRecords.Capture> captures,
            List<FoodActiveChildPickupDeathRecords.SourceSaved> sourceSaves,List<FoodActiveChildPickupDeathRecords.TargetAbsent> targetAbsences,
            FoodActiveChildPickupDeathRecords.Sealed seal,String latestHash) {
        public ChildPickupDeath {captures=List.copyOf(captures);sourceSaves=List.copyOf(sourceSaves);targetAbsences=List.copyOf(targetAbsences);}
        public boolean active(){return seal==null;}
        public FoodActiveChildPickupDeathRecords.Capture latestCapture(FoodActiveChildPickupDeathRecords.Role role){for(int i=captures.size()-1;i>=0;i--)if(captures.get(i).role()==role)return captures.get(i);return null;}
        public FoodActiveChildPickupDeathRecords.SourceSaved latestSourceSaved(){return sourceSaves.isEmpty()?null:sourceSaves.getLast();}
        public FoodActiveChildPickupDeathRecords.TargetAbsent latestTargetAbsent(){return targetAbsences.isEmpty()?null:targetAbsences.getLast();}
    }
    public record ChildReproof(List<FoodScatterChildReproofRecords.Capture> captures,List<FoodScatterChildReproofRecords.Saved> saved,
            List<FoodScatterChildReproofRecords.Verified> verified,String latestHash){
        public ChildReproof{captures=List.copyOf(captures);saved=List.copyOf(saved);verified=List.copyOf(verified);}
        public FoodScatterChildReproofRecords.Context latestContext(){return captures.isEmpty()?null:captures.getLast().context();}
        public FoodScatterChildReproofRecords.Capture latestCapture(FoodScatterChildReproofRecords.Role role){for(int i=captures.size()-1;i>=0;i--){var p=captures.get(i);if(p.role()==role&&p.context().headHash().equals(latestContext().headHash()))return p;}return null;}
        public FoodScatterChildReproofRecords.Saved latestSaved(FoodScatterChildReproofRecords.Role role){for(int i=saved.size()-1;i>=0;i--){var p=saved.get(i);if(p.role()==role&&latestContext()!=null&&p.context().headHash().equals(latestContext().headHash()))return p;}return null;}
        public FoodScatterChildReproofRecords.Verified latestVerified(){return verified.isEmpty()?null:verified.getLast();}
    }
    /** Child lookup is shallow; components and receipts remain in their shared plan. */
    public record Scatter(FoodSourceScatterPlan plan,FoodSourceScatterRecords.Prepared prepared,List<FoodSourceScatterRecords.ChildSaved> saved,
            FoodSourceScatterRecords.Reconcile reconcile,List<FoodSourceScatterRecords.Capture> captures,FoodSourceScatterRecords.Seal seal,String latestHash) {
        public Scatter {saved=List.copyOf(saved);captures=List.copyOf(captures);}
        public boolean active(){return seal==null;}
        public FoodSourceScatterRecords.Capture latestSourceCapture(){for(int i=captures.size()-1;i>=0;i--)if(captures.get(i).role()!=FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE)return captures.get(i);return null;}
        public FoodEndpointReceipt sourceReceipt(){return reconcile==null?plan.sourceFinalReceipt():reconcile.sourceAfter();}
        public FoodInventoryImage sourceImage(){return reconcile==null?plan.sourceEmptyImage():reconcile.afterImage();}
    }

    /** COMMIT fixes the exact two after receipts; APPLIED/SEALED repeat that immutable claim. */
    public record Transition(UUID operationId,long controllerGeneration,FoodEndpointReceipt source,
                             FoodEndpointReceipt target) {
        public Transition {
            if(operationId==null || controllerGeneration<0 || source==null || target==null)
                throw invalid("transition-fields");
        }
        public byte[] encode() {
            var nbt=new NbtCompound();nbt.putInt("schema",1);nbt.putUuid("operation",operationId);
            nbt.putLong("generation",controllerGeneration);nbt.put("source",source.toNbt());nbt.put("target",target.toNbt());
            return FoodInventoryImage.canonicalBytes(nbt,FoodTransactionWal.MAX_PAYLOAD_BYTES);
        }
        public static Transition decode(byte[] bytes) {
            var nbt=FoodInventoryImage.readCanonical(bytes,FoodTransactionWal.MAX_PAYLOAD_BYTES);
            if(!nbt.getKeys().equals(Set.of("schema","operation","generation","source","target"))
                    || !nbt.contains("schema",3) || nbt.getInt("schema")!=1 || !nbt.contains("operation",11)
                    || nbt.getIntArray("operation").length!=4 || !nbt.contains("generation",4)
                    || !nbt.contains("source",10) || !nbt.contains("target",10)) throw invalid("transition-format");
            var result=new Transition(nbt.getUuid("operation"),nbt.getLong("generation"),
                    FoodEndpointReceipt.fromNbt(nbt.get("source")),FoodEndpointReceipt.fromNbt(nbt.get("target")));
            if(!Arrays.equals(bytes,result.encode()))throw invalid("transition-noncanonical");
            return result;
        }
        public static Transition applied(FoodPickupRecord record,long commitSequence) {
            return new Transition(record.operationId(),record.controllerGeneration(),
                    after(record,record.sourceBefore(),record.sourceAfterImage(),commitSequence),
                    after(record,record.targetBefore(),record.targetAfterImage(),commitSequence));
        }
        public static Transition abort(FoodPickupRecord record) {
            return new Transition(record.operationId(),record.controllerGeneration(),record.sourceBefore(),record.targetBefore());
        }
        private static FoodEndpointReceipt after(FoodPickupRecord record,FoodEndpointReceipt before,
                                                 FoodInventoryImage image,long sequence) {
            var result=FoodEndpointReceipt.create(record.journalId(),before.identity(),Math.addExact(before.revision(),1),
                    record.operationId(),record.transactionId(),FoodEndpointReceipt.Phase.APPLIED,before.headHash(),image.digest(),sequence);
            if(!result.isSuccessorOf(before))throw invalid("commit-not-successor");
            return result;
        }
    }

    private final UUID journalId;
    private final long sequence;
    private final String headHash;
    private final Map<UUID,Endpoint> endpoints;
    private final Map<UUID,Transaction> transactions;
    private final Set<UUID> operations;
    private final Map<String,KnownHead> knownHeads;
    private final Map<UUID,FoodEndpointBirthRecord> births;
    private final Set<UUID> historicalBirths;
    private final Map<UUID,UUID> abandonedBirths;
    private final Map<UUID,FoodBirthCleanupPlan> cleanupPlans;
    private final Map<String,FoodEndpointBirthRecord> birthHistory;
    private final Map<String,UUID> abandonmentHistory;
    private final Map<String,FoodBirthCleanupPlan> cleanupHistory;
    private final Map<String,FoodBirthAddressRelease> releases;
    private final boolean birthRequired;
    private final Map<UUID,FoodEndpointRouteHead> routeHeads;
    private final long ownerOpenSequence;
    private final Map<UUID,Migration> migrationHistory;
    private final Map<UUID,Migration> migrations;
    private final Map<UUID,Retirement> retirements;
    private final Map<UUID,Death> deaths;
    private final Map<UUID,ScatterDraft> scatterDrafts;
    private final Map<UUID,Scatter> scatters;
    private final Map<UUID,ScatterChild> scatterChildren;
    private final Map<UUID,ChildPickup> childPickups;
    private final Map<UUID,ChildPickup> latestChildPickups;
    private final Map<UUID,ChildReproof> childReproofs;
    public static byte[] birthOwnerPayload(){return "birth-first-v1".getBytes(StandardCharsets.UTF_8);}
    private FoodTransactionJournalIndex(UUID journal,long sequence,String hash,Map<UUID,Endpoint> endpoints,
                                         Map<UUID,Transaction> transactions,Set<UUID> operations,Map<String,KnownHead> knownHeads,
                                         Map<UUID,FoodEndpointBirthRecord> births,Set<UUID> historicalBirths,Map<UUID,UUID> abandonedBirths,
                                         Map<UUID,FoodBirthCleanupPlan> cleanupPlans,Map<String,FoodEndpointBirthRecord> birthHistory,
                                         Map<String,UUID> abandonmentHistory,Map<String,FoodBirthCleanupPlan> cleanupHistory,
                                         Map<String,FoodBirthAddressRelease> releases,boolean birthRequired,
                                         Map<UUID,FoodEndpointRouteHead> routeHeads,long ownerOpenSequence,Map<UUID,Migration> migrationHistory,
                                         Map<UUID,Retirement> retirements,Map<UUID,Death> deaths,
                                         Map<UUID,ScatterDraft> scatterDrafts,Map<UUID,Scatter> scatters,Map<UUID,ScatterChild> scatterChildren,
                                         Map<UUID,ChildPickup> childPickups,Map<UUID,ChildReproof> childReproofs) {
        journalId=Objects.requireNonNull(journal);this.sequence=sequence;headHash=hash;
        this.endpoints=Map.copyOf(endpoints);this.transactions=Map.copyOf(transactions);this.operations=Set.copyOf(operations);
        this.knownHeads=Map.copyOf(knownHeads);
        this.births=Map.copyOf(births);this.historicalBirths=Set.copyOf(historicalBirths);this.birthRequired=birthRequired;
        this.abandonedBirths=Map.copyOf(abandonedBirths);
        this.cleanupPlans=Map.copyOf(cleanupPlans);
        this.birthHistory=Map.copyOf(birthHistory);this.abandonmentHistory=Map.copyOf(abandonmentHistory);
        this.cleanupHistory=Map.copyOf(cleanupHistory);this.releases=Map.copyOf(releases);
        this.routeHeads=Map.copyOf(routeHeads);this.ownerOpenSequence=ownerOpenSequence;
        this.migrationHistory=Map.copyOf(migrationHistory);
        var latest=new HashMap<UUID,Migration>();for(var m:migrationHistory.values()){
            UUID id=m.plan().rootUuid();var old=latest.get(id);if(old==null||old.plan().requiredWalSequence()<m.plan().requiredWalSequence())latest.put(id,m);
        }this.migrations=Map.copyOf(latest);
        this.retirements=Map.copyOf(retirements);
        this.deaths=Map.copyOf(deaths);
        this.scatterDrafts=Map.copyOf(scatterDrafts);this.scatters=Map.copyOf(scatters);this.scatterChildren=Map.copyOf(scatterChildren);
        this.childPickups=Map.copyOf(childPickups);var pickupHeads=new HashMap<UUID,ChildPickup>();
        for(var p:childPickups.values()){var old=pickupHeads.get(p.plan().sourceUuid());if(old==null||old.plan().requiredWalSequence()<p.plan().requiredWalSequence())pickupHeads.put(p.plan().sourceUuid(),p);}this.latestChildPickups=Map.copyOf(pickupHeads);
        this.childReproofs=Map.copyOf(childReproofs);
    }
    public static FoodTransactionJournalIndex replay(FoodTransactionWal.Loaded loaded,RegistryWrapper.WrapperLookup lookup) {
        var result=new FoodTransactionJournalIndex(loaded.journalId(),0,headerHash(loaded.journalId()),Map.of(),Map.of(),Set.of(),Map.of(),Map.of(),Set.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),false,Map.of(),0,Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of());
        for(var frame:loaded.frames())result=result.acceptForced(frame,lookup);
        return result;
    }
    public UUID journalId(){return journalId;}
    public long sequence(){return sequence;}
    public String headHash(){return headHash;}
    public Map<UUID,Endpoint> endpoints(){return endpoints;}
    public Map<UUID,Transaction> transactions(){return transactions;}
    public Endpoint endpoint(UUID id){return endpoints.get(id);}
    public Transaction transaction(UUID id){return transactions.get(id);}
    public Optional<FoodSealedFinancialParent> sealedFinancialParent(FoodEndpointReceipt targetReceipt){return FoodSealedFinancialParent.resolve(this,targetReceipt);}
    public Map<String,KnownHead> knownHeads(){return knownHeads;}
    public Map<UUID,FoodEndpointBirthRecord> births(){return births;}
    public FoodEndpointBirthRecord birth(UUID id){return births.get(id);}
    public boolean birthRequired(){return birthRequired;}
    public Map<UUID,FoodEndpointRouteHead> routeHeads(){return routeHeads;}
    public FoodEndpointRouteHead routeHead(UUID endpoint){return routeHeads.get(endpoint);}
    public long ownerOpenSequence(){return ownerOpenSequence;}
    /** Immutable history keyed by globally unique migration operation. */
    public Map<UUID,Migration> migrationHistory(){return migrationHistory;}
    /** Latest migration for each endpoint, including SEALED history; never removes forced obligations. */
    public Map<UUID,Migration> migrations(){return migrations;}
    public Migration migration(UUID endpoint){return migrations.get(endpoint);}
    public boolean migrationActive(UUID endpoint){var m=migration(endpoint);return m!=null&&m.stage()!=MigrationStage.SEALED;}
    /** Keyed by the original migration operation, not the distinct retirement operation. */
    public Map<UUID,Retirement> retirements(){return retirements;}
    public Map<UUID,Death> deaths(){return deaths;}
    public Death death(UUID endpoint){return deaths.get(endpoint);}
    public Map<UUID,Scatter> scatters(){return scatters;} public Scatter scatter(UUID operation){return scatters.get(operation);}
    public Map<UUID,ScatterDraft> scatterDrafts(){return scatterDrafts;}
    public Map<UUID,ScatterChild> scatterChildren(){return scatterChildren;} public ScatterChild scatterChild(UUID id){return scatterChildren.get(id);}
    public Scatter scatterForSource(UUID source){return scatters.values().stream().filter(s->s.plan().sourceBefore().identity().endpointId().equals(source)).max(Comparator.comparingLong(s->s.plan().requiredWalSequence())).orElse(null);}
    public boolean scatterActive(UUID source){var s=scatterForSource(source);return s!=null&&s.active();}
    public FoodSourceScatterPlan.Child scatterChildPlan(UUID id){var r=scatterChildren.get(id);return r==null?null:scatters.get(r.operationId()).plan().childByOrdinal(r.ordinal());}
    public Map<UUID,ChildPickup> childPickups(){return childPickups;}
    public ChildPickup childPickup(UUID transaction){return childPickups.get(transaction);}
    public ChildPickupDeath childPickupDeath(UUID transaction){var p=childPickup(transaction);return p==null?null:p.death();}
    public ChildPickupDeath childPickupDeathForTarget(UUID target){return childPickups.values().stream().filter(p->p.death()!=null&&p.plan().targetUuid().equals(target)).map(ChildPickup::death).findFirst().orElse(null);}
    /** Null means a lawful active later owner must finish first; unknown/broken
     * authority is an error. It is never permission to omit source validation. */
    public FoodActiveChildPickupDeathRecords.SourceAuthority childDeathSourceAuthority(UUID transaction){
        var d=childPickupDeath(transaction);if(d==null)throw invalid("child-death-missing-plan");var p=latestChildPickup(d.plan().sourceUuid());
        if(p==null)throw invalid("child-death-source-authority-missing");
        if(p.plan().transactionId().equals(transaction))return new FoodActiveChildPickupDeathRecords.SourceAuthority(d.plan().sourceRetained()?FoodActiveChildPickupDeathRecords.SourceState.ORIGINAL:FoodActiveChildPickupDeathRecords.SourceState.DESTROYED,transaction,d.plan().sourceReceipt(),d.plan().sourceImage(),d.plan().headHash());
        if(!d.plan().sourceRetained()||d.seal()==null||p.plan().requiredWalSequence()<=d.seal().requiredWalSequence()
                ||!p.plan().originalOrigin().equals(d.plan().context().plan().originalOrigin())||!p.plan().sourceBefore().equals(d.plan().sourceReceipt())||!FoodSourceScatterPlan.same(p.plan().sourceBeforeImage(),d.plan().sourceImage()))throw invalid("child-death-source-unrelated-successor");
        if(p.active())return null;
        if(p.seal()!=null)return new FoodActiveChildPickupDeathRecords.SourceAuthority(FoodActiveChildPickupDeathRecords.SourceState.TRANSFERRED,p.plan().transactionId(),p.seal().sourceAfter(),p.plan().sourceAfterImage(),p.seal().headHash());
        var next=p.death();if(next==null||next.seal()==null)throw invalid("child-death-source-successor-unsealed");
        return new FoodActiveChildPickupDeathRecords.SourceAuthority(next.plan().sourceRetained()?FoodActiveChildPickupDeathRecords.SourceState.ORIGINAL:FoodActiveChildPickupDeathRecords.SourceState.DESTROYED,p.plan().transactionId(),next.plan().sourceReceipt(),next.plan().sourceImage(),next.plan().headHash());
    }
    public boolean childDeathVerifiedCurrent(UUID transaction){var d=childPickupDeath(transaction);if(d==null||d.seal()==null)return false;try{return childDeathProofsCurrent(d);}catch(IllegalArgumentException invalid){return false;}}
    public ChildReproof childReproof(UUID transaction){return childReproofs.get(transaction);}
    public Map<UUID,ChildReproof> childReproofs(){return childReproofs;}
    public boolean childReproofTargetLocked(UUID target){return childReproofs.values().stream().anyMatch(r->reproofPending(r)&&r.latestContext().targetReceipt().identity().endpointId().equals(target));}
    private boolean reproofPending(ChildReproof r){return r.latestContext()!=null&&r.latestContext().ownerOpenSequence()==ownerOpenSequence&&(r.latestVerified()==null||r.latestVerified().context().ownerOpenSequence()!=ownerOpenSequence||!r.latestVerified().context().headHash().equals(r.latestContext().headHash()));}
    public boolean childReproofVerifiedCurrent(UUID transaction){var r=childReproof(transaction);var v=r==null?null:r.latestVerified();if(v==null||r.latestContext()==null||!v.context().headHash().equals(r.latestContext().headHash())||v.context().ownerOpenSequence()!=ownerOpenSequence)return false;try{requireChildReproofContext(v.context());return true;}catch(IllegalArgumentException invalid){return false;}}
    public ChildPickup latestChildPickup(UUID source){return latestChildPickups.get(source);}
    public boolean childPickupTargetLocked(UUID target){return childPickups.values().stream().anyMatch(p->p.active()&&p.plan().targetUuid().equals(target));}
    /** Durable actor ownership exists before the runtime recovery actor binds.
     * A fault or wrong physical image does not retire that ownership. */
    public boolean childPickupTargetLocked(UUID target,String dimension){return childPickups.values().stream().anyMatch(p->p.active()
            &&p.plan().targetUuid().equals(target)&&p.plan().targetRoute().dimension().equals(dimension));}
    public ChildAuthority effectiveChildHead(UUID source){var original=scatterChildPlan(source);if(original==null)return null;var p=latestChildPickup(source);
        if(p!=null&&p.death()!=null&&p.death().seal()!=null){var d=p.death();return new ChildAuthority(d.plan().sourceRetained()?ChildAuthorityState.ORIGINAL:ChildAuthorityState.DESTROYED,original,d.plan().sourceReceipt(),d.plan().sourceImage(),d.plan().sourceRoute(),p.plan().transactionId(),d.plan().targetDestroyed(),d.seal().requiredWalSequence());}
        if(p!=null&&p.seal()!=null)return new ChildAuthority(ChildAuthorityState.TRANSFERRED,original,p.seal().sourceAfter(),p.plan().sourceAfterImage(),p.plan().sourceRoute(),p.plan().transactionId(),p.seal().targetAfter(),p.seal().requiredWalSequence());
        return new ChildAuthority(p!=null?ChildAuthorityState.IN_PICKUP:scatterChildCancelled(source)?ChildAuthorityState.CANCELLED:ChildAuthorityState.ORIGINAL,original,original.finalReceipt(),original.image(),original.route(),p==null?null:p.plan().transactionId(),null,0);
    }
    public Retirement markerRetirement(UUID migrationOperation){return retirements.get(migrationOperation);}
    public boolean markerRetirementActive(UUID endpoint){return retirements.values().stream()
            .anyMatch(r->r.active()&&r.plan().routeHead().rootUuid().equals(endpoint));}
    public boolean markerRetired(FoodResidentMigrationMarker marker){if(marker==null)return false;
        var r=markerRetirement(marker.operationId());return r!=null&&!r.active()&&r.plan().marker().equals(marker);}
    public boolean birthHistorical(UUID id){return historicalBirths.contains(id);}
    /** Irreversible identity tombstone, neither inventory refund nor native absence/save proof. */
    public boolean birthAbandoned(UUID id){return abandonedBirths.containsKey(id);}
    public Set<UUID> abandonedBirths(){return abandonedBirths.keySet();}
    /** Original forced cancellation operation, restored by replay; null means never abandoned. */
    public UUID birthAbandonmentOperation(UUID id){return abandonedBirths.get(id);}
    public FoodBirthCleanupPlan cleanupPlan(UUID id){return cleanupPlans.get(id);}
    public Map<UUID,FoodBirthCleanupPlan> cleanupPlans(){return cleanupPlans;}
    public Map<String,FoodEndpointBirthRecord> birthHistory(){return birthHistory;}
    public FoodEndpointBirthRecord birthExact(FoodEndpointBirth birth){if(birth==null)return null;var found=birthHistory.get(birth.headHash());return found!=null&&found.birth().equals(birth)?found:null;}
    public boolean birthReleased(FoodEndpointBirth birth){return birthExact(birth)!=null&&releases.containsKey(birth.headHash());}
    /** UUID overload refers only to the current incarnation. */
    public boolean birthReleased(UUID id){var current=births.get(id);return current!=null&&birthReleased(current.birth());}
    public boolean birthAbandoned(FoodEndpointBirth birth){return birthExact(birth)!=null&&abandonmentHistory.containsKey(birth.headHash());}
    public UUID birthAbandonmentOperation(FoodEndpointBirth birth){return birthExact(birth)==null?null:abandonmentHistory.get(birth.headHash());}
    public FoodBirthCleanupPlan cleanupPlan(FoodEndpointBirth birth){return birthExact(birth)==null?null:cleanupHistory.get(birth.headHash());}
    public FoodBirthAddressRelease releaseFor(FoodBirthCancellation marker){if(marker==null)return null;var found=releases.get(marker.birth().headHash());return found!=null&&found.plan().marker().equals(marker)?found:null;}
    public Map<String,FoodBirthCleanupPlan> cleanupHistory(){return cleanupHistory;}
    public Map<String,UUID> abandonmentHistory(){return abandonmentHistory;}
    public Map<String,FoodBirthAddressRelease> addressReleases(){return releases;}
    public int activeCount(){return (int)(transactions.values().stream().filter(t->t.stage()!=Stage.SEALED && t.stage()!=Stage.ABORTED && t.stage()!=Stage.TERMINATED).count()+childPickups.values().stream().filter(ChildPickup::active).count()+childReproofs.values().stream().filter(this::reproofPending).count());}

    /** Call only after real WAL force ACK on the owner thread; never from its byte-only writer. */
    public FoodTransactionJournalIndex acceptForced(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup) {
        return reduceFrame(frame,lookup);
    }
    /** Pure candidate validation before submission. It publishes no index and proves no force. */
    public void validateAppend(FoodTransactionWal.Event event,RegistryWrapper.WrapperLookup lookup){
        Objects.requireNonNull(event);
        var candidate=new FoodTransactionWal.Frame(sequence+1,headHash,"unforced",event);
        reduceFrame(new FoodTransactionWal.Frame(candidate.sequence(),candidate.previousHash(),frameHash(candidate),event),lookup);
    }
    private FoodTransactionJournalIndex reduceFrame(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup) {
        if(frame==null || frame.sequence()!=sequence+1 || frame.sequence()>FoodTransactionWal.MAX_RECORDS
                || !headHash.equals(frame.previousHash()) || !frame.hash().equals(frameHash(frame)))throw invalid("frame-chain");
        var nextEndpoints=new HashMap<>(endpoints);var nextTransactions=new HashMap<>(transactions);var nextOperations=new HashSet<>(operations);
        var nextHeads=new HashMap<>(knownHeads);
        var nextBirths=new HashMap<>(births);var nextHistoricalBirths=new HashSet<>(historicalBirths);
        var nextAbandonedBirths=new HashMap<>(abandonedBirths);boolean nextBirthRequired=birthRequired;
        var nextCleanupPlans=new HashMap<>(cleanupPlans);
        var nextBirthHistory=new HashMap<>(birthHistory);var nextAbandonmentHistory=new HashMap<>(abandonmentHistory);
        var nextCleanupHistory=new HashMap<>(cleanupHistory);var nextReleases=new HashMap<>(releases);
        var nextRoutes=new HashMap<>(routeHeads);long nextOwnerOpenSequence=ownerOpenSequence;
        var nextMigrations=new HashMap<>(migrationHistory);
        var nextRetirements=new HashMap<>(retirements);
        var nextDeaths=new HashMap<>(deaths);
        var nextDrafts=new HashMap<>(scatterDrafts);var nextScatters=new HashMap<>(scatters);var nextChildren=new HashMap<>(scatterChildren);
        var nextChildPickups=new HashMap<>(childPickups);
        var nextChildReproofs=new HashMap<>(childReproofs);
        var event=frame.event();
        boolean deathEvent=Set.of(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,
                FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE,FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED,FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED).contains(event.kind());
        boolean scatterEvent=event.kind().name().startsWith("SCATTER_");
        boolean childPickupEvent=FoodScatterChildPickupRecords.isKind(event.kind());
        boolean childReproofEvent=FoodScatterChildReproofRecords.isKind(event.kind());
        boolean childDeathEvent=FoodActiveChildPickupDeathRecords.isKind(event.kind());
        if(event.parentId()!=null&&!deathEvent&&!scatterEvent&&!childPickupEvent&&!childReproofEvent&&!childDeathEvent)throw invalid("unsupported-terminal-parent");
        if(event.kind().name().equals("OWNER_OPEN")) {
            byte[] payload=event.payloadBytes();boolean marker=Arrays.equals(payload,birthOwnerPayload());
            if(payload.length!=0 && !marker || transactions.containsKey(event.transactionId())
                    || !nextOperations.add(event.transactionId()))throw invalid("owner-open-payload-or-duplicate");
            nextBirthRequired|=marker;
            nextOwnerOpenSequence=frame.sequence();
            // Incomplete fragments have no financial rights and admitted no children.
            nextDrafts.clear();
        } else if(scatterEvent) {
            reduceScatter(frame,lookup,nextEndpoints,nextOperations,nextHeads,nextDrafts,nextScatters,nextChildren);
        } else if(childPickupEvent) {
            reduceChildPickup(frame,lookup,nextEndpoints,nextOperations,nextHeads,nextChildPickups);
        } else if(childReproofEvent){
            reduceChildReproof(frame,lookup,nextChildReproofs);
        } else if(childDeathEvent){
            reduceChildDeath(frame,lookup,nextEndpoints,nextOperations,nextHeads,nextChildPickups);
        } else if(event.kind()==FoodTransactionWal.Kind.BIRTH) {
            var record=FoodEndpointBirthRecord.decode(event.payloadBytes(),lookup);var birth=record.birth();var id=birth.identity().endpointId();
            if(deaths.containsKey(id)||scatterChildren.containsKey(id)||scatterActive(id))throw invalid("birth-destroyed-resident-or-scatter");
            var previous=births.get(id);
            long identityCount=birthHistory.size()+endpoints.keySet().stream().filter(e->!births.containsKey(e)).count();
            if(!birthRequired || !birth.journalId().equals(journalId) || birth.requiredWalSequence()!=frame.sequence()
                    || !event.transactionId().equals(birth.operationId()) || endpoints.containsKey(id) || previous!=null&&(!birthReleased(previous.birth())
                        ||previous.birth().identity().kind()!=birth.identity().kind()||!previous.birth().identity().dimension().equals(birth.identity().dimension()))
                    || identityCount>=MAX_ENDPOINTS || transactions.containsKey(birth.operationId()) || !nextOperations.add(birth.operationId())
                    || birthHistory.values().stream().anyMatch(b->b.birth().identity().incarnation().equals(birth.identity().incarnation()))
                    || birthHistory.values().stream().anyMatch(b->sameNativeAddress(b.birth().identity(),birth.identity())&&!birthReleased(b.birth())&&!scatterAddressReleased(b.birth().identity()))
                    || endpoints.values().stream().anyMatch(e->e.receipt().identity().incarnation().equals(birth.identity().incarnation())
                        ||sameNativeAddress(e.receipt().identity(),birth.identity())&&!scatterAddressReleased(e.receipt().identity())))
                throw invalid("birth-scope-duplicate-or-capacity");
            nextBirths.put(id,record);nextBirthHistory.put(birth.headHash(),record);
            // These compatibility views always describe the current UUID incarnation.
            nextHistoricalBirths.remove(id);nextAbandonedBirths.remove(id);nextCleanupPlans.remove(id);
        } else if(event.kind()==FoodTransactionWal.Kind.BIRTH_RETIRED) {
            var record=FoodEndpointBirthRecord.decode(event.payloadBytes(),lookup);UUID id=record.birth().identity().endpointId();
            var previous=births.get(id);
            if(previous==null || endpoints.containsKey(id) || historicalBirths.contains(id) || abandonedBirths.containsKey(id)
                    || !previous.birth().equals(record.birth()) || !Arrays.equals(previous.image().bytes(),record.image().bytes())
                    || transactions.containsKey(event.transactionId()) || !nextOperations.add(event.transactionId()))throw invalid("birth-retirement-invalid");
            nextHistoricalBirths.add(id);
        } else if(event.kind()==FoodTransactionWal.Kind.BIRTH_ABANDONED) {
            // Exact original registration payload; the unique cancellation operation lives
            // in the WAL envelope. This only revokes the old identity forever. The owner
            // separately fences old native captures before releasing/reusing an address.
            var record=FoodEndpointBirthRecord.decode(event.payloadBytes(),lookup);UUID id=record.birth().identity().endpointId();
            var previous=births.get(id);
            if(markerRetirementActive(id))throw invalid("birth-abandonment-active-marker-retirement");
            if(previous==null || endpoints.containsKey(id) || historicalBirths.contains(id) || abandonedBirths.containsKey(id)
                    || !previous.birth().equals(record.birth()) || !Arrays.equals(previous.image().bytes(),record.image().bytes())
                    || knownHeads.values().stream().anyMatch(head->head.receipt().identity().endpointId().equals(id))
                    || transactions.values().stream().anyMatch(tx->tx.record().sourceBefore().identity().endpointId().equals(id)
                        || tx.record().targetBefore().identity().endpointId().equals(id))
                    || transactions.containsKey(event.transactionId()) || !nextOperations.add(event.transactionId()))
                throw invalid("birth-abandonment-scope-history-image-or-operation");
            nextAbandonedBirths.put(id,event.transactionId());
            nextAbandonmentHistory.put(record.birth().headHash(),event.transactionId());
        } else if(event.kind()==FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED) {
            var plan=FoodBirthCleanupPlan.decode(event.payloadBytes(),lookup);var marker=plan.marker();UUID id=marker.identity().endpointId();
            var registered=births.get(id);
            if(markerRetirementActive(id))throw invalid("birth-cleanup-active-marker-retirement");
            if(registered==null||!registered.birth().equals(marker.birth())||!birthAbandoned(id)||birthHistorical(id)
                    ||!Objects.equals(abandonedBirths.get(id),marker.cancellationOperation())||cleanupPlans.containsKey(id)
                    ||endpoints.containsKey(id)||knownHeads.values().stream().anyMatch(head->head.receipt().identity().endpointId().equals(id))
                    ||transactions.values().stream().anyMatch(tx->tx.record().sourceBefore().identity().endpointId().equals(id)
                        ||tx.record().targetBefore().identity().endpointId().equals(id))
                    ||!marker.journalId().equals(journalId)||marker.requiredWalSequence()!=frame.sequence()
                    ||!marker.operationId().equals(event.transactionId())||transactions.containsKey(event.transactionId())
                    ||!nextOperations.add(event.transactionId()))throw invalid("birth-cleanup-prepare-scope-history-operation-or-sequence");
            // Current frozen image is intentionally independent of the old registration
            // image. The owner must still verify real current object/lease/native proof.
            nextCleanupPlans.put(id,plan);
            nextCleanupHistory.put(marker.birth().headHash(),plan);
        } else if(event.kind()==FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED) {
            var release=FoodBirthAddressRelease.decode(event.payloadBytes(),lookup);var plan=release.plan();var marker=plan.marker();var birth=marker.birth();
            var prepared=cleanupHistory.get(birth.headHash());
            if(markerRetirementActive(birth.identity().endpointId()))throw invalid("birth-release-active-marker-retirement");
            if(birthExact(birth)==null||!birthAbandoned(birth)||prepared==null||!Arrays.equals(prepared.encode(),plan.encode())
                    ||releases.containsKey(birth.headHash())||!Objects.equals(abandonmentHistory.get(birth.headHash()),marker.cancellationOperation())
                    ||endpoints.containsKey(birth.identity().endpointId())||!birth.journalId().equals(journalId)
                    ||release.requiredWalSequence()!=frame.sequence()||!release.releaseOperation().equals(event.transactionId())
                    ||transactions.containsKey(event.transactionId())||!nextOperations.add(event.transactionId()))throw invalid("birth-address-release-scope-plan-operation-or-sequence");
            // No endpoint unlock or native proof is manufactured by this replay claim.
            nextReleases.put(birth.headHash(),release);
        } else if(event.kind()==FoodTransactionWal.Kind.ROUTE_BOUND) {
            var bound=FoodEndpointRouteHead.decode(event.payloadBytes(),lookup);
            if(bound.legacyOrigin()!=null)throw invalid("fresh-route-binding-legacy-provenance");
            UUID id=bound.birth().identity().endpointId();var registered=births.get(id);var endpoint=endpoints.get(id);
            if(markerRetirementActive(id))throw invalid("route-binding-active-marker-retirement");
            var parent=sealedFinancialParent(bound.receipt());
            var match=validateHistoricalSnapshot(bound.receipt(),bound.image());
            if(!birthRequired||bound.epoch()!=1||routeHeads.containsKey(id)||routeHeads.size()>=MAX_ENDPOINTS
                    ||registered==null||!registered.birth().equals(bound.birth())||birthAbandoned(bound.birth())
                    ||!journalId.equals(bound.birth().journalId())||bound.birth().requiredWalSequence()<=ownerOpenSequence
                    ||endpoint==null||!endpoint.historical()||endpoint.activeTransaction()!=null||!endpoint.receipt().equals(bound.receipt())
                    ||parent.isEmpty()||match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN
                    ||bound.route().chunkX()!=(bound.birth().identity().x()>>4)||bound.route().chunkZ()!=(bound.birth().identity().z()>>4)
                    ||bound.requiredWalSequence()!=frame.sequence()||!bound.operationId().equals(event.transactionId())
                    ||transactions.containsKey(event.transactionId())||!nextOperations.add(event.transactionId()))
                throw invalid("route-binding-birth-head-image-origin-operation-or-sequence");
            // Replay fixes a storage route, never proves the current object was saved or unlocks it.
            nextRoutes.put(id,bound);
        } else if(event.kind()==FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND) {
            var bound=FoodEndpointRouteHead.decode(event.payloadBytes(),lookup);
            var origin=bound.legacyOrigin();UUID id=bound.rootUuid();var endpoint=endpoints.get(id);
            var parent=transactions.get(bound.receipt().transactionId());
            var match=validateHistoricalSnapshot(bound.receipt(),bound.image());
            if(origin==null||bound.birth()!=null||bound.epoch()!=1||routeHeads.containsKey(id)||routeHeads.size()>=MAX_ENDPOINTS
                    ||births.containsKey(id)||birthHistory.values().stream().anyMatch(b->b.birth().identity().endpointId().equals(id))
                    ||endpoint==null||!endpoint.historical()||endpoint.activeTransaction()!=null||!endpoint.receipt().equals(origin.receipt())
                    ||parent==null||parent.stage()!=Stage.SEALED||parent.sealedSequence()!=origin.sealedWalSequence()
                    ||!journalId.equals(origin.journalId())||match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN
                    ||cleanupPlans.containsKey(id)||migrationActive(id)||markerRetirementActive(id)
                    ||origin.requiredWalSequence()!=frame.sequence()||bound.requiredWalSequence()!=frame.sequence()
                    ||!bound.operationId().equals(event.transactionId())||transactions.containsKey(event.transactionId())
                    ||!nextOperations.add(event.transactionId()))throw invalid("legacy-route-binding-origin-head-image-order");
            // A distinct native-read provenance. Never enrolls a birth or rewrites financial history.
            nextRoutes.put(id,bound);
        } else if(event.kind()==FoodTransactionWal.Kind.MIGRATION_PREPARED) {
            var plan=FoodResidentMigrationPlan.decode(event.payloadBytes(),lookup);UUID id=plan.rootUuid();
            if(markerRetirementActive(id)||childReproofTargetLocked(id))throw invalid("migration-active-marker-retirement-or-child-reproof");
            var current=routeHeads.get(id);var endpoint=endpoints.get(id);var born=births.get(id);
            var parent=sealedFinancialParent(plan.receipt());var match=validateHistoricalSnapshot(plan.receipt(),plan.image());
            var resident=FoodInventoryImage.readCanonical(plan.residentNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);
            if(resident.contains(FoodResidentMigrationMarker.TAG)){
                var old=migrationHistory.get(plan.source().operationId());
                var oldMarker=FoodResidentMigrationMarker.fromNbt(resident.get(FoodResidentMigrationMarker.TAG));
                if(old==null||old.stage()!=MigrationStage.SEALED||!old.plan().marker().equals(oldMarker)||markerRetired(oldMarker))
                    throw invalid("migration-previous-marker");
            }
            if(current==null||!Arrays.equals(current.encode(),plan.source().encode())
                    ||!residentRouteIdentity(current,plan.birth(),plan.legacyOrigin())
                    ||endpoint==null||endpoint.activeTransaction()!=null||!endpoint.historical()||!endpoint.receipt().equals(plan.receipt())
                    ||parent.isEmpty()||match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN
                    ||cleanupPlans.containsKey(id)||migrationActive(id)||migrationHistory.size()>=FoodTransactionWal.MAX_RECORDS
                    ||plan.requiredWalSequence()!=frame.sequence()||!plan.operationId().equals(event.transactionId())
                    ||transactions.containsKey(event.transactionId())||!nextOperations.add(event.transactionId()))throw invalid("migration-prepare-scope-head-image-order");
            nextMigrations.put(plan.operationId(),new Migration(plan,null,null));
        } else if(event.kind()==FoodTransactionWal.Kind.MIGRATION_DEST_SAVED) {
            var saved=FoodResidentMigrationSaved.decode(event.payloadBytes());var previous=migrationHistory.get(event.transactionId());
            if(previous==null||previous.stage()==MigrationStage.SEALED)throw invalid("migration-destination-missing-prepare");
            var plan=previous.plan();
            if(!saved.operationId().equals(plan.operationId())||!saved.planHash().equals(plan.headHash())
                    ||!saved.parentHash().equals(previous.saved()==null?FoodEndpointReceipt.ZERO_HASH:previous.saved().headHash())
                    ||saved.requiredWalSequence()!=frame.sequence()||!saved.destination().route().equals(plan.to())
                    ||!saved.absence().route().equals(plan.from())||!saved.absence().excludedUuids().equals(Set.of(plan.rootUuid())))
                throw invalid("migration-destination-plan-manifest-order");
            var history=new ArrayList<>(previous.savedHistory());history.add(saved);
            nextMigrations.put(plan.operationId(),new Migration(plan,saved,null,history));
        } else if(event.kind()==FoodTransactionWal.Kind.MIGRATION_SEALED) {
            var sealed=FoodResidentMigrationSeal.decode(event.payloadBytes(),lookup);var previous=migrationHistory.get(event.transactionId());
            if(previous==null||previous.stage()!=MigrationStage.DEST_SAVED)throw invalid("migration-seal-missing-destination");
            var plan=previous.plan();var saved=previous.saved();var head=sealed.currentRoute();
            if(!sealed.operationId().equals(plan.operationId())||!sealed.savedHash().equals(saved.headHash())
                    ||sealed.requiredWalSequence()!=frame.sequence()||!sealed.destination().route().equals(plan.to())
                    ||!sealed.absence().route().equals(saved.absence().route())||!sealed.absence().snapshotDigest().equals(saved.absence().snapshotDigest())
                    ||!sealed.fence().route().equals(plan.from())||!Objects.equals(head.birth(),plan.birth())
                    ||!Objects.equals(head.legacyOrigin(),plan.legacyOrigin())||!head.receipt().equals(plan.receipt())
                    ||!head.rootUuid().equals(plan.rootUuid())||!head.route().equals(plan.to())||head.epoch()!=plan.epoch()
                    ||!Arrays.equals(head.image().bytes(),plan.image().bytes())
                    ||!Arrays.equals(routeHeads.get(plan.rootUuid()).encode(),plan.source().encode()))throw invalid("migration-seal-exact-proof-head-order");
            nextMigrations.put(plan.operationId(),new Migration(plan,saved,sealed,previous.savedHistory()));nextRoutes.put(plan.rootUuid(),head);
        } else if(event.kind()==FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED) {
            var plan=FoodResidentMarkerRetirementPlan.decode(event.payloadBytes(),lookup);var marker=plan.marker();UUID id=plan.routeHead().rootUuid();
            var original=migrationHistory.get(marker.operationId());var current=routeHeads.get(id);var endpoint=endpoints.get(id);var born=births.get(id);
            var match=validateSnapshot(plan.receipt(),plan.currentImage());
            if(original==null||original.stage()!=MigrationStage.SEALED||!original.plan().marker().equals(marker)
                    ||current==null||!Arrays.equals(current.encode(),plan.routeHead().encode())
                    ||!Arrays.equals(original.seal().currentRoute().encode(),plan.routeHead().encode())
                    ||!residentRouteIdentity(current,plan.birth(),plan.legacyOrigin())
                    ||endpoint==null||endpoint.activeTransaction()!=null||!endpoint.receipt().equals(plan.receipt())
                    ||!journalId.equals(plan.receipt().journalId())||match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN
                    ||migrationActive(id)||markerRetirementActive(id)||cleanupPlans.containsKey(id)||retirements.containsKey(marker.operationId())
                    ||retirements.size()>=FoodTransactionWal.MAX_RECORDS||plan.requiredWalSequence()!=frame.sequence()
                    ||!plan.operationId().equals(event.transactionId())||transactions.containsKey(event.transactionId())||!nextOperations.add(event.transactionId()))
                throw invalid("marker-retirement-prepare-scope-head-image-order");
            nextRetirements.put(marker.operationId(),new Retirement(plan,null));
        } else if(event.kind()==FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED) {
            var seal=FoodResidentMarkerRetirementSeal.decode(event.payloadBytes());
            var previous=retirements.values().stream().filter(r->r.plan().operationId().equals(event.transactionId())).findFirst().orElse(null);
            if(previous==null||!previous.active())throw invalid("marker-retirement-seal-missing-intent");
            var plan=previous.plan();var current=routeHeads.get(plan.routeHead().rootUuid());var endpoint=endpoints.get(plan.routeHead().rootUuid());
            if(!seal.operationId().equals(plan.operationId())||!seal.planHash().equals(plan.headHash())
                    ||seal.requiredWalSequence()!=frame.sequence()||seal.requiredWalSequence()<=plan.requiredWalSequence()
                    ||!seal.positive().route().equals(plan.routeHead().route())||!seal.fence().route().equals(plan.routeHead().route())
                    ||current==null||!Arrays.equals(current.encode(),plan.routeHead().encode())
                    ||endpoint==null||endpoint.activeTransaction()!=null||!endpoint.receipt().equals(plan.receipt()))
                throw invalid("marker-retirement-seal-exact-plan-proof-order");
            nextRetirements.put(plan.marker().operationId(),new Retirement(plan,seal));
        } else if(event.kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED) {
            var plan=FoodResidentDeathPlan.decode(event.payloadBytes(),lookup);UUID id=plan.rootUuid();
            if(childPickupTargetLocked(id)||childReproofTargetLocked(id))throw invalid("resident-death-child-pickup-context-required");
            var endpoint=endpoints.get(id);var bound=routeHeads.get(id);var parent=transactions.get(plan.parentTransactionId());var context=plan.activeParent();
            var sealedParent=context==null?FoodSettledResidentDeathAuthority.resolve(this,plan.before(),plan.currentImage()):Optional.<FoodSettledResidentDeathAuthority.Authority>empty();
            if(deaths.containsKey(id)||deaths.size()>=MAX_ENDPOINTS||endpoint==null||(context==null?sealedParent.isEmpty():parent==null)
                    ||migrationActive(id)||markerRetirementActive(id)||cleanupPlans.containsKey(id)
                    ||migration(id)!=null&&!markerRetired(migration(id).plan().marker())
                    ||!journalId.equals(plan.before().journalId())||plan.requiredWalSequence()!=frame.sequence()
                    ||!event.transactionId().equals(plan.operationId())||!Objects.equals(event.parentId(),plan.parentTransactionId())
                    ||transactions.containsKey(plan.operationId())||!nextOperations.add(plan.operationId()))throw invalid("resident-death-scope-order");
            if(context==null){
                if(endpoint.activeTransaction()!=null||!endpoint.receipt().equals(plan.before())||bound==null||plan.routeHead()==null||!Arrays.equals(bound.encode(),plan.routeHead().encode())||!residentRouteIdentity(bound,bound.birth(),bound.legacyOrigin()))throw invalid("resident-death-exact-free-route-parent-order");
            }else{
                if(!Arrays.equals(parent.record().encode(),context.parent().encode())||parent.stage()!=context.parentStage()
                        ||!Objects.equals(parent.committed(),context.committed())||!(Objects.equals(endpoint.activeTransaction(),parent.record().transactionId())||parent.stage()==Stage.SEALED&&endpoint.activeTransaction()==null)
                        ||!Set.of(Stage.PREPARED,Stage.COMMITTED,Stage.APPLIED,Stage.SEALED).contains(parent.stage()))throw invalid("resident-death-active-parent-order");
                var source=endpoints.get(context.parent().sourceBefore().identity().endpointId());
                if(source==null||!(Objects.equals(source.activeTransaction(),context.parent().transactionId())||parent.stage()==Stage.SEALED&&source.activeTransaction()==null))throw invalid("resident-death-active-source");
                if(bound!=null){if(plan.routeHead()==null||!Arrays.equals(bound.encode(),plan.routeHead().encode())||!residentRouteIdentity(bound,bound.birth(),bound.legacyOrigin()))throw invalid("resident-death-bound-provenance");}
                else {var provenance=context.routeProvenance();var born=births.get(id);if(plan.routeHead()!=null||provenance==null||born==null||!born.birth().equals(provenance.birth())||provenance.legacyOrigin()!=null||!FoodActiveResidentDeathContext.matches(provenance.receipt(),provenance.image(),context.parent().targetBefore(),context.parent().targetBeforeImage())&&!(context.committed()!=null&&FoodActiveResidentDeathContext.matches(provenance.receipt(),provenance.image(),context.committed().target(),context.parent().targetAfterImage())))throw invalid("resident-death-unbound-provenance");}
                var sourceBorn=births.get(context.parent().sourceBefore().identity().endpointId());
                if(!Objects.equals(sourceBorn==null?null:sourceBorn.birth(),context.sourceBirth()))throw invalid("resident-death-source-birth");
                nextTransactions.put(context.parent().transactionId(),new Transaction(parent.record(),Stage.TERMINATING,parent.committed(),parent.sealedSequence()));
                nextEndpoints.put(context.sourceFinalReceipt().identity().endpointId(),new Endpoint(context.sourceFinalReceipt(),context.sourceFinalImage(),context.parent().transactionId(),false));
                remember(nextHeads,context.sourceFinalReceipt(),context.sourceFinalImage(),false);
            }
            nextDeaths.put(id,new Death(plan,List.of(),null));
            nextEndpoints.put(id,new Endpoint(plan.destroyed(),plan.currentImage(),null,true));
            nextHeads.put(plan.destroyed().headHash(),new KnownHead(plan.destroyed(),plan.currentImage(),true));
        } else if(event.kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE) {
            var absence=FoodResidentDeathAbsence.decode(event.payloadBytes());
            var entry=deaths.entrySet().stream().filter(e->e.getValue().plan().operationId().equals(absence.operationId())).findFirst().orElseThrow(()->invalid("resident-death-absence-no-intent"));
            var death=entry.getValue();var plan=death.plan();var previous=death.latestAbsence();
            if(!event.transactionId().equals(plan.operationId())||!Objects.equals(event.parentId(),plan.parentTransactionId())
                    ||!absence.planHash().equals(plan.headHash())||absence.requiredWalSequence()!=frame.sequence()
                    ||!absence.manifest().route().equals(plan.route())
                    ||!absence.manifest().excludedUuids().equals(Set.of(entry.getKey()))
                    ||!absence.parentHash().equals(previous==null?plan.headHash():previous.headHash())
                    ||previous!=null&&previous.requiredWalSequence()>ownerOpenSequence
                        &&absence.manifest().captureSequence()<=previous.manifest().captureSequence())
                throw invalid("resident-death-absence-direct-manifest-order");
            var history=new ArrayList<>(death.absences());history.add(absence);
            nextDeaths.put(entry.getKey(),new Death(plan,history,death.seal(),death.sources()));
        } else if(event.kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED) {
            var saved=FoodActiveResidentDeathSourceSaved.decode(event.payloadBytes(),lookup);
            var entry=deaths.entrySet().stream().filter(e->e.getValue().plan().operationId().equals(saved.operationId())).findFirst().orElseThrow(()->invalid("resident-death-source-no-intent"));
            var death=entry.getValue();var plan=death.plan();var context=plan.activeParent();var previous=death.latestSourceSaved();
            if(context==null||!event.transactionId().equals(plan.operationId())||!Objects.equals(event.parentId(),plan.parentTransactionId())||!saved.planHash().equals(plan.headHash())||saved.requiredWalSequence()!=frame.sequence()||!saved.positive().route().equals(context.sourceRoute())||!saved.parentHash().equals(previous==null?plan.headHash():previous.headHash())||previous!=null&&previous.requiredWalSequence()>ownerOpenSequence&&saved.captureSequence()<=previous.captureSequence())throw invalid("resident-death-source-direct-order");
            if(death.seal()==null){if(!saved.sourceReceipt().equals(context.sourceFinalReceipt())||!Arrays.equals(saved.currentImage().bytes(),context.sourceFinalImage().bytes()))throw invalid("resident-death-source-settlement-image");}
            else {var actual=endpoints.get(context.sourceFinalReceipt().identity().endpointId());if(actual==null||actual.activeTransaction()!=null||!actual.receipt().equals(saved.sourceReceipt())||!actual.historical()&&!Arrays.equals(actual.image().bytes(),saved.currentImage().bytes()))throw invalid("resident-death-source-current-history");}
            var projection=FoodEndpointSnapshot.capture(saved.positive().route().dimension(),"chunk",saved.positive().route().chunkX(),saved.positive().route().chunkZ(),saved.nativeChunk(),false);
            var bornNodes=projection.births().stream().filter(e->e.birth().identity().endpointId().equals(context.sourceFinalReceipt().identity().endpointId())).toList();
            if(context.sourceBirth()==null?!bornNodes.isEmpty():bornNodes.size()!=1||!bornNodes.getFirst().birth().equals(context.sourceBirth())||!Arrays.equals(bornNodes.getFirst().image().bytes(),saved.currentImage().bytes()))throw invalid("resident-death-source-native-birth");
            var history=new ArrayList<>(death.sources());history.add(saved);nextDeaths.put(entry.getKey(),new Death(plan,death.absences(),death.seal(),history));
        } else if(event.kind()==FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED) {
            var seal=FoodResidentDeathSeal.decode(event.payloadBytes());
            var entry=deaths.entrySet().stream().filter(e->e.getValue().plan().operationId().equals(seal.operationId())).findFirst().orElseThrow(()->invalid("resident-death-seal-no-intent"));
            var death=entry.getValue();var plan=death.plan();var absence=death.latestAbsence();
            if(death.seal()!=null||absence==null||!event.transactionId().equals(plan.operationId())
                    ||!Objects.equals(event.parentId(),plan.parentTransactionId())
                    ||!seal.planHash().equals(plan.headHash())||!seal.absenceHash().equals(absence.headHash())
                    ||seal.requiredWalSequence()!=frame.sequence()||!seal.negative().route().equals(plan.route())
                    ||!seal.negative().snapshotDigest().equals(absence.manifest().snapshotDigest())
                    ||seal.gateCaptureCut()<absence.manifest().captureSequence()
                    ||!seal.fence().route().equals(plan.route()))
                throw invalid("resident-death-seal-exact-negative-fence-order");
            if(plan.activeParent()!=null){var saved=death.latestSourceSaved();if(saved==null||!saved.headHash().equals(seal.sourceSavedHash())||!saved.positive().ownerSession().equals(seal.negative().ownerSession())||saved.requiredWalSequence()<=ownerOpenSequence||absence.requiredWalSequence()<=ownerOpenSequence||!saved.fence().session().equals(seal.fence().session()))throw invalid("resident-death-source-current-proof-required");var context=plan.activeParent();var parent=transactions.get(context.parent().transactionId());if(parent==null||parent.stage()!=Stage.TERMINATING)throw invalid("resident-death-parent-not-terminating");nextTransactions.put(context.parent().transactionId(),new Transaction(parent.record(),Stage.TERMINATED,parent.committed(),parent.sealedSequence()));nextEndpoints.put(context.sourceFinalReceipt().identity().endpointId(),new Endpoint(context.sourceFinalReceipt(),context.sourceFinalImage(),null,true));remember(nextHeads,context.sourceFinalReceipt(),context.sourceFinalImage(),true);}
            else if(seal.sourceSavedHash()!=null)throw invalid("resident-death-unexpected-source-proof");
            nextDeaths.put(entry.getKey(),new Death(plan,death.absences(),seal,death.sources()));
        } else if(event.kind().name().equals("ANCHOR")) {
            var anchor=FoodEndpointAnchorRecord.decode(event.payloadBytes(),lookup);var receipt=anchor.receipt();
            UUID id=receipt.identity().endpointId();var previous=endpoints.get(id);
            if(childReproofTargetLocked(id))throw invalid("anchor-child-reproof-pending");
            if(deaths.containsKey(id)||scatterChildren.containsKey(id)||scatterActive(id)||previous!=null&&previous.receipt().phase()==FoodEndpointReceipt.Phase.SCATTERED)throw invalid("anchor-destroyed-resident-or-scatter");
            if(markerRetirementActive(id))throw invalid("anchor-active-marker-retirement");
            if(migrationActive(id))throw invalid("anchor-active-migration");
            validateAnchorBirth(anchor);
            if(!receipt.journalId().equals(journalId) || receipt.requiredWalSequence()!=frame.sequence()
                    || !event.transactionId().equals(receipt.operationId()) || transactions.containsKey(receipt.operationId())
                    || !nextOperations.add(receipt.operationId()))throw invalid("anchor-scope");
            if(receipt.phase()==FoodEndpointReceipt.Phase.ANCHOR) {
                long identityCount=birthHistory.size()+endpoints.keySet().stream().filter(e->!births.containsKey(e)).count();
                if(previous!=null || !births.containsKey(id) && identityCount>=MAX_ENDPOINTS)throw invalid("anchor-duplicate-or-capacity");
            } else if(previous==null || previous.activeTransaction()!=null || !previous.historical()
                    || !receipt.isSuccessorOf(previous.receipt()))throw invalid("baseline-predecessor");
            nextEndpoints.put(id,new Endpoint(receipt,anchor.image(),null,false));
            remember(nextHeads,receipt,anchor.image(),false);
        } else if(event.kind()==FoodTransactionWal.Kind.ANCHOR_RETIRED) {
            // The owner must first obtain actual native save proof. Replay validates only
            // this immutable retirement claim; it neither moves inventory nor unlocks it.
            var anchor=FoodEndpointAnchorRecord.decode(event.payloadBytes(),lookup);
            validateAnchorBirth(anchor);
            var receipt=anchor.receipt();var previous=endpoints.get(receipt.identity().endpointId());
            if(scatterActive(receipt.identity().endpointId())||scatterChildren.containsKey(receipt.identity().endpointId()))throw invalid("anchor-retirement-scatter-active");
            if(markerRetirementActive(receipt.identity().endpointId()))throw invalid("anchor-retirement-active-marker-retirement");
            if(previous==null || previous.activeTransaction()!=null || previous.historical()
                    || !previous.receipt().equals(receipt)
                    || !Arrays.equals(previous.image().bytes(),anchor.image().bytes())
                    || transactions.containsKey(event.transactionId()) || !nextOperations.add(event.transactionId()))
                throw invalid("anchor-retirement-scope-head-image-or-operation");
            nextEndpoints.put(receipt.identity().endpointId(),new Endpoint(receipt,previous.image(),null,true));
            remember(nextHeads,receipt,previous.image(),true);
        } else if(event.kind()==FoodTransactionWal.Kind.PREPARE) {
            var record=FoodPickupRecord.decode(event.payloadBytes(),lookup);
            if(scatterActive(record.sourceBefore().identity().endpointId())||scatterActive(record.targetBefore().identity().endpointId())||scatterChildren.containsKey(record.sourceBefore().identity().endpointId())||scatterChildren.containsKey(record.targetBefore().identity().endpointId()))throw invalid("prepare-scatter-active-or-child");
            if(deaths.containsKey(record.sourceBefore().identity().endpointId())||deaths.containsKey(record.targetBefore().identity().endpointId()))
                throw invalid("prepare-destroyed-resident");
            if(markerRetirementActive(record.sourceBefore().identity().endpointId())||markerRetirementActive(record.targetBefore().identity().endpointId()))
                throw invalid("prepare-active-marker-retirement");
            if(!record.journalId().equals(journalId) || !event.transactionId().equals(record.transactionId())
                    || transactions.containsKey(record.transactionId()) || operations.contains(record.transactionId())
                    || transactions.containsKey(record.operationId()) || !nextOperations.add(record.operationId())
                    ||migrationActive(record.sourceBefore().identity().endpointId())||migrationActive(record.targetBefore().identity().endpointId())
                    || activeCount()>=MAX_ACTIVE_TRANSACTIONS)throw invalid("prepare-scope-or-duplicate");
            prepareEndpoint(record.sourceBefore(),record.sourceBeforeImage(),record.transactionId(),nextEndpoints);
            prepareEndpoint(record.targetBefore(),record.targetBeforeImage(),record.transactionId(),nextEndpoints);
            nextTransactions.put(record.transactionId(),new Transaction(record,Stage.PREPARED,null));
        } else {
            var previous=transactions.get(event.transactionId());if(previous==null)throw invalid("missing-prepare");
            var marker=Transition.decode(event.payloadBytes());var record=previous.record();
            if(!marker.operationId().equals(record.operationId()) || marker.controllerGeneration()!=record.controllerGeneration())
                throw invalid("transition-operation-or-generation");
            Stage stage;
            switch(event.kind()) {
                case COMMIT -> {
                    if(previous.stage()!=Stage.PREPARED || !marker.equals(Transition.applied(record,frame.sequence())))throw invalid("commit-order-or-receipts");
                    stage=Stage.COMMITTED;
                    remember(nextHeads,marker.source(),record.sourceAfterImage(),false);
                    remember(nextHeads,marker.target(),record.targetAfterImage(),false);
                }
                case APPLIED -> {
                    if(previous.stage()!=Stage.COMMITTED || !marker.equals(previous.committed()))throw invalid("applied-order-or-receipts");
                    stage=Stage.APPLIED;
                    replace(record.sourceBefore(),marker.source(),record.sourceAfterImage(),record.transactionId(),false,nextEndpoints);
                    replace(record.targetBefore(),marker.target(),record.targetAfterImage(),record.transactionId(),false,nextEndpoints);
                }
                case SEALED -> {
                    if(previous.stage()!=Stage.APPLIED || !marker.equals(previous.committed()))throw invalid("sealed-order-or-receipts");
                    stage=Stage.SEALED;
                    replace(marker.source(),marker.source(),record.sourceAfterImage(),record.transactionId(),true,nextEndpoints);
                    replace(marker.target(),marker.target(),record.targetAfterImage(),record.transactionId(),true,nextEndpoints);
                    remember(nextHeads,marker.source(),record.sourceAfterImage(),true);
                    remember(nextHeads,marker.target(),record.targetAfterImage(),true);
                }
                case ABORT -> {
                    if(previous.stage()!=Stage.PREPARED || !marker.equals(Transition.abort(record)))throw invalid("abort-after-commit-or-receipts");
                    stage=Stage.ABORTED;
                    replace(record.sourceBefore(),record.sourceBefore(),record.sourceBeforeImage(),record.transactionId(),true,nextEndpoints);
                    replace(record.targetBefore(),record.targetBefore(),record.targetBeforeImage(),record.transactionId(),true,nextEndpoints);
                    remember(nextHeads,record.sourceBefore(),record.sourceBeforeImage(),true);
                    remember(nextHeads,record.targetBefore(),record.targetBeforeImage(),true);
                }
                default -> throw invalid("unsupported-terminal-kind");
            }
            nextTransactions.put(record.transactionId(),new Transaction(record,stage,
                    stage==Stage.COMMITTED?marker:previous.committed(),stage==Stage.SEALED?frame.sequence():previous.sealedSequence()));
        }
        return new FoodTransactionJournalIndex(journalId,frame.sequence(),frame.hash(),nextEndpoints,nextTransactions,nextOperations,nextHeads,
                nextBirths,nextHistoricalBirths,nextAbandonedBirths,nextCleanupPlans,nextBirthHistory,nextAbandonmentHistory,nextCleanupHistory,nextReleases,nextBirthRequired,nextRoutes,nextOwnerOpenSequence,nextMigrations,nextRetirements,nextDeaths,nextDrafts,nextScatters,nextChildren,nextChildPickups,nextChildReproofs);
    }
    /** Strict compact pickup replay. The native owner must establish the actual
     * capture facts before these records; no replay path mutates world inventory. */
    private void reduceChildPickup(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup,
            Map<UUID,Endpoint> nextEndpoints,Set<UUID> nextOperations,Map<String,KnownHead> nextHeads,Map<UUID,ChildPickup> nextPickups){
        var event=frame.event();UUID tx=event.transactionId();
        if(event.kind()==FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED){
            var p=FoodScatterChildPickupPlan.decode(event.payloadBytes(),lookup);var ref=scatterChild(p.sourceUuid());var child=scatterChildPlan(p.sourceUuid());
            var scatter=ref==null?null:scatters.get(ref.operationId());var target=endpoints.get(p.targetUuid());var born=births.get(p.targetUuid());var route=routeHeads.get(p.targetUuid());
            if(!tx.equals(p.transactionId())||!Objects.equals(event.parentId(),p.originalOrigin().scatterOperation())||!journalId.equals(p.journalId())||p.requiredWalSequence()!=frame.sequence()
                    ||child==null||scatter==null||scatter.seal()==null||scatterChildCancelled(p.sourceUuid())||!childSourceAvailable(p.sourceUuid())
                    ||!child.finalOrigin().equals(p.originalOrigin())||!child.finalReceipt().equals(p.sourceBefore())||!FoodSourceScatterPlan.same(child.image(),p.sourceBeforeImage())
                    ||Double.compare(child.x(),p.sourceX())!=0||Double.compare(child.y(),p.sourceY())!=0||Double.compare(child.z(),p.sourceZ())!=0
                    ||target==null||target.historical()||target.activeTransaction()!=null||!target.receipt().equals(p.targetBefore())||!FoodSourceScatterPlan.same(target.image(),p.targetBeforeImage())
                    ||born==null||!born.birth().equals(p.targetBirth())||birthAbandoned(p.targetBirth())||birthReleased(p.targetBirth())
                    ||route==null||!route.rootUuid().equals(p.targetUuid())||!Objects.equals(route.birth(),p.targetBirth())||!route.route().equals(p.targetRoute())
                    ||deaths.containsKey(p.targetUuid())||migrationActive(p.targetUuid())||markerRetirementActive(p.targetUuid())||cleanupPlans.containsKey(p.targetUuid())
                    ||childPickupTargetLocked(p.targetUuid())||childReproofTargetLocked(p.targetUuid())||transactions.containsKey(tx)||transactions.containsKey(p.operationId())||childPickups.containsKey(tx)
                    ||operations.contains(tx)||operations.contains(p.operationId())||childPickups.size()>=MAX_SCATTER_CHILDREN
                    ||activeCount()>=MAX_ACTIVE_TRANSACTIONS)throw invalid("child-pickup-prepare-scope-head-lock-or-capacity");
            requirePickupProof(p,p.sourceBaseline().proof(),p.sourceBaseline().fence(),p.sourceBefore().requiredWalSequence());
            requirePickupProof(p,p.targetBaseline().proof(),p.targetBaseline().fence(),p.targetBefore().requiredWalSequence());
            nextOperations.add(tx);nextOperations.add(p.operationId());nextEndpoints.put(p.targetUuid(),new Endpoint(target.receipt(),target.image(),tx,false));
            nextPickups.put(tx,new ChildPickup(p,null,List.of(),null,List.of(),List.of(),null,p.headHash()));return;
        }
        var old=childPickups.get(tx);if(old==null||old.seal()!=null||old.death()!=null)throw invalid("child-pickup-missing-prepare-or-already-terminal");
        var p=old.plan();var payload=switch(event.kind()){
            case CHILD_PICKUP_COMMITTED->FoodScatterChildPickupRecords.Committed.decode(event.payloadBytes());
            case CHILD_PICKUP_CAPTURE->FoodScatterChildPickupRecords.Capture.decode(event.payloadBytes());
            case CHILD_PICKUP_TARGET_SAVED->FoodScatterChildPickupRecords.TargetSaved.decode(event.payloadBytes());
            case CHILD_PICKUP_SOURCE_INTENT->FoodScatterChildPickupRecords.SourceIntent.decode(event.payloadBytes());
            case CHILD_PICKUP_SOURCE_ABSENCE->FoodScatterChildPickupRecords.SourceAbsence.decode(event.payloadBytes());
            case CHILD_PICKUP_SEALED->FoodScatterChildPickupRecords.Sealed.decode(event.payloadBytes());
            default->throw invalid("child-pickup-kind");
        };
        var current=endpoints.get(p.targetUuid());
        if(!Objects.equals(event.parentId(),p.originalOrigin().scatterOperation())||!payload.transactionId().equals(tx)||!payload.operationId().equals(p.operationId())
                ||!payload.planHash().equals(p.headHash())||!payload.parentHash().equals(old.latestHash())||payload.requiredWalSequence()!=frame.sequence()
                ||current==null||!tx.equals(current.activeTransaction())||!current.receipt().equals(p.targetBefore()))throw invalid("child-pickup-lineage-or-target-lock");
        var commit=old.committed();var targets=new ArrayList<>(old.targetSaves());var intent=old.sourceIntent();var absences=new ArrayList<>(old.absences());var captures=new ArrayList<>(old.captures());var seal=old.seal();
        if(payload instanceof FoodScatterChildPickupRecords.Committed c){
            if(commit!=null||!c.sourceAfter().equals(p.sourceAfter(frame.sequence()))||!c.targetAfter().equals(p.targetAfter(frame.sequence())))throw invalid("child-pickup-commit-repeat-or-after-receipts");
            commit=c;remember(nextHeads,c.targetAfter(),p.targetAfterImage(),false);
        }else if(payload instanceof FoodScatterChildPickupRecords.Capture c){
            var key=c.capture();boolean target=c.captureRole()==FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER;
            if(commit==null||!key.route().equals(target?p.targetRoute():p.sourceRoute())
                    ||key.forcedJournalSequence()<ownerOpenSequence||key.forcedJournalSequence()>sequence
                    ||key.forcedJournalSequence()<(target?commit.requiredWalSequence():intent==null?Long.MAX_VALUE:intent.requiredWalSequence())
                    ||(target||p.sourceRoute().equals(p.targetRoute()))&&key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                    ||!c.authorityHash().equals(target?commit.headHash():intent==null?"":intent.headHash())
                    ||!c.manifestHash().equals(target?FoodScatterChildPickupRecords.targetManifest(p,commit,key):FoodScatterChildPickupRecords.absenceManifest(p,intent,key)))throw invalid("child-pickup-capture-authority-or-manifest");
            if(p.requiredWalSequence()>ownerOpenSequence&&(!key.admissionSession().equals(p.sourceBaseline().proof().capture().admissionSession())||!key.workerGeneration().equals(p.sourceBaseline().proof().capture().workerGeneration())))throw invalid("child-pickup-capture-baseline-session");
            for(var peer:old.captures())if(peer.requiredWalSequence()>ownerOpenSequence&&(!peer.capture().admissionSession().equals(key.admissionSession())||!peer.capture().workerGeneration().equals(key.workerGeneration())))throw invalid("child-pickup-capture-current-session");
            var previous=old.latestCapture(c.captureRole());if(previous!=null&&previous.requiredWalSequence()>ownerOpenSequence&&key.captureSequence()<=previous.capture().captureSequence())throw invalid("child-pickup-capture-nonadvancing");
            captures.add(c);
        }else if(payload instanceof FoodScatterChildPickupRecords.TargetSaved t){
            if(commit==null||!t.commitHash().equals(commit.headHash())||!t.proof().route().equals(p.targetRoute())||!t.manifestHash().equals(FoodScatterChildPickupRecords.targetManifest(p,commit,t.proof().capture())))throw invalid("child-pickup-target-saved-commit-or-manifest");
            requirePickupProof(p,t.proof(),t.fence(),commit.requiredWalSequence());requirePickupAdvance(old.latestTargetSaved()==null?null:old.latestTargetSaved().proof(),old.latestTargetSaved()==null?0:old.latestTargetSaved().requiredWalSequence(),t.proof());
            requirePickupCapture(old,FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER,t.proof().capture(),t.manifestHash());
            requirePickupCurrentSession(old,t.proof());targets.add(t);
        }else if(payload instanceof FoodScatterChildPickupRecords.SourceIntent i){
            var target=old.latestTargetSaved();if(commit==null||intent!=null||target==null||target.requiredWalSequence()<=ownerOpenSequence||!i.targetSavedHash().equals(target.headHash())||!i.sourceAfter().equals(commit.sourceAfter()))throw invalid("child-pickup-source-intent-before-current-target-save-or-repeat");
            intent=i;
        }else if(payload instanceof FoodScatterChildPickupRecords.SourceAbsence a){
            var target=old.latestTargetSaved();if(intent==null||target==null||target.requiredWalSequence()<=ownerOpenSequence||!a.intentHash().equals(intent.headHash())||!a.proof().route().equals(p.sourceRoute())||!a.manifestHash().equals(FoodScatterChildPickupRecords.absenceManifest(p,intent,a.proof().capture())))throw invalid("child-pickup-absence-intent-target-or-manifest");
            requirePickupProof(p,a.proof(),a.fence(),intent.requiredWalSequence());requirePickupAdvance(old.latestAbsence()==null?null:old.latestAbsence().proof(),old.latestAbsence()==null?0:old.latestAbsence().requiredWalSequence(),a.proof());requirePickupCurrentSession(old,a.proof());absences.add(a);
            requirePickupCapture(old,FoodScatterChildPickupRecords.CaptureRole.SOURCE_ABSENCE,a.proof().capture(),a.manifestHash());
        }else{var s=(FoodScatterChildPickupRecords.Sealed)payload;var target=old.latestTargetSaved();var absent=old.latestAbsence();
            if(commit==null||intent==null||target==null||absent==null||target.requiredWalSequence()<=ownerOpenSequence||absent.requiredWalSequence()<=ownerOpenSequence
                    ||!s.targetSavedHash().equals(target.headHash())||!s.intentHash().equals(intent.headHash())||!s.absenceHash().equals(absent.headHash())
                    ||!s.sourceAfter().equals(commit.sourceAfter())||!s.targetAfter().equals(commit.targetAfter()))throw invalid("child-pickup-seal-current-proof-or-receipts");
            if(p.sourceRoute().equals(p.targetRoute())&&(absent.proof().capture().captureSequence()<target.proof().capture().captureSequence()
                    ||absent.fence().gateCaptureCut()<target.fence().gateCaptureCut()))throw invalid("child-pickup-seal-shared-route-final-cut");
            requirePickupCapture(old,FoodScatterChildPickupRecords.CaptureRole.TARGET_AFTER,target.proof().capture(),target.manifestHash());requirePickupCapture(old,FoodScatterChildPickupRecords.CaptureRole.SOURCE_ABSENCE,absent.proof().capture(),absent.manifestHash());
            seal=s;nextEndpoints.put(p.targetUuid(),new Endpoint(commit.targetAfter(),p.targetAfterImage(),null,true));remember(nextHeads,commit.targetAfter(),p.targetAfterImage(),true);remember(nextHeads,commit.sourceAfter(),p.sourceAfterImage(),true);
        }
        nextPickups.put(tx,new ChildPickup(p,commit,targets,intent,absences,captures,seal,payload.headHash()));
    }
    /** Source financial eligibility only; the actual registered original item,
     * route, native range, actor and full before proof still require validation. */
    public boolean childSourceAvailable(UUID source){if(scatterChildPlan(source)==null||scatterChildCancelled(source))return false;var p=latestChildPickup(source);return p==null||p.deathOutcome()==FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED&&childDeathVerifiedCurrent(p.plan().transactionId());}
    private void reduceChildDeath(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup,
            Map<UUID,Endpoint> nextEndpoints,Set<UUID> nextOperations,Map<String,KnownHead> nextHeads,Map<UUID,ChildPickup> nextPickups){
        var event=frame.event();var parent=childPickup(event.parentId());
        if(parent==null||parent.seal()!=null||parent.plan().transactionId().equals(event.transactionId()))throw invalid("child-death-parent");
        var death=parent.death();
        if(event.kind()==FoodTransactionWal.Kind.CHILD_PICKUP_DEATH_PREPARED){
            var p=FoodActiveChildPickupDeathPlan.decode(event.payloadBytes(),lookup);
            if(death!=null||!parent.active()||!p.operationId().equals(event.transactionId())||!p.transactionId().equals(event.parentId())
                    ||p.requiredWalSequence()!=frame.sequence()||transactions.containsKey(p.operationId())||childPickups.containsKey(p.operationId())||!nextOperations.add(p.operationId()))throw invalid("child-death-prepare-identity-or-order");
            p.context().requireForced(this);
            death=new ChildPickupDeath(p,List.of(),List.of(),List.of(),null,p.headHash());
            nextEndpoints.put(p.targetUuid(),new Endpoint(p.targetDestroyed(),p.targetImage(),p.transactionId(),false));
            remember(nextHeads,p.targetDestroyed(),p.targetImage(),false);
            if(!p.sourceRetained())remember(nextHeads,p.sourceReceipt(),p.sourceImage(),false);
        }else{
            if(death==null)throw invalid("child-death-no-prepare");var p=death.plan();
            var payload=switch(event.kind()){
                case CHILD_PICKUP_DEATH_CAPTURE->FoodActiveChildPickupDeathRecords.Capture.decode(event.payloadBytes());
                case CHILD_PICKUP_DEATH_SOURCE_SAVED->FoodActiveChildPickupDeathRecords.SourceSaved.decode(event.payloadBytes());
                case CHILD_PICKUP_DEATH_TARGET_ABSENT->FoodActiveChildPickupDeathRecords.TargetAbsent.decode(event.payloadBytes());
                case CHILD_PICKUP_DEATH_SEALED->FoodActiveChildPickupDeathRecords.Sealed.decode(event.payloadBytes());
                default->throw invalid("child-death-kind");};
            if(!event.transactionId().equals(p.operationId())||!payload.operationId().equals(p.operationId())||!payload.planHash().equals(p.headHash())
                    ||payload.requiredWalSequence()!=frame.sequence()||!payload.parentHash().equals(death.latestHash()))throw invalid("child-death-record-lineage");
            var endpoint=endpoints.get(p.targetUuid());
            if(endpoint==null||!endpoint.receipt().equals(p.targetDestroyed())||!FoodSourceScatterPlan.same(endpoint.image(),p.targetImage())
                    ||(death.seal()==null?!p.transactionId().equals(endpoint.activeTransaction()):endpoint.activeTransaction()!=null))throw invalid("child-death-target-tombstone");
            var captures=new ArrayList<>(death.captures());var sources=new ArrayList<>(death.sourceSaves());var targets=new ArrayList<>(death.targetAbsences());var seal=death.seal();
            if(payload instanceof FoodActiveChildPickupDeathRecords.Capture c){
                boolean source=c.role()==FoodActiveChildPickupDeathRecords.Role.SOURCE;var key=c.capture();
                var a=source?childDeathSourceAuthority(p.transactionId()):null;
                if(source&&(a==null||!Arrays.equals(a.encode(),c.sourceAuthority().encode())||key.forcedJournalSequence()<childDeathSourceRequiredSequence(p.transactionId()))
                        ||!key.route().equals(source?p.sourceRoute():p.targetRoute())||key.forcedJournalSequence()<Math.max(ownerOpenSequence,p.requiredWalSequence())||key.forcedJournalSequence()>sequence
                        ||source&&a.presenceRequired()&&key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                        ||p.sourceRoute().equals(p.targetRoute())&&source&&a.presenceRequired()&&key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                        ||!c.manifestHash().equals(FoodActiveChildPickupDeathRecords.manifest(p,c.role(),c.sourceAuthority(),key)))throw invalid("child-death-capture-current-authority");
                // A shared route containing a retained source cannot be deleted by
                // the target absence role either.
                if(!source&&p.sourceRoute().equals(p.targetRoute())){var current=childDeathSourceAuthority(p.transactionId());if(current==null)throw invalid("child-death-current-source-owner-pending");if(current.presenceRequired()&&key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid("child-death-shared-live-source-deletion");}
                for(var old:captures)if(old.requiredWalSequence()>ownerOpenSequence&&(!old.capture().admissionSession().equals(key.admissionSession())||old.capture().route().equals(key.route())&&!old.capture().workerGeneration().equals(key.workerGeneration())))throw invalid("child-death-capture-session");
                var old=death.latestCapture(c.role());if(old!=null&&old.requiredWalSequence()>ownerOpenSequence&&key.captureSequence()<=old.capture().captureSequence())throw invalid("child-death-capture-nonadvancing");
                captures.add(c);
            }else if(payload instanceof FoodActiveChildPickupDeathRecords.SourceSaved s){
                var c=death.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE);
                requireChildDeathSaved(p,death,c,s.captureHash(),s.proof(),s.fence(),s.requiredWalSequence());
                var a=childDeathSourceAuthority(p.transactionId());if(a==null||!Arrays.equals(a.encode(),c.sourceAuthority().encode()))throw invalid("child-death-source-saved-stale-head");
                var old=death.latestSourceSaved();requireChildDeathAdvance(old==null?null:old.proof(),old==null?0:old.requiredWalSequence(),s.proof());sources.add(s);
            }else if(payload instanceof FoodActiveChildPickupDeathRecords.TargetAbsent s){
                requireChildDeathSaved(p,death,death.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE),s.captureHash(),s.proof(),s.fence(),s.requiredWalSequence());
                var old=death.latestTargetAbsent();requireChildDeathAdvance(old==null?null:old.proof(),old==null?0:old.requiredWalSequence(),s.proof());targets.add(s);
            }else{var s=(FoodActiveChildPickupDeathRecords.Sealed)payload;
                if(seal!=null||!childDeathProofsCurrent(death)||!s.sourceSavedHash().equals(death.latestSourceSaved().headHash())||!s.targetAbsentHash().equals(death.latestTargetAbsent().headHash())
                        ||s.outcome()!=p.outcome()||!s.sourceReceipt().equals(p.sourceReceipt())||!s.targetDestroyed().equals(p.targetDestroyed()))throw invalid("child-death-seal-proof-or-duplicate");
                seal=s;nextEndpoints.put(p.targetUuid(),new Endpoint(p.targetDestroyed(),p.targetImage(),null,true));remember(nextHeads,p.targetDestroyed(),p.targetImage(),true);
                if(!p.sourceRetained())remember(nextHeads,p.sourceReceipt(),p.sourceImage(),true);
            }
            death=new ChildPickupDeath(p,captures,sources,targets,seal,payload.headHash());
        }
        nextPickups.put(parent.plan().transactionId(),new ChildPickup(parent.plan(),parent.committed(),parent.targetSaves(),parent.sourceIntent(),parent.absences(),parent.captures(),parent.seal(),parent.latestHash(),death));
    }
    private void requireChildDeathSaved(FoodActiveChildPickupDeathPlan p,ChildPickupDeath d,FoodActiveChildPickupDeathRecords.Capture c,String captureHash,
            FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,long savedSequence){
        if(c==null||c.requiredWalSequence()<=ownerOpenSequence||!c.headHash().equals(captureHash)||c.requiredWalSequence()>=savedSequence
                ||!c.capture().equals(proof.capture())||proof.capture().forcedJournalSequence()<Math.max(ownerOpenSequence,p.requiredWalSequence()))throw invalid("child-death-saved-exact-capture");
        fence.requireCoverage(proof.capture());
        for(var source:d.sourceSaves())if(source.requiredWalSequence()>ownerOpenSequence)requireChildDeathSession(source.proof(),proof);
        for(var target:d.targetAbsences())if(target.requiredWalSequence()>ownerOpenSequence)requireChildDeathSession(target.proof(),proof);
    }
    private void requireChildDeathAdvance(FoodScatterSaveEvidence.PositiveCapture old,long oldSequence,FoodScatterSaveEvidence.PositiveCapture proof){if(old!=null&&oldSequence>ownerOpenSequence&&(proof.capture().captureSequence()<=old.capture().captureSequence()||proof.writeEpoch()<=old.writeEpoch()))throw invalid("child-death-save-nonadvancing");}
    private static void requireChildDeathSession(FoodScatterSaveEvidence.PositiveCapture a,FoodScatterSaveEvidence.PositiveCapture b){if(!a.ownerSession().equals(b.ownerSession())||!a.capture().admissionSession().equals(b.capture().admissionSession())||a.route().equals(b.route())&&!a.capture().workerGeneration().equals(b.capture().workerGeneration()))throw invalid("child-death-save-session");}
    private boolean childDeathProofsCurrent(ChildPickupDeath d){
        var endpoint=endpoints.get(d.plan().targetUuid());var born=births.get(d.plan().targetUuid());var route=routeHeads.get(d.plan().targetUuid());
        if(endpoint==null||!endpoint.receipt().equals(d.plan().targetDestroyed())||!FoodSourceScatterPlan.same(endpoint.image(),d.plan().targetImage())
                ||born==null||!born.birth().equals(d.plan().targetBirth())||route==null||!Objects.equals(route.birth(),d.plan().targetBirth())||!route.rootUuid().equals(d.plan().targetUuid())||!route.route().equals(d.plan().targetRoute()))return false;
        var s=d.latestSourceSaved();var t=d.latestTargetAbsent();var sc=d.latestCapture(FoodActiveChildPickupDeathRecords.Role.SOURCE);var tc=d.latestCapture(FoodActiveChildPickupDeathRecords.Role.TARGET_ABSENCE);
        if(s==null||t==null||sc==null||tc==null||s.requiredWalSequence()<=ownerOpenSequence||t.requiredWalSequence()<=ownerOpenSequence||sc.requiredWalSequence()<=ownerOpenSequence||tc.requiredWalSequence()<=ownerOpenSequence
                ||!s.captureHash().equals(sc.headHash())||!t.captureHash().equals(tc.headHash())||!s.proof().capture().equals(sc.capture())||!t.proof().capture().equals(tc.capture()))return false;
        var authority=childDeathSourceAuthority(d.plan().transactionId());if(authority==null||!Arrays.equals(authority.encode(),sc.sourceAuthority().encode()))return false;
        s.fence().requireCoverage(sc.capture());t.fence().requireCoverage(tc.capture());requireChildDeathSession(s.proof(),t.proof());
        if(d.plan().sourceRoute().equals(d.plan().targetRoute())&&(s.fence().gateCaptureCut()!=t.fence().gateCaptureCut()||!s.proof().capture().equals(t.proof().capture())||s.proof().writeEpoch()!=t.proof().writeEpoch()))return false;
        return true;
    }
    private long childDeathSourceRequiredSequence(UUID transaction){var d=childPickupDeath(transaction);var latest=latestChildPickup(d.plan().sourceUuid());if(latest.plan().transactionId().equals(transaction))return d.plan().requiredWalSequence();if(latest.active())throw invalid("child-death-source-owner-pending");return latest.seal()!=null?latest.seal().requiredWalSequence():latest.death().seal().requiredWalSequence();}
    public void requireChildReproofContext(FoodScatterChildReproofRecords.Context c){
        var pickup=childPickup(c.transactionId());if(pickup==null||pickup.seal()==null||c.ownerOpenSequence()!=ownerOpenSequence
                ||!pickup.plan().headHash().equals(c.planHash())||!pickup.seal().headHash().equals(c.pickupSealHash()))throw invalid("child-reproof-original-seal-or-boot");
        UUID id=pickup.plan().targetUuid();var current=endpoints.get(id);var born=births.get(id);var route=routeHeads.get(id);var death=deaths.get(id);
        if(current==null||current.activeTransaction()!=null||childPickupTargetLocked(id)||born==null||route==null
                ||!current.receipt().equals(c.targetReceipt())||!born.birth().equals(c.targetBirth())||!pickup.plan().targetBirth().equals(c.targetBirth())
                ||birthAbandoned(c.targetBirth())||birthReleased(c.targetBirth())||!journalId.equals(c.targetReceipt().journalId())
                ||!route.rootUuid().equals(id)||!Objects.equals(route.birth(),c.targetBirth())||!route.route().equals(c.targetRoute())||!route.headHash().equals(c.targetRouteHeadHash())
                ||migrationActive(id)||markerRetirementActive(id)||cleanupPlans.containsKey(id))throw invalid("child-reproof-current-head-birth-route-or-active");
        if(c.targetMode()==FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE){
            var childDeath=childPickupDeathForTarget(id);
            if(death==null&&childDeath!=null){
                if(childDeath.seal()==null||!childDeathVerifiedCurrent(childDeath.plan().transactionId())||!childDeath.plan().targetDestroyed().equals(c.targetReceipt())
                        ||!childDeath.plan().targetRoute().equals(c.targetRoute())||!childDeath.seal().headHash().equals(c.deathSealHash())
                        ||!FoodSourceScatterPlan.same(childDeath.plan().targetImage(),c.targetImage())
                        ||!receiptDescends(childDeath.plan().context().observedReceipt(),pickup.seal().targetAfter()))throw invalid("child-reproof-child-death-terminal");
            }else if(death==null||death.seal()==null||!death.plan().destroyed().equals(c.targetReceipt())||!death.plan().route().equals(c.targetRoute())
                    ||!death.seal().headHash().equals(c.deathSealHash())||!death.seal().planHash().equals(death.plan().headHash())
                    ||!FoodSourceScatterPlan.same(death.plan().currentImage(),c.targetImage())||!receiptDescends(death.plan().before(),pickup.seal().targetAfter()))throw invalid("child-reproof-death-terminal");
        }else{
            var match=validateSnapshot(c.targetReceipt(),c.targetImage());
            boolean baseline=c.targetReceipt().phase()==FoodEndpointReceipt.Phase.BASELINE;
            if(death!=null||!receiptDescends(c.targetReceipt(),pickup.seal().targetAfter())||match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN
                    ||baseline&&(current.historical()||match!=SnapshotMatch.EXACT_BEFORE||!c.targetReceipt().imageHash().equals(c.targetImage().digest()))
                    ||!baseline&&(!current.historical()||sealedFinancialParent(c.targetReceipt()).isEmpty()))throw invalid("child-reproof-live-current-authority");
        }
    }
    private boolean receiptDescends(FoodEndpointReceipt receipt,FoodEndpointReceipt ancestor){
        var cursor=receipt;for(int i=0;i<4096;i++){if(cursor.equals(ancestor))return true;var parent=knownHeads.get(cursor.parentHash());if(parent==null||!cursor.isSuccessorOf(parent.receipt()))return false;cursor=parent.receipt();}return false;
    }
    private void reduceChildReproof(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup,Map<UUID,ChildReproof> next){
        var event=frame.event();FoodScatterChildReproofRecords.Payload payload=switch(event.kind()){
            case CHILD_REPROOF_CAPTURE->FoodScatterChildReproofRecords.Capture.decode(event.payloadBytes(),lookup);
            case CHILD_REPROOF_SAVED->FoodScatterChildReproofRecords.Saved.decode(event.payloadBytes(),lookup);
            case CHILD_REPROOF_VERIFIED->FoodScatterChildReproofRecords.Verified.decode(event.payloadBytes(),lookup);
            default->throw invalid("child-reproof-kind");};
        var c=payload.context();requireChildReproofContext(c);var pickup=childPickup(c.transactionId());var old=childReproof(c.transactionId());
        if(!event.transactionId().equals(c.transactionId())||!Objects.equals(event.parentId(),pickup.plan().originalOrigin().scatterOperation())
                ||payload.requiredWalSequence()!=frame.sequence()||!payload.parentHash().equals(old==null?pickup.seal().headHash():old.latestHash())
                ||old!=null&&old.verified().stream().anyMatch(v->v.context().ownerOpenSequence()==ownerOpenSequence&&v.context().headHash().equals(c.headHash())))throw invalid("child-reproof-direct-parent-or-duplicate-verified");
        var captures=new ArrayList<FoodScatterChildReproofRecords.Capture>(old==null?List.of():old.captures());var saved=new ArrayList<FoodScatterChildReproofRecords.Saved>(old==null?List.of():old.saved());var verified=new ArrayList<FoodScatterChildReproofRecords.Verified>(old==null?List.of():old.verified());
        if(payload instanceof FoodScatterChildReproofRecords.Capture p){
            var key=p.capture();var route=p.role()==FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE?pickup.plan().sourceRoute():c.targetRoute();
            long authority=Math.max(ownerOpenSequence,Math.max(pickup.seal().requiredWalSequence(),Math.max(c.targetReceipt().requiredWalSequence(),routeHeads.get(pickup.plan().targetUuid()).requiredWalSequence())));
            if(c.targetMode()==FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE)authority=Math.max(authority,deaths.get(pickup.plan().targetUuid()).seal().requiredWalSequence());
            if((old==null||!reproofPending(old))&&activeCount()>=MAX_ACTIVE_TRANSACTIONS)throw invalid("child-reproof-capacity");
            if(!key.route().equals(route)||key.forcedJournalSequence()<authority
                    ||key.forcedJournalSequence()>sequence||!p.manifestHash().equals(FoodScatterChildReproofRecords.manifest(c,p.role(),key))
                    ||c.targetMode()==FoodScatterChildReproofRecords.TargetMode.LIVE_POSITIVE&&(p.role()==FoodScatterChildReproofRecords.Role.TARGET_CURRENT||route.equals(c.targetRoute()))&&key.kind()!=OrderedSaveAdmission.Kind.SNAPSHOT)throw invalid("child-reproof-capture-authority-kind-or-manifest");
            for(var peer:captures)if(peer.context().ownerOpenSequence()==ownerOpenSequence){var before=peer.capture();if(!before.admissionSession().equals(key.admissionSession())||!before.workerGeneration().equals(key.workerGeneration())||peer.role()==p.role()&&before.captureSequence()>=key.captureSequence())throw invalid("child-reproof-capture-session-or-advance");}
            captures.add(p);
        }else if(payload instanceof FoodScatterChildReproofRecords.Saved p){
            var cap=old==null?null:old.latestCapture(p.role());var key=p.proof().capture();
            if(cap==null||!cap.context().headHash().equals(c.headHash())||!cap.headHash().equals(p.captureHash())||!cap.capture().equals(key)||!cap.manifestHash().equals(p.manifestHash())
                    ||cap.requiredWalSequence()<=ownerOpenSequence||key.forcedJournalSequence()>sequence)throw invalid("child-reproof-saved-exact-capture-required");
            p.fence().requireCoverage(key);
            for(var peer:saved)if(peer.context().ownerOpenSequence()==ownerOpenSequence){if(!peer.proof().ownerSession().equals(p.proof().ownerSession())||!peer.proof().capture().admissionSession().equals(key.admissionSession())||!peer.proof().capture().workerGeneration().equals(key.workerGeneration()))throw invalid("child-reproof-saved-session");if(peer.role()==p.role()&&(peer.proof().capture().captureSequence()>=key.captureSequence()||peer.proof().writeEpoch()>=p.proof().writeEpoch()))throw invalid("child-reproof-saved-nonadvancing");}
            saved.add(p);
        }else{var p=(FoodScatterChildReproofRecords.Verified)payload;var source=old==null?null:old.latestSaved(FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE);var target=old==null?null:old.latestSaved(FoodScatterChildReproofRecords.Role.TARGET_CURRENT);
            if(source==null||target==null||source.requiredWalSequence()<=ownerOpenSequence||target.requiredWalSequence()<=ownerOpenSequence
                    ||!source.context().headHash().equals(c.headHash())||!target.context().headHash().equals(c.headHash())
                    ||!source.headHash().equals(p.sourceSavedHash())||!target.headHash().equals(p.targetSavedHash()))throw invalid("child-reproof-verified-both-current-proofs-required");
            for(var role:FoodScatterChildReproofRecords.Role.values()){var cap=old.latestCapture(role);var proof=old.latestSaved(role);if(cap==null||!proof.captureHash().equals(cap.headHash())||!proof.proof().capture().equals(cap.capture()))throw invalid("child-reproof-verified-latest-capture");}
            if(pickup.plan().sourceRoute().equals(c.targetRoute())&&(source.fence().gateCaptureCut()<target.proof().capture().captureSequence()||target.fence().gateCaptureCut()<source.proof().capture().captureSequence()))throw invalid("child-reproof-shared-route-final-fence");
            if(pickup.plan().sourceRoute().equals(c.targetRoute())){
                var a=source.proof();var b=target.proof();int order=Long.compare(a.capture().captureSequence(),b.capture().captureSequence());
                if(order==0&&(!a.capture().equals(b.capture())||a.writeEpoch()!=b.writeEpoch())||order<0&&a.writeEpoch()>b.writeEpoch()||order>0&&a.writeEpoch()<b.writeEpoch())throw invalid("child-reproof-shared-native-write-order");
            }
            verified.add(p);
        }
        next.put(c.transactionId(),new ChildReproof(captures,saved,verified,payload.headHash()));
    }
    private void requirePickupCapture(ChildPickup p,FoodScatterChildPickupRecords.CaptureRole role,FoodScatterSaveEvidence.CaptureKey key,String manifest){var c=p.latestCapture(role);if(c==null||c.requiredWalSequence()<=ownerOpenSequence||!c.capture().equals(key)||!c.manifestHash().equals(manifest))throw invalid("child-pickup-proof-missing-exact-capture-intent");}
    private void requirePickupProof(FoodScatterChildPickupPlan p,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence,long authority){
        var key=proof.capture();fence.requireCoverage(key);
        if(key.forcedJournalSequence()<ownerOpenSequence||key.forcedJournalSequence()<authority||key.forcedJournalSequence()>sequence)throw invalid("child-pickup-old-or-future-proof");
        if(p.requiredWalSequence()>ownerOpenSequence&&(!proof.ownerSession().equals(p.sourceBaseline().proof().ownerSession())||!key.admissionSession().equals(p.sourceBaseline().proof().capture().admissionSession())||!key.workerGeneration().equals(p.sourceBaseline().proof().capture().workerGeneration())))throw invalid("child-pickup-proof-baseline-session");
    }
    private void requirePickupCurrentSession(ChildPickup p,FoodScatterSaveEvidence.PositiveCapture proof){
        var peers=new ArrayList<FoodScatterSaveEvidence.PositiveCapture>();for(var t:p.targetSaves())if(t.requiredWalSequence()>ownerOpenSequence)peers.add(t.proof());for(var a:p.absences())if(a.requiredWalSequence()>ownerOpenSequence)peers.add(a.proof());
        for(var peer:peers)if(!peer.ownerSession().equals(proof.ownerSession())||!peer.capture().admissionSession().equals(proof.capture().admissionSession())||!peer.capture().workerGeneration().equals(proof.capture().workerGeneration()))throw invalid("child-pickup-proof-session");
    }
    private void requirePickupAdvance(FoodScatterSaveEvidence.PositiveCapture old,long oldSequence,FoodScatterSaveEvidence.PositiveCapture fresh){if(old!=null&&oldSequence>ownerOpenSequence&&(fresh.capture().captureSequence()<=old.capture().captureSequence()||fresh.writeEpoch()<=old.writeEpoch()))throw invalid("child-pickup-proof-nonadvancing");}
    private SnapshotMatch childPickupTargetSnapshot(FoodEndpointReceipt receipt,FoodInventoryImage image){
        if(childPickupDeathForTarget(receipt.identity().endpointId())!=null)return SnapshotMatch.CONFLICT;
        for(var p:childPickups.values())if(p.active()&&p.plan().targetUuid().equals(receipt.identity().endpointId())){
            if(p.committed()!=null&&receipt.equals(p.committed().targetAfter())&&FoodSourceScatterPlan.same(image,p.plan().targetAfterImage()))return SnapshotMatch.EXACT_AFTER;
            if(p.latestTargetSaved()==null&&receipt.equals(p.plan().targetBefore())&&FoodSourceScatterPlan.same(image,p.plan().targetBeforeImage()))return SnapshotMatch.EXACT_BEFORE;
            return SnapshotMatch.CONFLICT;
        }return null;
    }
    /** Checks the already-forced route lineage; null birth alone is never authorization. */
    private boolean residentRouteIdentity(FoodEndpointRouteHead head,FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacy){
        if(head==null||!Objects.equals(head.birth(),birth)||!Objects.equals(head.legacyOrigin(),legacy))return false;
        UUID id=head.rootUuid();var registered=births.get(id);
        if(birth!=null)return legacy==null&&registered!=null&&registered.birth().equals(birth)
                &&journalId.equals(birth.journalId())&&!birthAbandoned(birth)&&!birthReleased(birth);
        if(legacy==null||registered!=null||!journalId.equals(legacy.journalId()))return false;
        var original=transactions.get(legacy.receipt().transactionId());
        var known=knownHeads.get(legacy.receipt().headHash());
        return original!=null&&original.stage()==Stage.SEALED&&original.sealedSequence()==legacy.sealedWalSequence()
                &&known!=null&&known.historical()&&known.receipt().equals(legacy.receipt());
    }
    /** Isolated scatter reducer. Ordinary transfer stages/receipts are unchanged. */
    private void reduceScatter(FoodTransactionWal.Frame frame,RegistryWrapper.WrapperLookup lookup,
            Map<UUID,Endpoint> nextEndpoints,Set<UUID> nextOperations,Map<String,KnownHead> nextHeads,
            Map<UUID,ScatterDraft> nextDrafts,Map<UUID,Scatter> nextScatters,Map<UUID,ScatterChild> nextChildren){
        var event=frame.event();UUID op=event.transactionId();
        if(event.kind()==FoodTransactionWal.Kind.SCATTER_PLAN_PART){var part=FoodSourceScatterRecords.Part.decode(event.payloadBytes());
            if(!op.equals(part.operationId())||part.requiredWalSequence()!=frame.sequence()||scatters.containsKey(op))throw invalid("scatter-part-scope");
            var draft=scatterDrafts.get(op);var list=new ArrayList<FoodSourceScatterRecords.Part>();
            if(draft==null){if(part.ordinal()!=1||scatters.size()+scatterDrafts.size()>=MAX_SCATTER_PLANS||transactions.containsKey(op)||!nextOperations.add(op))throw invalid("scatter-part-first-duplicate-or-capacity");}
            else{if(!Objects.equals(draft.parentId(),event.parentId()))throw invalid("scatter-part-parent");list.addAll(draft.parts());var prev=list.getLast();if(part.ordinal()!=prev.ordinal()+1||part.requiredWalSequence()!=prev.requiredWalSequence()+1||part.total()!=prev.total()||part.totalBytes()!=prev.totalBytes()||!part.planHash().equals(prev.planHash()))throw invalid("scatter-part-chain");}
            list.add(part);nextDrafts.put(op,new ScatterDraft(event.parentId(),list));return;
        }
        if(event.kind()==FoodTransactionWal.Kind.SCATTER_PREPARED){var prepared=FoodSourceScatterRecords.Prepared.decode(event.payloadBytes());var draft=scatterDrafts.get(op);
            if(draft==null||scatters.containsKey(op)||!op.equals(prepared.operationId())||prepared.requiredWalSequence()!=frame.sequence()||!Objects.equals(draft.parentId(),event.parentId())||draft.parts().size()!=prepared.partCount()
                    ||draft.parts().getLast().requiredWalSequence()+1!=frame.sequence()||!FoodSourceScatterRecords.partsRoot(draft.parts()).equals(prepared.partsRoot()))throw invalid("scatter-prepared-parts");
            var first=draft.parts().getFirst();if(first.totalBytes()!=prepared.totalBytes()||!first.planHash().equals(prepared.planHash()))throw invalid("scatter-prepared-length-hash");
            byte[] full=new byte[prepared.totalBytes()];int at=0;for(var part:draft.parts()){var bytes=part.partBytes();System.arraycopy(bytes,0,full,at,bytes.length);at+=bytes.length;}
            if(at!=full.length||!FoodResidentMigrationPlan.digest(full).equals(prepared.planHash()))throw invalid("scatter-prepared-digest");
            var plan=FoodSourceScatterPlan.decode(full,lookup);var before=plan.sourceBefore();UUID id=before.identity().endpointId();var endpoint=endpoints.get(id);var birth=births.get(id);
            if(!op.equals(plan.operationId())||plan.requiredWalSequence()!=frame.sequence()||!Objects.equals(event.parentId(),before.transactionId())||!journalId.equals(before.journalId())
                    ||endpoint==null||endpoint.activeTransaction()!=null||!endpoint.historical()||!endpoint.receipt().equals(before)||!FoodSourceScatterPlan.same(endpoint.image(),plan.sourceBeforeImage())
                    // A BIRTH adopted by an ANCHOR has no BIRTH_RETIRED event;
                    // the exact current born identity and saved source head own
                    // this asset. Birth-only retirement is a separate lifecycle.
                    ||birth==null||!birth.birth().equals(plan.sourceBirth())||birthAbandoned(plan.sourceBirth())||birthReleased(plan.sourceBirth())
                    ||cleanupPlans.containsKey(id)||migrationActive(id)||markerRetirementActive(id)||deaths.containsKey(id)||scatterActive(id)
                    ||plan.sourceBaseline().capture().forcedJournalSequence()<ownerOpenSequence||plan.sourceBaseline().capture().forcedJournalSequence()>=first.requiredWalSequence()
                    ||scatters.size()>=MAX_SCATTER_PLANS||scatterChildren.size()+plan.childCount()>MAX_SCATTER_CHILDREN)throw invalid("scatter-prepared-current-source-or-capacity");
            var usedIncarnations=new HashSet<UUID>();birthHistory.values().forEach(b->usedIncarnations.add(b.birth().identity().incarnation()));endpoints.values().forEach(e->usedIncarnations.add(e.receipt().identity().incarnation()));scatterChildren.values().forEach(c->usedIncarnations.add(c.incarnation()));
            for(var child:plan.children()){if(scatterChildren.containsKey(child.childUuid())||endpoints.containsKey(child.childUuid())||births.containsKey(child.childUuid())||deaths.containsKey(child.childUuid())||!usedIncarnations.add(child.incarnation()))throw invalid("scatter-child-existing-identity");nextChildren.put(child.childUuid(),new ScatterChild(op,child.ledgerOrdinal(),child.incarnation()));}
            nextScatters.put(op,new Scatter(plan,prepared,List.of(),null,List.of(),null,prepared.headHash()));nextDrafts.remove(op);
            nextEndpoints.put(id,new Endpoint(before,plan.sourceBeforeImage(),null,false));
            remember(nextHeads,plan.sourceFinalReceipt(),plan.sourceEmptyImage(),false);return;
        }
        var previous=scatters.get(op);if(previous==null)throw invalid("scatter-missing-prepared");var plan=previous.plan();
        if(!Objects.equals(event.parentId(),plan.sourceBefore().transactionId()))throw invalid("scatter-parent-transaction");
        String parent;long required;String planHash;FoodSourceScatterRecords.Payload payload;
        switch(event.kind()){
            case SCATTER_CHILD_SAVED -> payload=FoodSourceScatterRecords.ChildSaved.decode(event.payloadBytes());
            case SCATTER_RECONCILE -> payload=FoodSourceScatterRecords.Reconcile.decode(event.payloadBytes());
            case SCATTER_CAPTURE -> payload=FoodSourceScatterRecords.Capture.decode(event.payloadBytes());
            case SCATTER_SEALED -> payload=FoodSourceScatterRecords.Seal.decode(event.payloadBytes());
            default -> throw invalid("scatter-unsupported-kind");
        }
        required=payload.requiredWalSequence();
        if(payload instanceof FoodSourceScatterRecords.ChildSaved p){parent=p.parentHash();planHash=p.planHash();}
        else if(payload instanceof FoodSourceScatterRecords.Reconcile p){parent=p.parentHash();planHash=p.planHash();}
        else if(payload instanceof FoodSourceScatterRecords.Capture p){parent=p.parentHash();planHash=p.planHash();}
        else {var p=(FoodSourceScatterRecords.Seal)payload;parent=p.parentHash();planHash=p.planHash();}
        if(!payload.operationId().equals(op)||required!=frame.sequence()||!parent.equals(previous.latestHash())||!planHash.equals(plan.headHash()))throw invalid("scatter-record-chain");
        var saved=new ArrayList<>(previous.saved());var captures=new ArrayList<>(previous.captures());var reconcile=previous.reconcile();var seal=previous.seal();
        if(payload instanceof FoodSourceScatterRecords.ChildSaved s){
            requireScatterProof(s.proof());if(s.proof().capture().forcedJournalSequence()<plan.requiredWalSequence()||reconcile!=null&&s.proof().capture().forcedJournalSequence()<reconcile.requiredWalSequence())throw invalid("scatter-proof-before-authority");
            if(!plan.ordinals().containsAll(s.ordinals()))throw invalid("scatter-saved-unknown-ordinal");
            for(int ordinal:s.ordinals()){var child=plan.childByOrdinal(ordinal);if(!child.spawned()||!child.route().equals(s.proof().route()))throw invalid("scatter-saved-child-route-or-spawn");
                var successor=latestChildPickup(child.childUuid());
                if(successor!=null){
                    // A cancelled, fully proven death leaves this very original
                    // FINAL item in the world. Its mother may prove that live
                    // member again, without taking over an active or delivered
                    // successor's source authority.
                    var death=successor.death();
                    var authority=death==null?null:childDeathSourceAuthority(successor.plan().transactionId());
                    if(s.mode()!=FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE||death==null||death.seal()==null
                            ||death.plan().outcome()!=FoodActiveChildPickupDeathContext.Outcome.CANCEL_UNDELIVERED
                            ||!childDeathVerifiedCurrent(successor.plan().transactionId())||authority==null||!authority.presenceRequired()
                            ||!authority.successorTransaction().equals(successor.plan().transactionId())
                            ||!successor.plan().originalOrigin().equals(child.finalOrigin())
                            ||!authority.receipt().equals(child.finalReceipt())||!FoodSourceScatterPlan.same(authority.image(),child.image())
                            ||s.proof().capture().forcedJournalSequence()<Math.max(ownerOpenSequence,death.seal().requiredWalSequence()))
                        throw invalid("scatter-saved-child-successor-owned");
                }
                if(s.mode()==FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE){if(reconcile!=null&&!reconcile.retained().contains(ordinal))throw invalid("scatter-positive-cancelled-child");}
                else if(reconcile==null||!reconcile.cancelledPersistedLoot().contains(ordinal))throw invalid("scatter-negative-noncancelled-child");
                var latest=latestChildSaved(previous,ordinal,s.mode(),ownerOpenSequence);if(latest!=null&&(s.proof().writeEpoch()<=latest.proof().writeEpoch()||s.proof().capture().captureSequence()<=latest.proof().capture().captureSequence()))throw invalid("scatter-saved-nonadvancing");
            }
            if(s.mode()==FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE){var c=captures.stream().filter(v->v.headHash().equals(s.manifestHash())).findFirst().orElseThrow(()->invalid("scatter-cancel-manifest-missing"));if(c.role()!=FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE||c.requiredWalSequence()<=ownerOpenSequence||!c.ordinals().equals(s.ordinals())||!c.capture().equals(s.proof().capture()))throw invalid("scatter-cancel-manifest-mismatch");}
            requireScatterSessions(previous,s.proof(),s.fence());saved.add(s);
        }else if(payload instanceof FoodSourceScatterRecords.Reconcile r){
            if(seal!=null||reconcile!=null)throw invalid("scatter-reconcile-repeat-or-after-seal");r.requirePlan(plan);
            if(!r.readEvidence().routes().stream().anyMatch(v->v.route().equals(plan.sourceRoute())&&v.byteLength()>0))throw invalid("scatter-reconcile-source-read-missing");
            // A real write proof already forced cannot be erased by a later read claim.
            for(var prior:saved)if(prior.mode()==FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE&&!r.persisted().containsAll(prior.ordinals()))throw invalid("scatter-reconcile-forgets-saved-child");
            reconcile=r;nextEndpoints.put(plan.sourceBefore().identity().endpointId(),new Endpoint(r.sourceAfter(),r.afterImage(),null,false));remember(nextHeads,r.sourceAfter(),r.afterImage(),false);
        }else if(payload instanceof FoodSourceScatterRecords.Capture c){
            requireScatterCaptureKey(c.capture());
            if(c.admission()==FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE){
                // The original immutable raw is older than PREPARED. This forced
                // intent, not a relabelled capture watermark, is its late permit
                // authority after all final children have already been proved.
                if(plan.requiredWalSequence()<=ownerOpenSequence||reconcile!=null||seal!=null
                        ||c.capture().forcedJournalSequence()>=plan.requiredWalSequence()
                        ||c.capture().forcedJournalSequence()<plan.sourceBaseline().capture().forcedJournalSequence()
                        ||!c.capture().route().equals(plan.sourceRoute())
                        ||!scatterChildrenCovered(previous,ownerOpenSequence)
                        ||!c.admissionChildEvidenceRoot().equals(scatterEvidenceRoot(previous)))throw invalid("scatter-late-capture-authority");
                var cut=plan.initialCuts().stream().filter(v->v.route().equals(plan.sourceRoute())).findFirst().orElseThrow(()->invalid("scatter-late-source-cut-missing"));
                if(!cut.admissionSession().equals(c.capture().admissionSession())||!cut.workerGeneration().equals(c.capture().workerGeneration())
                        ||c.capture().captureSequence()<=cut.gateCaptureCut())throw invalid("scatter-late-source-not-post-cut");
            }else if(c.capture().forcedJournalSequence()<plan.requiredWalSequence()||reconcile!=null&&c.capture().forcedJournalSequence()<reconcile.requiredWalSequence())throw invalid("scatter-capture-before-authority");
            if(c.role()==FoodSourceScatterRecords.CaptureRole.CANCELLED_CHILD_NEGATIVE){if(reconcile==null||!reconcile.cancelledPersistedLoot().containsAll(c.ordinals()))throw invalid("scatter-capture-cancelled-ordinal");for(int ordinal:c.ordinals())if(!plan.childByOrdinal(ordinal).route().equals(c.capture().route()))throw invalid("scatter-capture-cancel-route");}
            else{
                var expectedReceipt=previous.sourceReceipt();var expectedImage=previous.sourceImage();boolean retained=reconcile!=null&&reconcile.disposition()==FoodSourceScatterRecords.SourceDisposition.RETAIN;
                if(seal!=null&&retained){
                    var current=FoodScatterRetainedSourceAuthority.requireCurrent(this,op,c.sourceReceipt(),c.sourceImage(),plan.sourceBirth());
                    current.requireCapture(c.capture());expectedReceipt=current.receipt();expectedImage=current.image();
                }
                if(!c.capture().route().equals(plan.sourceRoute())||!c.sourceReceipt().equals(expectedReceipt)||!FoodSourceScatterPlan.same(c.sourceImage(),expectedImage)
                        ||(c.role()==FoodSourceScatterRecords.CaptureRole.SOURCE_AFTER_POSITIVE)!=retained)throw invalid("scatter-source-capture-receipt-image-role");
                if(!scatterChildrenCovered(previous,ownerOpenSequence))throw invalid("scatter-source-capture-before-child-proof");
                var old=previous.latestSourceCapture();if(old!=null&&old.requiredWalSequence()>ownerOpenSequence&&c.capture().captureSequence()<=old.capture().captureSequence())throw invalid("scatter-source-capture-nonadvancing");
                var current=endpoints.get(plan.sourceBefore().identity().endpointId());if(seal!=null&&(current==null||!current.receipt().equals(expectedReceipt)))throw invalid("scatter-source-reproof-shadows-new-head");
            }
            captures.add(c);
        }else{var s=(FoodSourceScatterRecords.Seal)payload;
            if(seal!=null||s.outcome()!=(reconcile==null?FoodSourceScatterRecords.Outcome.SCATTERED:FoodSourceScatterRecords.Outcome.RECONCILED)||!s.sourceReceipt().equals(previous.sourceReceipt())||!scatterChildrenCovered(previous,ownerOpenSequence)||!s.childEvidenceRoot().equals(scatterEvidenceRoot(previous)))throw invalid("scatter-seal-order-or-root");
            if(s.materialDisposition()!=FoodSourceScatterRecords.materialDisposition(plan,reconcile))throw invalid("scatter-seal-material-disposition");
            var cap=previous.latestSourceCapture();if(cap==null||cap.requiredWalSequence()<=ownerOpenSequence||!cap.headHash().equals(s.sourceCaptureHash())||!cap.capture().equals(s.sourceProof().capture()))throw invalid("scatter-seal-capture");
            if(cap.admission()==FoodSourceScatterRecords.CaptureAdmission.LATE_SOURCE_NEGATIVE&&!cap.admissionChildEvidenceRoot().equals(s.childEvidenceRoot()))throw invalid("scatter-seal-late-child-evidence-changed");
            requireScatterProof(s.sourceProof());requireScatterSessions(previous,s.sourceProof(),s.sourceFence());
            seal=s;UUID id=plan.sourceBefore().identity().endpointId();nextEndpoints.put(id,new Endpoint(s.sourceReceipt(),previous.sourceImage(),null,true));remember(nextHeads,s.sourceReceipt(),previous.sourceImage(),true);
        }
        nextScatters.put(op,new Scatter(plan,previous.prepared(),saved,reconcile,captures,seal,payload.headHash()));
    }
    private void requireScatterCaptureKey(FoodScatterSaveEvidence.CaptureKey k){if(k.forcedJournalSequence()<ownerOpenSequence||k.forcedJournalSequence()>sequence)throw invalid("scatter-old-or-future-capture-watermark");}
    private void requireScatterProof(FoodScatterSaveEvidence.PositiveCapture p){requireScatterCaptureKey(p.capture());}
    private void requireScatterSessions(Scatter s,FoodScatterSaveEvidence.PositiveCapture proof,FoodScatterSaveEvidence.FenceCut fence){fence.requireCoverage(proof.capture());if(s.plan().sourceBaseline().capture().forcedJournalSequence()>=ownerOpenSequence&&(!s.plan().sourceBaseline().ownerSession().equals(proof.ownerSession())||!s.plan().sourceBaselineFence().admissionSession().equals(fence.admissionSession())))throw invalid("scatter-proof-baseline-session");for(var old:s.saved())if(old.requiredWalSequence()>ownerOpenSequence&&(!old.proof().ownerSession().equals(proof.ownerSession())||!old.fence().admissionSession().equals(fence.admissionSession())))throw invalid("scatter-proof-session");
        for(var child:s.plan().children()){var pickup=latestChildPickup(child.childUuid());if(pickup==null||pickup.death()==null||!childDeathVerifiedCurrent(pickup.plan().transactionId()))continue;var d=pickup.death();if(!d.latestSourceSaved().proof().ownerSession().equals(proof.ownerSession())||!d.latestTargetAbsent().proof().ownerSession().equals(proof.ownerSession())||!d.latestSourceSaved().fence().admissionSession().equals(fence.admissionSession())||!d.latestTargetAbsent().fence().admissionSession().equals(fence.admissionSession()))throw invalid("scatter-child-death-proof-session");}
        for(var child:s.plan().children()){var pickup=latestChildPickup(child.childUuid());if(pickup==null||!childReproofVerifiedCurrent(pickup.plan().transactionId()))continue;var reproof=childReproof(pickup.plan().transactionId());for(var role:FoodScatterChildReproofRecords.Role.values()){var saved=reproof.latestSaved(role);if(!saved.proof().ownerSession().equals(proof.ownerSession())||!saved.fence().admissionSession().equals(fence.admissionSession()))throw invalid("scatter-transferred-proof-session");}}
    }
    private static FoodSourceScatterRecords.ChildSaved latestChildSaved(Scatter s,int ordinal,FoodSourceScatterRecords.ChildSaveMode mode,long open){for(int i=s.saved().size()-1;i>=0;i--){var p=s.saved().get(i);if(p.requiredWalSequence()>open&&p.mode()==mode&&p.ordinals().contains(ordinal))return p;}return null;}
    public boolean scatterChildrenCovered(Scatter s,long open){if(s==null)return false;for(var child:s.plan().children()){if(!child.spawned())continue;var pickup=latestChildPickup(child.childUuid());if(pickup!=null){if(open!=ownerOpenSequence)return false;if(pickup.death()!=null){if(!childDeathVerifiedCurrent(pickup.plan().transactionId()))return false;}else if(pickup.seal()==null||!childReproofVerifiedCurrent(pickup.plan().transactionId()))return false;continue;}int ordinal=child.ledgerOrdinal();if(s.reconcile()==null){if(latestChildSaved(s,ordinal,FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE,open)==null)return false;}
            else if(s.reconcile().retained().contains(ordinal)){if(latestChildSaved(s,ordinal,FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE,open)==null)return false;}
            else if(s.reconcile().cancelledPersistedLoot().contains(ordinal)&&latestChildSaved(s,ordinal,FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE,open)==null)return false;}return true;}
    public String scatterEvidenceRoot(Scatter s){
        if(s.plan().children().stream().noneMatch(c->latestChildPickup(c.childUuid())!=null))return FoodSourceScatterRecords.evidenceRoot(s.saved().stream().filter(p->p.requiredWalSequence()>ownerOpenSequence).toList());
        var leaves=new ArrayList<String>();leaves.add("MIXED_CHILD_AUTHORITY_V1|"+s.plan().headHash()+"|"+ownerOpenSequence);
        for(var child:s.plan().children().stream().sorted(Comparator.comparingInt(FoodSourceScatterPlan.Child::ledgerOrdinal)).toList()){
            int ordinal=child.ledgerOrdinal();var pickup=latestChildPickup(child.childUuid());
            if(pickup!=null){if(pickup.death()!=null){var d=pickup.death();leaves.add(ordinal+"|CHILD_DEATH|"+d.plan().outcome()+"|"+(childDeathVerifiedCurrent(pickup.plan().transactionId())?d.seal().headHash()+"|"+d.latestSourceSaved().headHash()+"|"+d.latestTargetAbsent().headHash():"UNVERIFIED"));}else{var r=childReproof(pickup.plan().transactionId());var v=r==null?null:r.latestVerified();leaves.add(ordinal+"|TRANSFERRED|"+(childReproofVerifiedCurrent(pickup.plan().transactionId())?v.headHash():"UNVERIFIED"));}continue;}
            var mode=s.reconcile()!=null&&s.reconcile().cancelledPersistedLoot().contains(ordinal)?FoodSourceScatterRecords.ChildSaveMode.CANCELLED_NEGATIVE:FoodSourceScatterRecords.ChildSaveMode.FINAL_POSITIVE;
            if(!child.spawned()||s.reconcile()!=null&&!s.reconcile().retained().contains(ordinal)&&!s.reconcile().cancelledPersistedLoot().contains(ordinal)){leaves.add(ordinal+"|FIXED_DISPOSITION|"+(s.reconcile()==null?s.plan().headHash():s.reconcile().headHash()));continue;}
            var p=latestChildSaved(s,ordinal,mode,ownerOpenSequence);leaves.add(ordinal+"|"+mode+"|"+(p==null?"UNVERIFIED":p.headHash()));
        }
        return FoodResidentMigrationPlan.digest(String.join("\n",leaves).getBytes(StandardCharsets.US_ASCII));
    }
    /** Address reuse requires a sealed real source Negative; a plan or an after
     * image alone never releases the original incarnation/address. */
    public boolean scatterAddressReleased(FoodEndpointReceipt.Identity identity){return scatters.values().stream().anyMatch(s->s.plan().sourceBefore().identity().equals(identity)&&s.seal()!=null&&s.sourceReceipt().phase()==FoodEndpointReceipt.Phase.SCATTERED&&s.latestSourceCapture()!=null&&s.latestSourceCapture().role()==FoodSourceScatterRecords.CaptureRole.SOURCE_NEGATIVE);}
    public boolean scatterChildCancelled(UUID child){var ref=scatterChildren.get(child);if(ref==null)return false;var s=scatters.get(ref.operationId());return !s.plan().childByOrdinal(ref.ordinal()).spawned()||s.reconcile()!=null&&s.reconcile().cancelled().contains(ref.ordinal());}
    public SnapshotMatch validateScatterSourceSnapshot(UUID operation,FoodEndpointReceipt receipt,FoodInventoryImage image){var s=scatters.get(operation);if(s==null||receipt==null||image==null)return SnapshotMatch.UNKNOWN;if(!s.active())return validateSnapshot(receipt,image);if(receipt.equals(s.plan().sourceBefore())&&FoodSourceScatterPlan.same(image,s.plan().sourceBeforeImage()))return SnapshotMatch.EXACT_BEFORE;if(s.reconcile()!=null&&receipt.equals(s.reconcile().sourceAfter())&&FoodSourceScatterPlan.same(image,s.reconcile().afterImage()))return SnapshotMatch.EXACT_AFTER;return SnapshotMatch.CONFLICT;}
    private void validateAnchorBirth(FoodEndpointAnchorRecord anchor) {
        var receipt=anchor.receipt();var registered=births.get(receipt.identity().endpointId());
        if(revokedIdentity(receipt.identity()))throw invalid("anchor-abandoned-birth");
        if(registered==null) {
            if(anchor.birth()!=null || birthRequired && receipt.phase()==FoodEndpointReceipt.Phase.ANCHOR)throw invalid("anchor-birth-missing");
            return; // Existing schema1 BASELINE/retirement remains legacy, never silently enrolled.
        }
        if(!registered.birth().equals(anchor.birth()) || !registered.birth().journalId().equals(receipt.journalId())
                || !registered.birth().identity().equals(receipt.identity()) || registered.birth().requiredWalSequence()>=receipt.requiredWalSequence()
                || receipt.phase()==FoodEndpointReceipt.Phase.ANCHOR && !historicalBirths.contains(receipt.identity().endpointId())
                && !Arrays.equals(registered.image().bytes(),anchor.image().bytes()))throw invalid("anchor-birth-conflict");
    }
    /** Birth identity only once a financial head exists: caller MUST separately validate that
     * projected financial receipt/image. HISTORICAL_SEALED is not transfer or unlock permission. */
    public SnapshotMatch validateBirthSnapshot(FoodEndpointBirth birth,FoodInventoryImage image) {
        if(birth==null || image==null || birthAbandoned(birth))return SnapshotMatch.CONFLICT;
        var registered=births.get(birth.identity().endpointId());if(registered==null)return SnapshotMatch.UNKNOWN;
        if(!registered.birth().equals(birth) || registered.image().size()!=image.size())return SnapshotMatch.CONFLICT;
        if(endpoints.containsKey(birth.identity().endpointId()) || historicalBirths.contains(birth.identity().endpointId()))return SnapshotMatch.HISTORICAL_SEALED;
        return Arrays.equals(registered.image().bytes(),image.bytes())?SnapshotMatch.EXACT_BEFORE:SnapshotMatch.CONFLICT;
    }
    private static void remember(Map<String,KnownHead> heads,FoodEndpointReceipt receipt,FoodInventoryImage image,boolean historical) {
        var previous=heads.get(receipt.headHash());
        if(previous!=null && (!previous.receipt().equals(receipt) || !Arrays.equals(previous.image().bytes(),image.bytes())))
            throw invalid("head-image-fork");
        heads.put(receipt.headHash(),new KnownHead(receipt,image,historical || previous!=null && previous.historical()));
    }
    /** For delayed real captures/save admission only; never releases a recovery lock.
     * Caller independently validates actual endpoint identity and native/mirror agreement.
     * Registry decoding stays on the owner thread; this reads immutable bounded images only. */
    public SnapshotMatch validateHistoricalSnapshot(FoodEndpointReceipt receipt,FoodInventoryImage actual) {
        if(receipt==null || actual==null || revokedIdentity(receipt.identity()))return SnapshotMatch.CONFLICT;
        var pickupTarget=childPickupTargetSnapshot(receipt,actual);if(pickupTarget!=null)return pickupTarget;
        var child=effectiveChildHead(receipt.identity().endpointId());if(child!=null)return child.state()==ChildAuthorityState.ORIGINAL||child.state()==ChildAuthorityState.IN_PICKUP?
                receipt.equals(child.receipt())&&FoodSourceScatterPlan.same(actual,child.image())?SnapshotMatch.EXACT_BEFORE:SnapshotMatch.CONFLICT:SnapshotMatch.CONFLICT;
        var scatterMatch=scatterSnapshotMatch(receipt,actual);if(scatterMatch!=null)return scatterMatch;
        for(var death:deaths.values()){var c=death.plan().activeParent();if(c!=null&&c.sourceFinalReceipt().identity().endpointId().equals(receipt.identity().endpointId())){
            var now=endpoints.get(receipt.identity().endpointId());
            if(death.seal()!=null){if(receipt.equals(c.parent().sourceBefore())||c.committed()!=null&&receipt.equals(c.committed().source()))return SnapshotMatch.CONFLICT;if(now!=null&&now.receipt().equals(c.sourceFinalReceipt()))return receipt.equals(now.receipt())&&actual.size()==27?SnapshotMatch.HISTORICAL_SEALED:SnapshotMatch.CONFLICT;if(receipt.equals(c.sourceFinalReceipt()))return SnapshotMatch.CONFLICT;continue;}
            if(FoodActiveResidentDeathContext.matches(receipt,actual,c.sourceFinalReceipt(),c.sourceFinalImage()))return SnapshotMatch.EXACT_AFTER;
            if(FoodActiveResidentDeathContext.matches(receipt,actual,c.parent().sourceBefore(),c.parent().sourceBeforeImage())||c.committed()!=null&&FoodActiveResidentDeathContext.matches(receipt,actual,c.committed().source(),c.parent().sourceAfterImage()))return SnapshotMatch.EXACT_BEFORE;
            return SnapshotMatch.CONFLICT;
        }}
        var known=knownHeads.get(receipt.headHash());if(known==null)return SnapshotMatch.UNKNOWN;
        if(!known.receipt().equals(receipt) || actual.size()!=known.image().size())return SnapshotMatch.CONFLICT;
        if(known.historical())return SnapshotMatch.HISTORICAL_SEALED;
        return Arrays.equals(known.image().bytes(),actual.bytes())?SnapshotMatch.EXACT_BEFORE:SnapshotMatch.CONFLICT;
    }
    private void prepareEndpoint(FoodEndpointReceipt before,FoodInventoryImage image,UUID tx,Map<UUID,Endpoint> next) {
        if(revokedIdentity(before.identity()))throw invalid("prepare-abandoned-birth");
        var endpoint=endpoints.get(before.identity().endpointId());
        // A new saved BASELINE is required after SEALED/ABORT before another PREPARE.
        if(endpoint==null || endpoint.activeTransaction()!=null || endpoint.historical()||childReproofTargetLocked(before.identity().endpointId())
                || !endpoint.receipt().equals(before) || !Arrays.equals(endpoint.image().bytes(),image.bytes()))throw invalid("prepare-baseline-or-image");
        next.put(before.identity().endpointId(),new Endpoint(before,image,tx,false));
    }
    private static void replace(FoodEndpointReceipt expected,FoodEndpointReceipt after,FoodInventoryImage image,UUID tx,
                                 boolean historical,Map<UUID,Endpoint> next) {
        UUID id=expected.identity().endpointId();var endpoint=next.get(id);
        if(endpoint==null || !endpoint.receipt().equals(expected) || !tx.equals(endpoint.activeTransaction()))throw invalid("endpoint-transition");
        next.put(id,new Endpoint(after,image,historical?null:tx,historical));
    }
    /** Exact active image/head validation; SEALED image hashes remain historical after native consumption. */
    public SnapshotMatch validateSnapshot(FoodEndpointReceipt receipt,FoodInventoryImage actual) {
        if(receipt==null || actual==null || revokedIdentity(receipt.identity()))return SnapshotMatch.CONFLICT;
        var pickupTarget=childPickupTargetSnapshot(receipt,actual);if(pickupTarget!=null)return pickupTarget;
        var child=effectiveChildHead(receipt.identity().endpointId());if(child!=null)return child.state()==ChildAuthorityState.ORIGINAL||child.state()==ChildAuthorityState.IN_PICKUP?
                receipt.equals(child.receipt())&&FoodSourceScatterPlan.same(actual,child.image())?SnapshotMatch.EXACT_BEFORE:SnapshotMatch.CONFLICT:SnapshotMatch.CONFLICT;
        var scatterMatch=scatterSnapshotMatch(receipt,actual);if(scatterMatch!=null)return scatterMatch;
        var endpoint=endpoints.get(receipt.identity().endpointId());if(endpoint==null)return SnapshotMatch.UNKNOWN;
        if(!journalId.equals(receipt.journalId()) || !endpoint.receipt().identity().equals(receipt.identity())
                || actual.size()!=endpoint.image().size())return SnapshotMatch.CONFLICT;
        if(endpoint.activeTransaction()==null) {
            if(!endpoint.receipt().equals(receipt))return SnapshotMatch.CONFLICT;
            if(endpoint.historical())return SnapshotMatch.HISTORICAL_SEALED;
            return Arrays.equals(endpoint.image().bytes(),actual.bytes())?SnapshotMatch.EXACT_BEFORE:SnapshotMatch.CONFLICT;
        }
        var transaction=transactions.get(endpoint.activeTransaction());var record=transaction.record();
        boolean source=record.sourceBefore().identity().endpointId().equals(receipt.identity().endpointId());
        var before=source?record.sourceBefore():record.targetBefore();var beforeImage=source?record.sourceBeforeImage():record.targetBeforeImage();
        if(before.equals(receipt) && Arrays.equals(beforeImage.bytes(),actual.bytes()))return SnapshotMatch.EXACT_BEFORE;
        if(transaction.committed()!=null) {
            var after=source?transaction.committed().source():transaction.committed().target();
            var afterImage=source?record.sourceAfterImage():record.targetAfterImage();
            if(after.equals(receipt) && Arrays.equals(afterImage.bytes(),actual.bytes()))return SnapshotMatch.EXACT_AFTER;
        }
        return SnapshotMatch.CONFLICT;
    }
    /** Raw load admission only. Never installs a head, changes inventory or releases a lease.
     * A forced BASELINE may not yet have replaced its directly preceding saved receipt.
     * That narrow window requires the actual full baseline image, not the old historical image.
     * Once PREPARE or retirement advances this endpoint, ordinary active/current validation applies. */
    public SnapshotMatch validateLoadSnapshot(FoodEndpointReceipt receipt,FoodInventoryImage actual) {
        if(receipt!=null&&actual!=null){var scatterMatch=scatterSnapshotMatch(receipt,actual);if(scatterMatch!=null)return scatterMatch;}
        for(var death:deaths.values()){var c=death.plan().activeParent();if(c!=null&&death.seal()==null&&receipt!=null&&c.sourceFinalReceipt().identity().endpointId().equals(receipt.identity().endpointId())){
            if(FoodActiveResidentDeathContext.matches(receipt,actual,c.sourceFinalReceipt(),c.sourceFinalImage())||FoodActiveResidentDeathContext.matches(receipt,actual,c.parent().sourceBefore(),c.parent().sourceBeforeImage())||c.committed()!=null&&FoodActiveResidentDeathContext.matches(receipt,actual,c.committed().source(),c.parent().sourceAfterImage()))return SnapshotMatch.EXACT_BEFORE;
            return SnapshotMatch.CONFLICT;
        }}
        var match=validateSnapshot(receipt,actual);
        if(match!=SnapshotMatch.CONFLICT&&match!=SnapshotMatch.UNKNOWN)return match;
        if(receipt==null||actual==null||revokedIdentity(receipt.identity()))return match;
        var current=endpoints.get(receipt.identity().endpointId());
        if(current==null||current.activeTransaction()!=null||current.historical()
                ||current.receipt().phase()!=FoodEndpointReceipt.Phase.BASELINE)return match;
        var parent=knownHeads.get(current.receipt().parentHash());
        if(parent==null||!parent.historical()||!parent.receipt().equals(receipt)
                ||!current.receipt().isSuccessorOf(receipt)
                ||!Arrays.equals(current.image().bytes(),actual.bytes()))return match;
        return SnapshotMatch.EXACT_BEFORE;
    }
    /** A known causal copy may be suppressed outside the current route, never loaded there.
     * Follow direct receipt links from the current/committed leg, with a bounded walk.
     * A known but unrelated head cannot authorize even this metadata-only selection. */
    public SnapshotMatch validateObsoleteRouteSnapshot(FoodEndpointReceipt receipt,FoodInventoryImage actual) {
        if(receipt!=null&&childPickupTargetLocked(receipt.identity().endpointId()))return SnapshotMatch.CONFLICT;
        var match=validateHistoricalSnapshot(receipt,actual);
        if(match==SnapshotMatch.CONFLICT||match==SnapshotMatch.UNKNOWN)return match;
        var endpoint=endpoints.get(receipt.identity().endpointId());
        if(endpoint==null)return SnapshotMatch.CONFLICT;
        var cursor=endpoint.receipt();
        if(endpoint.activeTransaction()!=null){
            var transaction=transactions.get(endpoint.activeTransaction());
            if(transaction.committed()!=null){
                var marker=transaction.committed();
                cursor=marker.source().identity().equals(receipt.identity())?marker.source():marker.target();
            }
        }
        for(int links=0;links<4096;links++){
            if(cursor.equals(receipt))return match;
            var parent=knownHeads.get(cursor.parentHash());
            if(parent==null||!cursor.isSuccessorOf(parent.receipt()))return SnapshotMatch.CONFLICT;
            cursor=parent.receipt();
        }
        return SnapshotMatch.CONFLICT;
    }
    private boolean revokedIdentity(FoodEndpointReceipt.Identity identity){return birthHistory.values().stream()
        .anyMatch(b->b.birth().identity().equals(identity)&&abandonmentHistory.containsKey(b.birth().headHash()));}
    /** Scatter owns only its current pending source. A sealed retained source can
     * enter later finance normally; the old scatter never shadows that new head.
     * A removed source cannot be admitted as a late raw barrel at any old head. */
    private SnapshotMatch scatterSnapshotMatch(FoodEndpointReceipt receipt,FoodInventoryImage image){
        var s=scatterForSource(receipt.identity().endpointId());if(s==null)return null;
        if(!journalId.equals(receipt.journalId())||!s.plan().sourceBefore().identity().equals(receipt.identity())||image.size()!=27)return SnapshotMatch.CONFLICT;
        if(s.active()){
            if(receipt.equals(s.plan().sourceBefore())&&FoodSourceScatterPlan.same(image,s.plan().sourceBeforeImage()))return SnapshotMatch.EXACT_BEFORE;
            if(s.reconcile()!=null&&receipt.equals(s.reconcile().sourceAfter())&&FoodSourceScatterPlan.same(image,s.reconcile().afterImage()))return SnapshotMatch.EXACT_AFTER;
            return SnapshotMatch.CONFLICT;
        }
        if(s.sourceReceipt().phase()==FoodEndpointReceipt.Phase.SCATTERED||receipt.equals(s.plan().sourceBefore()))return SnapshotMatch.CONFLICT;
        var now=endpoints.get(receipt.identity().endpointId());
        if(receipt.equals(s.sourceReceipt())&&now!=null&&!now.receipt().equals(s.sourceReceipt()))return SnapshotMatch.CONFLICT;
        return null;
    }
    /** Address reuse requires all older registered incarnations at this native address released. */
    private static boolean sameNativeAddress(FoodEndpointReceipt.Identity a,FoodEndpointReceipt.Identity b) {
        if(a.kind()!=b.kind() || !a.dimension().equals(b.dimension()))return false;
        return a.kind()==FoodEndpointReceipt.Kind.BARREL?a.x()==b.x()&&a.y()==b.y()&&a.z()==b.z():a.endpointId().equals(b.endpointId());
    }
    private static String headerHash(UUID journal){return hash("0|HEADER|1|"+journal+"|"+FoodEndpointReceipt.ZERO_HASH);}
    private static String frameHash(FoodTransactionWal.Frame frame) {
        var e=frame.event();return hash(frame.sequence()+"|"+e.kind()+"|"+e.transactionId()+"|"
                +(e.parentId()==null?"none":e.parentId())+"|"+e.payload()+"|"+frame.previousHash());
    }
    private static String hash(String text) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static IllegalArgumentException invalid(String code){return new IllegalArgumentException("food-journal-index-"+code);}
}
