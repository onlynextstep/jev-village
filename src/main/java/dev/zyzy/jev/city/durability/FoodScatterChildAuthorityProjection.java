package dev.zyzy.jev.city.durability;

import java.util.*;

/** Current forced-index expectations, never a native save proof or permission.
 * Registration deliberately includes terminal children: a stale FINAL must still
 * be recognized and rejected, rather than silently becoming an ordinary item. */
public final class FoodScatterChildAuthorityProjection {
    private FoodScatterChildAuthorityProjection() { }

    public enum ChangingOwnerKind { MIGRATION, RETIREMENT, RESIDENT_DEATH }
    /** Identifies an already forced dedicated owner, never a caller's proposed
     * action. Its own raw leg must be checked separately before this helper. */
    public record ChangingTarget(ChangingOwnerKind kind, UUID endpointId, UUID operationId) {
        public ChangingTarget { Objects.requireNonNull(kind); Objects.requireNonNull(endpointId); Objects.requireNonNull(operationId); }
    }
    private record ChangingAuthority(FoodEndpointReceipt before, FoodEndpointBirth birth) { }

    /** One exact metadata-install transition. It is not a save permission or
     * proof: its owner still drains these actual original capture cuts. */
    public record PreflightBaseline(FoodEndpointReceipt heldBefore,
            FoodEndpointAnchorRecord forcedBaseline, FoodEndpointSaveWitness.Route route,
            Map<FoodEndpointSaveWitness.Route, Long> installCuts) {
        public PreflightBaseline {
            Objects.requireNonNull(heldBefore); Objects.requireNonNull(forcedBaseline);
            Objects.requireNonNull(route); installCuts = Map.copyOf(Objects.requireNonNull(installCuts));
            var after = forcedBaseline.receipt();
            if (heldBefore.identity().kind() != FoodEndpointReceipt.Kind.RESIDENT
                    || after.phase() != FoodEndpointReceipt.Phase.BASELINE || !after.isSuccessorOf(heldBefore)
                    || forcedBaseline.image().size() != 8 || forcedBaseline.birth() == null
                    || !route.dimension().equals(after.identity().dimension()) || !"entities".equals(route.storageType())
                    || !installCuts.containsKey(route) || installCuts.values().stream().anyMatch(v -> v < 0)) throw invalid("preflight-baseline");
        }
    }

    public record TargetObligation(UUID sourceUuid, UUID pickupTransaction,
            FoodEndpointBirth birth, FoodEndpointReceipt transferredTo) {
        public TargetObligation {
            Objects.requireNonNull(sourceUuid); Objects.requireNonNull(pickupTransaction);
            Objects.requireNonNull(birth); Objects.requireNonNull(transferredTo);
            if (!birth.identity().equals(transferredTo.identity())
                    || !birth.journalId().equals(transferredTo.journalId())) throw invalid("target-identity");
        }
        /** Native/mirror agreement is established by the caller's full projection.
         * Historical current heads allow real subsequent consumption; old heads
         * and coincidentally equal quantities do not establish lineage. */
        public void requireCurrent(FoodTransactionJournalIndex index,
                FoodEndpointBirth actualBirth, FoodEndpointReceipt receipt, FoodInventoryImage image) {
            requireCurrent(index, actualBirth, receipt, image, null);
        }
        private void requireCurrent(FoodTransactionJournalIndex index,
                FoodEndpointBirth actualBirth, FoodEndpointReceipt receipt, FoodInventoryImage image, UUID ownedPickup) {
            var p = index.latestChildPickup(sourceUuid);
            var owned = ownedPickup == null ? null : index.childPickup(ownedPickup);
            boolean ownsTarget = owned != null && owned.active() && owned.plan().targetUuid().equals(birth.identity().endpointId());
            if (p == null || p.active() || !p.plan().transactionId().equals(pickupTransaction)
                    || !p.seal().targetAfter().equals(transferredTo) || !p.plan().targetBirth().equals(birth)
                    || !birth.equals(actualBirth) || receipt == null || image == null || image.size() != 8
                    || !receipt.identity().equals(birth.identity()) || !index.journalId().equals(receipt.journalId())
                    || index.birthExact(birth) == null || index.birthAbandoned(birth) || index.birthReleased(birth)
                    || index.birth(birth.identity().endpointId()) == null
                    || !index.birth(birth.identity().endpointId()).birth().equals(birth)
                    || index.death(birth.identity().endpointId()) != null
                    || index.migrationActive(birth.identity().endpointId())
                    || index.markerRetirementActive(birth.identity().endpointId())
                    || index.childPickupTargetLocked(birth.identity().endpointId()) && !ownsTarget) throw invalid("target-authority");
            var match = index.validateSnapshot(receipt, image);
            if (match == FoodTransactionJournalIndex.SnapshotMatch.CONFLICT
                    || match == FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN) throw invalid("target-current-head");
            requireDescendant(index, receipt, transferredTo);
        }
        public FoodEndpointSaveWitness.Route route(FoodTransactionJournalIndex index) {
            var childDeath = sealedChildDeath(index);
            if (childDeath != null) return childDeath.plan().targetRoute();
            var death = index.death(birth.identity().endpointId());
            if (death != null && death.seal() != null) return sealedDeath(index).plan().route();
            var head = index.routeHead(birth.identity().endpointId());
            if (head == null || !birth.equals(head.birth())) throw invalid("target-route");
            return head.route();
        }
        /** Original forced terminal authority, not this boot's native Negative.
         * The original seal's absence stays fixed even when later boots append
         * fresh absence observations to the death history. */
        public FoodTransactionJournalIndex.Death sealedDeath(FoodTransactionJournalIndex index) {
            var p = index.latestChildPickup(sourceUuid);
            if (p == null || p.active() || !p.plan().transactionId().equals(pickupTransaction)
                    || !p.seal().targetAfter().equals(transferredTo) || !p.plan().targetBirth().equals(birth)
                    || !index.journalId().equals(birth.journalId())) throw invalid("target-authority");
            var death = index.death(birth.identity().endpointId());
            if (death == null) return null;
            if (death.active() || index.migrationActive(birth.identity().endpointId())
                    || index.childPickupTargetLocked(birth.identity().endpointId())) throw invalid("target-terminal-owner-required");
            var plan = death.plan(); var seal = death.seal(); var endpoint = index.endpoint(birth.identity().endpointId());
            var originalAbsence = death.absences().stream().filter(a -> a.headHash().equals(seal.absenceHash())).findFirst().orElseThrow(() -> invalid("target-death-absence"));
            if (!birth.equals(plan.birth()) || !plan.rootUuid().equals(birth.identity().endpointId())
                    || !plan.before().identity().equals(birth.identity()) || !index.journalId().equals(plan.before().journalId())
                    || !plan.destroyed().isSuccessorOf(plan.before()) || plan.destroyed().phase() != FoodEndpointReceipt.Phase.DESTROYED
                    || endpoint == null || !endpoint.historical() || endpoint.activeTransaction() != null
                    || !endpoint.receipt().equals(plan.destroyed()) || !FoodSourceScatterPlan.same(endpoint.image(), plan.currentImage())
                    || index.birthExact(birth) == null || index.birth(birth.identity().endpointId()) == null
                    || !index.birth(birth.identity().endpointId()).birth().equals(birth)
                    || !seal.planHash().equals(plan.headHash()) || !seal.operationId().equals(plan.operationId())
                    || !originalAbsence.planHash().equals(plan.headHash()) || !originalAbsence.operationId().equals(plan.operationId())
                    || !originalAbsence.manifest().excludedUuids().equals(Set.of(plan.rootUuid()))
                    || originalAbsence.requiredWalSequence() <= plan.requiredWalSequence()
                    || seal.requiredWalSequence() <= originalAbsence.requiredWalSequence() || seal.requiredWalSequence() > index.sequence()
                    || !seal.negative().route().equals(plan.route()) || !seal.fence().route().equals(plan.route())
                    || !seal.negative().snapshotDigest().equals(originalAbsence.manifest().snapshotDigest())
                    || seal.gateCaptureCut() < originalAbsence.manifest().captureSequence()) throw invalid("target-death-lineage");
            requireDescendant(index, plan.before(), transferredTo);
            return death;
        }
        public void requireTerminal(FoodTransactionJournalIndex index, FoodEndpointSnapshot.Projection raw) {
            if (sealedChildDeath(index) == null && sealedDeath(index) == null || raw == null || raw.entities().contains(birth.identity().endpointId())
                    || raw.endpoints().stream().anyMatch(e -> e.receipt().identity().endpointId().equals(birth.identity().endpointId()))
                    || raw.births().stream().anyMatch(b -> b.birth().identity().endpointId().equals(birth.identity().endpointId()))
                    || raw.cancellations().stream().anyMatch(c -> c.cancellation().identity().endpointId().equals(birth.identity().endpointId()))) throw invalid("target-terminal-revival");
        }
        private FoodTransactionJournalIndex.ChildPickupDeath sealedChildDeath(FoodTransactionJournalIndex index) {
            var death=index.childPickupDeathForTarget(birth.identity().endpointId());
            if(death==null)return null;
            var plan=death.plan(); var current=index.endpoint(plan.targetUuid());
            if(death.seal()==null || !plan.targetBirth().equals(birth) || current==null
                    || !current.receipt().equals(plan.targetDestroyed()) || current.activeTransaction()!=null
                    || !FoodSourceScatterPlan.same(current.image(),plan.targetImage())
                    || !index.journalId().equals(plan.journalId())) throw invalid("target-child-death-owner-required");
            requireDescendant(index,plan.context().plan().targetBefore(),transferredTo);
            return death;
        }
    }

    public record Operation(UUID operationId, String originalPlanHash, String originalSealHash,
            FoodScatterGroupProjection.Scope liveFinal,
            Set<UUID> terminalAbsent, Map<UUID, UUID> activePickups,
            List<TargetObligation> targets) {
        public Operation {
            terminalAbsent = Set.copyOf(terminalAbsent); activePickups = Map.copyOf(activePickups);
            targets = List.copyOf(targets);
        }
        public boolean sealed() { return originalSealHash != null; }
    }

    public static final class View {
        private final FoodTransactionJournalIndex index;
        private final FoodScatterGroupProjection.Scope registered;
        private final Map<UUID, Operation> operations;
        private final Set<UUID> terminalAbsent;
        private View(FoodTransactionJournalIndex index, FoodScatterGroupProjection.Scope registered,
                Map<UUID, Operation> operations, Set<UUID> absent) {
            this.index = index; this.registered = registered;
            this.operations = Map.copyOf(operations); terminalAbsent = Set.copyOf(absent);
        }
        public UUID journalId() { return index.journalId(); }
        public long sequence() { return index.sequence(); }
        public String headHash() { return index.headHash(); }
        public FoodScatterGroupProjection.Scope registeredScope() { return registered; }
        public Map<UUID, Operation> operations() { return operations; }
        public Operation operation(UUID id) { return operations.get(id); }
        public Set<UUID> terminalAbsent() { return terminalAbsent; }
        /** Owner must recheck this at its atomic policy/permit commit. */
        public void requireIndex(FoodTransactionJournalIndex current) {
            if (current == null || !journalId().equals(current.journalId())
                    || sequence() != current.sequence() || !headHash().equals(current.headHash())) throw invalid("stale-index");
        }
        public void requireTerminalAbsent(FoodEndpointSnapshot.Projection raw) {
            if (raw == null || !Collections.disjoint(raw.entities(), terminalAbsent)
                    || !Collections.disjoint(raw.scatterItems().items().keySet(), terminalAbsent)) throw invalid("terminal-revival");
        }
        /** Complete own and foreign expectations on one actual raw route. Active
         * operations require their dedicated owner; this method cannot grant a
         * broad exception for their changing target-first intermediate images. */
        public void requireSealedRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw) {
            requireForeignRoute(current, route, raw, null);
        }
        /** Only the named current active pickup is delegated to its precise leg
         * validator. This checks all other children and terminal targets; it is
         * not sufficient to authorize the delegated source/target's own raw. */
        public void requireForeignRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedPickup) {
            requireRoute(current, route, raw, ownedPickup, null);
        }
        /** The forced death owner must validate its own actual dead/absent target
         * and current source leg first. This only checks the remaining complete
         * projection; it does not grant a save permission or a native proof. */
        public void requireDeathRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID deathTransaction) {
            requireIndex(current);
            var pickup = current.childPickup(Objects.requireNonNull(deathTransaction));
            if (pickup == null || pickup.death() == null
                    || !pickup.death().plan().transactionId().equals(deathTransaction)
                    || pickup.death().plan().requiredWalSequence() > current.sequence()
                    || current.childDeathSourceAuthority(deathTransaction) == null) throw invalid("delegated-death-owner");
            requireRoute(current, route, raw, deathTransaction, null, null, null, null, null, deathTransaction);
        }
        /** The old scatter owner validates its own operation's changing image;
         * every foreign operation still uses current successor authority. */
        public void requireForeignScatterRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedScatterOperation) {
            Objects.requireNonNull(ownedScatterOperation);
            requireRoute(current, route, raw, null, ownedScatterOperation);
        }
        /** All foreign requirements stay on the original projection. Only one
         * held predecessor, captured at or before its actual installation cut,
         * may retain its old metadata with the exact current baseline image. */
        public void requirePreflightRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw,
                FoodScatterSaveEvidence.CaptureKey key, PreflightBaseline preflight) {
            Objects.requireNonNull(preflight); Objects.requireNonNull(key);
            requireIndex(current);
            if (!route.equals(key.route())) throw invalid("preflight-capture-route");
            requirePreflightAuthority(current, preflight);
            requireRoute(current, route, raw, null, null, key, preflight);
        }
        /** Delegate only one forced changing target. All original terminal
         * UUIDs, live siblings and peer targets retain their original raw checks.
         * This is not sufficient to admit the named owner's changing raw leg. */
        public void requireForeignChangingRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, ChangingTarget changing) {
            requireIndex(current); Objects.requireNonNull(route); Objects.requireNonNull(changing);
            var authority = requireChangingAuthority(current, route, changing);
            requireRoute(current, route, raw, null, null, null, null, changing, authority);
        }
        private void requireRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedPickup, UUID ownedScatterOperation) {
            requireRoute(current, route, raw, ownedPickup, ownedScatterOperation, null, null);
        }
        private void requireRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedPickup,
                UUID ownedScatterOperation, FoodScatterSaveEvidence.CaptureKey key, PreflightBaseline preflight) {
            requireRoute(current, route, raw, ownedPickup, ownedScatterOperation, key, preflight, null, null);
        }
        private void requireRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedPickup,
                UUID ownedScatterOperation, FoodScatterSaveEvidence.CaptureKey key, PreflightBaseline preflight,
                ChangingTarget changing, ChangingAuthority changingAuthority) {
            requireRoute(current,route,raw,ownedPickup,ownedScatterOperation,key,preflight,changing,changingAuthority,null);
        }
        private void requireRoute(FoodTransactionJournalIndex current,
                FoodEndpointSaveWitness.Route route, FoodEndpointSnapshot.Projection raw, UUID ownedPickup,
                UUID ownedScatterOperation, FoodScatterSaveEvidence.CaptureKey key, PreflightBaseline preflight,
                ChangingTarget changing, ChangingAuthority changingAuthority, UUID deathOwner) {
            requireIndex(current); Objects.requireNonNull(route);
            // A sealed death's original physical native prefix can still be
            // draining on its exact source/target routes. Only its dedicated
            // owner may delegate these exact legs after actual raw + cut checks.
            // Every other historical UUID remains absent on the original tree.
            UUID delegatedDead = null;
            UUID delegatedSource = null;
            if(deathOwner!=null){
                var d=current.childPickupDeath(deathOwner);
                if(d==null)throw invalid("delegated-death-owner");
                if(route.equals(d.plan().targetRoute()))delegatedDead=d.plan().targetUuid();
                if(route.equals(d.plan().sourceRoute()))delegatedSource=d.plan().sourceUuid();
            }
            final UUID delegatedTarget=delegatedDead;
            final UUID delegatedSourceUuid=delegatedSource;
            if(raw==null||raw.entities().stream().anyMatch(id->terminalAbsent.contains(id)&&!id.equals(delegatedTarget)&&!id.equals(delegatedSourceUuid))
                    ||raw.scatterItems().items().keySet().stream().anyMatch(id->terminalAbsent.contains(id)&&!id.equals(delegatedTarget)&&!id.equals(delegatedSourceUuid)))throw invalid("terminal-revival");
            var ownedScatter = ownedScatterOperation == null ? null : index.scatter(ownedScatterOperation);
            if (ownedScatterOperation != null && (ownedScatter == null
                    || !ownedScatter.plan().sourceRoute().equals(route)
                    && ownedScatter.plan().children().stream().noneMatch(c -> c.route().equals(route)))) throw invalid("delegated-scatter-owner");
            var owned = ownedPickup == null ? null : index.childPickup(ownedPickup);
            if (ownedPickup != null && (owned == null || !owned.active() && deathOwner == null
                    || !owned.plan().sourceRoute().equals(route) && !owned.plan().targetRoute().equals(route))) throw invalid("delegated-owner");
            for (var p : index.childPickups().values()) if (p.active()
                    && (p.plan().sourceRoute().equals(route) || p.plan().targetRoute().equals(route))
                    && !p.plan().transactionId().equals(ownedPickup))
                throw invalid("active-pickup-owner-required");
            for (var op : operations.values()) {
                if (op.operationId().equals(ownedScatterOperation)) continue;
                var scatter = index.scatter(op.operationId());
                boolean touched = scatter.plan().sourceRoute().equals(route)
                        || scatter.plan().children().stream().anyMatch(c -> c.route().equals(route));
                if (!op.sealed() && touched) throw invalid("active-scatter-owner-required");
                for (var member : op.liveFinal().at(route).members().values()) {
                    if (deathOwner != null && member.uuid().equals(owned.plan().sourceUuid())) continue;
                    var item = raw.scatterItems().items().get(member.uuid());
                    if (item == null || !item.isFinal() || !member.finalOrigin().equals(item.origin())
                            || !member.finalReceipt().equals(item.receipt())
                            || !FoodSourceScatterPlan.same(member.image(), item.image())) throw invalid("live-final");
                }
                for (var target : op.targets()) {
                    var id = target.birth().identity().endpointId();
                    if (deathOwner != null && id.equals(owned.plan().targetUuid())) {
                        if (!target.birth().equals(owned.plan().targetBirth())) throw invalid("death-target-birth");
                        requireDescendant(index,owned.plan().targetBefore(),target.transferredTo());
                        continue;
                    }
                    if (changing != null && id.equals(changing.endpointId())) {
                        var pickup = index.latestChildPickup(target.sourceUuid());
                        if (pickup == null || pickup.active() || !pickup.plan().transactionId().equals(target.pickupTransaction())
                                || !pickup.seal().targetAfter().equals(target.transferredTo())
                                || !pickup.plan().targetBirth().equals(target.birth())
                                || !target.birth().equals(changingAuthority.birth())) throw invalid("changing-target-lineage");
                        requireDescendant(index, changingAuthority.before(), target.transferredTo());
                        continue;
                    }
                    var death = index.death(id);
                    if (death != null && death.seal() != null || index.childPickupDeathForTarget(id)!=null
                            && index.childPickupDeathForTarget(id).seal()!=null) {
                        target.requireTerminal(index, raw);
                        continue;
                    }
                    if (!target.route(index).equals(route)) {
                        if (raw.entities().contains(id)) throw invalid("target-wrong-route");
                        continue;
                    }
                    var endpoint = raw.endpoints().stream().filter(e -> e.receipt().identity().endpointId().equals(id)).findFirst().orElseThrow(() -> invalid("target-absent"));
                    var birth = raw.births().stream().filter(b -> b.birth().identity().endpointId().equals(id)).findFirst().orElseThrow(() -> invalid("target-birth-absent"));
                    if (raw.cancellations().stream().anyMatch(c -> c.cancellation().identity().endpointId().equals(id))) throw invalid("target-cancelled");
                    if (preflight != null && endpoint.receipt().equals(preflight.heldBefore())) {
                        if (!id.equals(preflight.heldBefore().identity().endpointId()) || !route.equals(preflight.route())
                                || key.captureSequence() > preflight.installCuts().get(route)
                                || !FoodSourceScatterPlan.same(endpoint.image(), preflight.forcedBaseline().image())
                                || !birth.birth().equals(preflight.forcedBaseline().birth())) throw invalid("preflight-old-image-or-cut");
                        // Authority is checked without replacing the actual raw:
                        // every peer obligation above/below still sees its own
                        // real receipt, birth, image and whole-tree presence.
                        target.requireCurrent(index, birth.birth(), preflight.forcedBaseline().receipt(), endpoint.image(), null);
                    } else target.requireCurrent(index, birth.birth(), endpoint.receipt(), endpoint.image(), ownedPickup);
                }
            }
        }
    }

    private static ChangingAuthority requireChangingAuthority(FoodTransactionJournalIndex index,
            FoodEndpointSaveWitness.Route route, ChangingTarget changing) {
        var id = changing.endpointId(); var current = index.endpoint(id); var born = index.birth(id); var bound = index.routeHead(id);
        if (current == null || born == null || bound == null || !index.journalId().equals(current.receipt().journalId())
                || current.receipt().identity().kind() != FoodEndpointReceipt.Kind.RESIDENT || !current.receipt().identity().endpointId().equals(id)
                || !born.birth().identity().equals(current.receipt().identity()) || !born.birth().journalId().equals(index.journalId())
                || index.birthExact(born.birth()) == null || index.birthAbandoned(born.birth()) || index.birthReleased(born.birth())
                || !bound.rootUuid().equals(id) || !born.birth().equals(bound.birth())
                || !route.dimension().equals(current.receipt().identity().dimension()) || !Set.of("entities", "chunk").contains(route.storageType())
                || index.childPickupTargetLocked(id) || index.childReproofTargetLocked(id)) throw invalid("changing-owner-current-target");
        FoodEndpointReceipt before; FoodEndpointBirth birth;
        switch (changing.kind()) {
            case MIGRATION -> {
                var owner = index.migration(id);
                if (owner == null || owner.stage() == FoodTransactionJournalIndex.MigrationStage.SEALED) throw invalid("changing-migration-not-active");
                var plan = owner.plan(); before = plan.receipt(); birth = plan.birth();
                if (!plan.operationId().equals(changing.operationId()) || !plan.rootUuid().equals(id)
                        || plan.requiredWalSequence() > index.sequence() || !Objects.equals(plan.birth(), born.birth())
                        || !Arrays.equals(bound.encode(), plan.source().encode()) || !current.receipt().equals(before)
                        || current.activeTransaction() != null || !current.historical()
                        || !route.equals(plan.from()) && !route.equals(plan.to())
                        || index.death(id) != null || index.markerRetirementActive(id)) throw invalid("changing-migration-scope");
                var match = index.validateHistoricalSnapshot(before, plan.image());
                if (match == FoodTransactionJournalIndex.SnapshotMatch.CONFLICT || match == FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN) throw invalid("changing-migration-image");
            }
            case RETIREMENT -> {
                var matches = index.retirements().values().stream().filter(r -> r.active() && r.plan().operationId().equals(changing.operationId())).toList();
                if (matches.size() != 1) throw invalid("changing-retirement-not-active");
                var plan = matches.getFirst().plan(); before = plan.receipt(); birth = plan.birth();
                var original = index.migrationHistory().get(plan.marker().operationId());
                if (!plan.routeHead().rootUuid().equals(id) || !Objects.equals(birth, born.birth())
                        || plan.requiredWalSequence() > index.sequence() || !Arrays.equals(bound.encode(), plan.routeHead().encode())
                        || !route.equals(plan.routeHead().route()) || !current.receipt().equals(before) || current.activeTransaction() != null
                        || original == null || original.seal() == null || !original.plan().marker().equals(plan.marker())
                        || !Arrays.equals(original.seal().currentRoute().encode(), plan.routeHead().encode())
                        || index.death(id) != null || index.migrationActive(id)) throw invalid("changing-retirement-scope");
                var match = index.validateSnapshot(before, plan.currentImage());
                if (match == FoodTransactionJournalIndex.SnapshotMatch.CONFLICT || match == FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN) throw invalid("changing-retirement-image");
            }
            case RESIDENT_DEATH -> {
                var owner = index.death(id);
                if (owner == null || !owner.active()) throw invalid("changing-death-not-active");
                var plan = owner.plan(); before = plan.before(); birth = plan.birth(); var parent = plan.activeParent();
                boolean targetRoute = route.equals(plan.route());
                if (!plan.operationId().equals(changing.operationId()) || !plan.rootUuid().equals(id)
                        || plan.requiredWalSequence() > index.sequence() || !Objects.equals(birth, born.birth())
                        || plan.routeHead() == null || !Arrays.equals(bound.encode(), plan.routeHead().encode())
                        || !targetRoute && (parent == null || !route.equals(parent.sourceRoute()))
                        || !current.receipt().equals(plan.destroyed()) || current.activeTransaction() != null || !current.historical()
                        || !FoodSourceScatterPlan.same(current.image(), plan.currentImage())
                        || index.migrationActive(id) || index.markerRetirementActive(id)) throw invalid("changing-death-scope");
                if (parent == null) {
                    if (FoodSettledResidentDeathAuthority.sealedAncestor(index, before).isEmpty()) throw invalid("changing-death-parent");
                } else {
                    var transaction = index.transaction(parent.parent().transactionId());
                    if (transaction == null || transaction.stage() != FoodTransactionJournalIndex.Stage.TERMINATING
                            || !Arrays.equals(transaction.record().encode(), parent.parent().encode())
                            || !Objects.equals(transaction.committed(), parent.committed())
                            || !parent.targetObservedReceipt().equals(before)) throw invalid("changing-death-active-parent");
                }
            }
            default -> throw invalid("changing-owner-kind");
        }
        if (birth == null || !birth.equals(born.birth()) || !before.identity().equals(current.receipt().identity())
                || !before.journalId().equals(index.journalId())) throw invalid("changing-owner-identity");
        return new ChangingAuthority(before, birth);
    }

    private static void requirePreflightAuthority(FoodTransactionJournalIndex index, PreflightBaseline preflight) {
        var baseline = preflight.forcedBaseline(); var id = baseline.receipt().identity().endpointId();
        var current = index.endpoint(id); var born = index.birth(id); var route = index.routeHead(id);
        if (current == null || current.activeTransaction() != null || current.historical()
                || !current.receipt().equals(baseline.receipt()) || !FoodSourceScatterPlan.same(current.image(), baseline.image())
                || baseline.receipt().requiredWalSequence() > index.sequence()
                || born == null || !born.birth().equals(baseline.birth()) || index.birthExact(baseline.birth()) == null
                || index.birthAbandoned(baseline.birth()) || index.birthReleased(baseline.birth())
                || route == null || !route.rootUuid().equals(id) || !baseline.birth().equals(route.birth())
                || !route.route().equals(preflight.route()) || index.death(id) != null
                || index.migrationActive(id) || index.markerRetirementActive(id) || index.childPickupTargetLocked(id)
                || FoodSealedFinancialParent.resolve(index, preflight.heldBefore()).isEmpty()) throw invalid("preflight-current-authority");
        var before = index.knownHeads().get(preflight.heldBefore().headHash());
        if (before == null || !before.receipt().equals(preflight.heldBefore())) throw invalid("preflight-held-parent");
    }

    public static View freeze(FoodTransactionJournalIndex index) {
        Objects.requireNonNull(index);
        var registered = new ArrayList<FoodScatterGroupProjection.Member>();
        var operations = new LinkedHashMap<UUID, Operation>(); var absent = new HashSet<UUID>();
        for (var scatter : index.scatters().values()) {
            var plan = scatter.plan();
            if (!index.journalId().equals(plan.sourceBefore().journalId())
                    || !plan.headHash().equals(scatter.prepared().planHash())) throw invalid("scatter-journal-plan");
            if (scatter.reconcile() != null) scatter.reconcile().requirePlan(plan);
            if (scatter.seal() != null && (!scatter.seal().planHash().equals(plan.headHash())
                    || !scatter.seal().operationId().equals(plan.operationId()))) throw invalid("scatter-seal");
            var live = new ArrayList<FoodScatterGroupProjection.Member>(); var terminal = new HashSet<UUID>();
            var active = new LinkedHashMap<UUID, UUID>(); var targets = new ArrayList<TargetObligation>();
            for (var c : plan.children()) {
                var ref = index.scatterChild(c.childUuid()); var authority = index.effectiveChildHead(c.childUuid());
                if (ref == null || authority == null || !ref.operationId().equals(plan.operationId())
                        || ref.ordinal() != c.ledgerOrdinal() || !ref.incarnation().equals(c.incarnation())
                        || !authority.original().finalOrigin().equals(c.finalOrigin())) throw invalid("child-lineage");
                var member = new FoodScatterGroupProjection.Member(c.provisionalOrigin(), c.finalOrigin(), c.finalReceipt(), c.image());
                registered.add(member);
                boolean retained = c.spawned() && (scatter.reconcile() == null || scatter.reconcile().retained().contains(c.ledgerOrdinal()));
                var pickup = index.latestChildPickup(c.childUuid());
                if (pickup != null && (!retained || scatter.seal() == null
                        || !pickup.plan().originalOrigin().equals(c.finalOrigin())
                        || !pickup.plan().sourceBefore().equals(c.finalReceipt()))) throw invalid("pickup-original");
                if (!retained) { terminal.add(c.childUuid()); continue; }
                if (authority.state() == FoodTransactionJournalIndex.ChildAuthorityState.TRANSFERRED) {
                    if (pickup == null || pickup.active() || !authority.targetFinal().equals(pickup.seal().targetAfter())) throw invalid("transfer-seal");
                    terminal.add(c.childUuid());
                    var target = new TargetObligation(c.childUuid(), pickup.plan().transactionId(), pickup.plan().targetBirth(), pickup.seal().targetAfter());
                    targets.add(target);
                    var death = index.death(target.birth().identity().endpointId());
                    if (death != null && death.seal() != null) {
                        target.sealedDeath(index);
                        absent.add(target.birth().identity().endpointId());
                    }
                } else if (authority.state() == FoodTransactionJournalIndex.ChildAuthorityState.IN_PICKUP) {
                    if (pickup == null || !pickup.active()) throw invalid("pickup-active");
                    active.put(c.childUuid(), pickup.plan().transactionId());
                } else if (authority.state() == FoodTransactionJournalIndex.ChildAuthorityState.DESTROYED) {
                    if (pickup == null || pickup.active() || pickup.death() == null || pickup.death().seal() == null
                            || pickup.death().plan().sourceRetained()) throw invalid("destroyed-seal");
                    terminal.add(c.childUuid());
                } else if (authority.state() == FoodTransactionJournalIndex.ChildAuthorityState.ORIGINAL) live.add(member);
                else throw invalid("retained-state");
            }
            // A fixed cancellation decision is not yet actual absence. The
            // active scatter owner must validate its own cancellation stage.
            if (scatter.seal() != null) absent.addAll(terminal);
            operations.put(plan.operationId(), new Operation(plan.operationId(), plan.headHash(), scatter.seal() == null ? null : scatter.seal().headHash(), new FoodScatterGroupProjection.Scope(live), terminal, active, targets));
        }
        // All historical dead targets remain tombstones even after a cancelled
        // source is legitimately picked up by a new target/transaction.
        for (var pickup : index.childPickups().values()) if (pickup.death() != null && pickup.death().seal() != null) {
            var death=pickup.death(); var endpoint=index.endpoint(pickup.plan().targetUuid());
            if (!index.journalId().equals(death.plan().journalId())
                    || !death.plan().targetBirth().equals(pickup.plan().targetBirth())
                    || endpoint==null || !endpoint.receipt().equals(death.plan().targetDestroyed())
                    || !FoodSourceScatterPlan.same(endpoint.image(),death.plan().targetImage())) throw invalid("death-terminal-head");
            absent.add(pickup.plan().targetUuid());
        }
        return new View(index, new FoodScatterGroupProjection.Scope(registered), operations, absent);
    }

    private static void requireDescendant(FoodTransactionJournalIndex index, FoodEndpointReceipt current, FoodEndpointReceipt ancestor) {
        var seen = new HashSet<String>();
        while (!current.equals(ancestor)) {
            if (!seen.add(current.headHash()) || seen.size() > index.knownHeads().size()) throw invalid("target-chain");
            var previous = index.knownHeads().get(current.parentHash());
            if (previous == null || !current.isSuccessorOf(previous.receipt())) throw invalid("target-chain");
            current = previous.receipt();
        }
    }
    private static IllegalArgumentException invalid(String reason) { return new IllegalArgumentException("food-scatter-child-authority-" + reason); }
}
