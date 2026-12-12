package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/** Normal-save preferences, owner reopening permissions, cooldowns and wage receipts; never cash. */
public final class EmeraldEnterpriseBrainState extends PersistentState {
    private static final String ID="jev_emerald_enterprise_brain_v1";
    private static final Type<EmeraldEnterpriseBrainState> TYPE=new Type<>(EmeraldEnterpriseBrainState::new,
            EmeraldEnterpriseBrainState::fromNbt,DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<UUID,Long> next=new LinkedHashMap<>();
    private final Set<UUID> employment=new HashSet<>();
    private final Set<UUID> inquiries=new HashSet<>();
    private final LinkedHashSet<UUID> paid=new LinkedHashSet<>();
    private final ArrayDeque<Event> events=new ArrayDeque<>();
    // Only live pending decisions can append after clipping; pending is never replayed on reload.
    private record Round(UUID enterprise,UUID actor,long tick) {}
    private final LinkedHashSet<Round> clippedRounds=new LinkedHashSet<>();
    private long clippedThrough=Long.MIN_VALUE;
    private final Map<UUID,Plan> plans=new LinkedHashMap<>();
    private record OwnerReopen(UUID owner,long version) {
        private OwnerReopen {Objects.requireNonNull(owner);if(version<1)throw new IllegalArgumentException("enterprise-reopen-version");}
    }
    private final Map<UUID,OwnerReopen> ownerReopen=new LinkedHashMap<>();
    private final Map<UUID,OwnerReopen> firstOpen=new LinkedHashMap<>();
    void checkFirstOpenCapacity(EmeraldEnterpriseState.Enterprise created){
        if(created.enabled()||created.version()!=1||!created.ownerId().equals(created.operatorId())
                ||firstOpen.containsKey(created.id())||firstOpen.size()>=EmeraldEnterpriseState.MAX_ENTERPRISES)
            throw new IllegalArgumentException("enterprise-first-open-capacity-or-definition");
    }
    void allowFirstOpen(EmeraldEnterpriseState.Enterprise created){
        firstOpen.put(created.id(),new OwnerReopen(created.ownerId(),created.version()));markDirty();
    }
    boolean mayFirstOpen(EmeraldEnterpriseState.Enterprise created,UUID actor){
        return !created.enabled()&&created.ownerId().equals(actor)&&created.operatorId().equals(actor)
                &&new OwnerReopen(actor,created.version()).equals(firstOpen.get(created.id()));
    }
    void revokeFirstOpen(UUID id){if(firstOpen.remove(id)!=null)markDirty();}
    void allowOwnerReopen(EmeraldEnterpriseState.Enterprise stopped,UUID actor){
        if(stopped.enabled()||!stopped.ownerId().equals(actor))throw new IllegalArgumentException("enterprise-owner-stop-required");
        if(ownerReopen.size()>=EmeraldEnterpriseState.MAX_ENTERPRISES&&!ownerReopen.containsKey(stopped.id()))
            throw new IllegalArgumentException("enterprise-reopen-capacity");
        ownerReopen.put(stopped.id(),new OwnerReopen(actor,stopped.version()));markDirty();
    }
    boolean mayOwnerReopen(EmeraldEnterpriseState.Enterprise stopped,UUID actor){
        return !stopped.enabled()&&stopped.ownerId().equals(actor)
                &&new OwnerReopen(actor,stopped.version()).equals(ownerReopen.get(stopped.id()));
    }
    void revokeOwnerReopen(UUID id){if(ownerReopen.remove(id)!=null)markDirty();}
    private final Map<UUID,String> procurementFacts=new LinkedHashMap<>();
    String procurementFacts(UUID enterprise){return procurementFacts.get(enterprise);}
    void procurementFacts(UUID enterprise,String facts){
        if(facts==null||facts.length()>4096||procurementFacts.size()>=128&&!procurementFacts.containsKey(enterprise))throw new IllegalArgumentException("enterprise-procurement-facts");
        procurementFacts.put(enterprise,facts);markDirty();
    }
    public record Event(long tick,UUID enterprise,UUID actor,String choice,String result,String provider,Long roundTick) {
        public Event(long tick,UUID enterprise,UUID actor,String choice,String result,String provider){this(tick,enterprise,actor,choice,result,provider,null);}
        public Event{if(roundTick!=null&&(roundTick<0||roundTick>tick))throw new IllegalArgumentException("enterprise-invalid-round-tick");}
    }
    public record Plan(UUID actor,long version,EmeraldEnterpriseGoal goal,long tick,String provider) {
        public Plan {
            if(actor==null||version<1||goal==null||tick<0||provider==null||provider.isBlank()||provider.length()>128)
                throw new IllegalArgumentException("enterprise-invalid-plan");
        }
    }
    public static EmeraldEnterpriseBrainState lookup(ServerWorld world){return world.getPersistentStateManager().get(TYPE,ID);}
    public static EmeraldEnterpriseBrainState get(ServerWorld world){return world.getPersistentStateManager().getOrCreate(TYPE,ID);}
    public long next(UUID id){return next.getOrDefault(id,0L);}
    public void defer(UUID id,long tick){if(!deferIfCapacity(id,tick))throw new IllegalArgumentException("enterprise-cooldown-capacity");}
    boolean deferIfCapacity(UUID id,long tick){
        if(tick<0)throw new IllegalArgumentException("enterprise-cooldown-capacity");
        if(next.size()>=128&&!next.containsKey(id))return false;
        next.put(id,tick);markDirty();return true;
    }
    void forgetFoundingDecision(UUID id){if(next.remove(id)!=null)markDirty();}
    public void employment(UUID id,boolean on){if(on)employment.add(id);else employment.remove(id);markDirty();}
    public boolean employment(UUID id){return employment.contains(id);}
    public void inquiries(UUID id,boolean on){
        Objects.requireNonNull(id);
        if(on){if(inquiries.size()>=128&&!inquiries.contains(id))throw new IllegalArgumentException("enterprise-inquiries-capacity");inquiries.add(id);}
        else inquiries.remove(id);
        markDirty();
    }
    public boolean inquiries(UUID id){return inquiries.contains(id);}
    public Plan plan(UUID id){return plans.get(id);}
    public void plan(UUID id,Plan plan){
        Objects.requireNonNull(id);Objects.requireNonNull(plan);
        if(plans.size()>=128&&!plans.containsKey(id))throw new IllegalArgumentException("enterprise-plans-capacity");
        plans.put(id,plan);markDirty();
    }
    public void clearPlan(UUID id){Objects.requireNonNull(id);if(plans.remove(id)!=null)markDirty();}
    public Map<UUID,Plan> plans(){return Map.copyOf(plans);}
    public boolean paid(UUID job){return paid.contains(job);}
    public void paidJob(UUID job){paid.add(job);while(paid.size()>128)paid.remove(paid.iterator().next());markDirty();}
    public void event(long tick,UUID id,UUID actor,String choice,String result,String provider){
        append(new Event(tick,id,actor,choice,result,provider));
    }
    void roundEvent(long roundTick,long tick,UUID id,UUID actor,String choice,String result,String provider){
        append(new Event(tick,id,actor,choice,result,provider,roundTick));
    }
    private void append(Event event){
        if(event.roundTick()!=null&&(event.roundTick()<=clippedThrough||clippedRounds.contains(round(event))))return;
        events.addLast(event);trim();markDirty();
    }
    private static Round round(Event event){return new Round(event.enterprise(),event.actor(),event.roundTick());}
    private void trim(){while(events.size()>64){var first=events.removeFirst();
        if(first.roundTick()!=null){var clipped=round(first);clippedRounds.add(clipped);
            if(clippedRounds.size()>64){clippedThrough=Math.max(clippedThrough,clippedRounds.iterator().next().tick());
                clippedRounds.removeIf(r->r.tick()<=clippedThrough);}
            events.removeIf(e->e.roundTick()!=null&&(e.roundTick()<=clippedThrough||round(e).equals(clipped)));}}}
    public List<Event> events(){return List.copyOf(events);}
    void marketEvent(long openedTick,UUID enterprise,UUID actor,UUID negotiation,String encoded){
        String choice="MARKET:"+negotiation;var updated=new Event(openedTick,enterprise,actor,choice,encoded,"jev-market-facts");
        var rows=new ArrayList<>(events);int index=-1;
        for(int i=0;i<rows.size();i++)if(rows.get(i).enterprise().equals(enterprise)&&rows.get(i).actor().equals(actor)
                &&rows.get(i).choice().equals(choice)){index=i;break;}
        if(index>=0)rows.set(index,updated);else rows.add(updated);
        events.clear();events.addAll(rows);trim();markDirty();
    }
    static EmeraldEnterpriseBrainState fromNbt(NbtCompound n,RegistryWrapper.WrapperLookup ignored){
        int schema=n.getInt("schema");if(schema!=1&&schema!=2&&schema!=3)throw new IllegalArgumentException("enterprise-brain-schema");
        var s=new EmeraldEnterpriseBrainState();var due=n.getList("next",NbtElement.COMPOUND_TYPE);
        if(n.contains("firstOpen")){
            if(!n.contains("firstOpen",NbtElement.LIST_TYPE))throw new IllegalArgumentException("enterprise-first-open-list");
            var permissions=(NbtList)n.get("firstOpen");
            if(permissions.size()>EmeraldEnterpriseState.MAX_ENTERPRISES||!permissions.isEmpty()&&permissions.getHeldType()!=NbtElement.COMPOUND_TYPE)
                throw new IllegalArgumentException("enterprise-first-open-capacity-or-type");
            for(var value:permissions){var row=(NbtCompound)value;
                if(!row.getKeys().equals(Set.of("enterprise","owner","version"))||!row.containsUuid("enterprise")
                        ||!row.containsUuid("owner")||!row.contains("version",NbtElement.LONG_TYPE)||row.getLong("version")!=1)
                    throw new IllegalArgumentException("enterprise-first-open-row");
                if(s.firstOpen.putIfAbsent(row.getUuid("enterprise"),new OwnerReopen(row.getUuid("owner"),row.getLong("version")))!=null)
                    throw new IllegalArgumentException("enterprise-first-open-duplicate");
            }
        }
        if(n.contains("ownerReopen")){
            if(!n.contains("ownerReopen",NbtElement.LIST_TYPE))throw new IllegalArgumentException("enterprise-reopen-list");
            var permissions=(NbtList)n.get("ownerReopen");
            if(permissions.size()>EmeraldEnterpriseState.MAX_ENTERPRISES||!permissions.isEmpty()&&permissions.getHeldType()!=NbtElement.COMPOUND_TYPE)
                throw new IllegalArgumentException("enterprise-reopen-capacity-or-type");
            for(var value:permissions){var row=(NbtCompound)value;
                if(!row.getKeys().equals(Set.of("enterprise","owner","version"))
                        ||!row.containsUuid("enterprise")||!row.containsUuid("owner")||!row.contains("version",NbtElement.LONG_TYPE))
                    throw new IllegalArgumentException("enterprise-reopen-row");
                if(s.ownerReopen.putIfAbsent(row.getUuid("enterprise"),new OwnerReopen(row.getUuid("owner"),row.getLong("version")))!=null)
                    throw new IllegalArgumentException("enterprise-reopen-duplicate");
            }
        }
        if(n.contains("procurementFacts")){
            if(!n.contains("procurementFacts",NbtElement.LIST_TYPE))throw new IllegalArgumentException("enterprise-procurement-facts");
            var facts=n.getList("procurementFacts",NbtElement.COMPOUND_TYPE);if(facts.size()>128)throw new IllegalArgumentException("enterprise-procurement-facts");
            for(var value:facts){var row=(NbtCompound)value;s.procurementFacts(row.getUuid("enterprise"),row.getString("facts"));}
        }
        var jobs=n.getList("paid",NbtElement.INT_ARRAY_TYPE);var enabled=n.getList("employment",NbtElement.INT_ARRAY_TYPE);
        var rows=n.getList("events",NbtElement.COMPOUND_TYPE);
        if(due.size()>128||jobs.size()>128||enabled.size()>128||rows.size()>64)throw new IllegalArgumentException("enterprise-brain-capacity");
        for(var v:due){var r=(NbtCompound)v;s.defer(r.getUuid("id"),r.getLong("tick"));}
        for(var v:jobs)s.paid.add(NbtHelper.toUuid(v));for(var v:enabled)s.employment.add(NbtHelper.toUuid(v));
        if(schema>=2){
            if(!n.contains("inquiries",NbtElement.LIST_TYPE))throw new IllegalArgumentException("enterprise-inquiries-list");
            var optedIn=(NbtList)n.get("inquiries");
            if(optedIn.size()>128||!optedIn.isEmpty()&&optedIn.getHeldType()!=NbtElement.INT_ARRAY_TYPE)
                throw new IllegalArgumentException("enterprise-inquiries-capacity-or-type");
            for(var v:optedIn)s.inquiries(NbtHelper.toUuid(v),true);
        }
        for(var v:rows){var r=(NbtCompound)v;
            if(r.contains("roundTick")&&!r.contains("roundTick",NbtElement.LONG_TYPE))throw new IllegalArgumentException("enterprise-invalid-round-tick");
            s.append(new Event(r.getLong("tick"),r.getUuid("enterprise"),r.getUuid("actor"),r.getString("choice"),r.getString("result"),r.getString("provider"),r.contains("roundTick")?r.getLong("roundTick"):null));}
        if(schema==3){
            if(!n.contains("plans",NbtElement.LIST_TYPE))throw new IllegalArgumentException("enterprise-plans-list");
            var planned=(NbtList)n.get("plans");
            if(planned.size()>128||!planned.isEmpty()&&planned.getHeldType()!=NbtElement.COMPOUND_TYPE)
                throw new IllegalArgumentException("enterprise-plans-capacity-or-type");
            for(var v:planned){var r=(NbtCompound)v;
                if(!r.getKeys().equals(Set.of("enterprise","actor","version","goal","tick","provider"))
                        ||!r.contains("enterprise",NbtElement.INT_ARRAY_TYPE)||r.getIntArray("enterprise").length!=4
                        ||!r.contains("actor",NbtElement.INT_ARRAY_TYPE)||r.getIntArray("actor").length!=4
                        ||!r.contains("version",NbtElement.LONG_TYPE)||!r.contains("tick",NbtElement.LONG_TYPE)
                        ||!r.contains("goal",NbtElement.STRING_TYPE)||!r.contains("provider",NbtElement.STRING_TYPE))
                    throw new IllegalArgumentException("enterprise-invalid-plan-row");
                UUID id=r.getUuid("enterprise");
                if(s.plan(id)!=null)throw new IllegalArgumentException("enterprise-duplicate-plan");
                s.plan(id,new Plan(r.getUuid("actor"),r.getLong("version"),EmeraldEnterpriseGoal.valueOf(r.getString("goal")),r.getLong("tick"),r.getString("provider")));
            }
        }
        s.setDirty(false);return s;
    }
    @Override public NbtCompound writeNbt(NbtCompound n,RegistryWrapper.WrapperLookup ignored){
        if(!firstOpen.isEmpty()){
            var permissions=new NbtList();firstOpen.forEach((id,permission)->{var row=new NbtCompound();row.putUuid("enterprise",id);
                row.putUuid("owner",permission.owner());row.putLong("version",permission.version());permissions.add(row);});n.put("firstOpen",permissions);
        }else n.remove("firstOpen");
        if(!ownerReopen.isEmpty()){
            var permissions=new NbtList();ownerReopen.forEach((id,permission)->{var row=new NbtCompound();row.putUuid("enterprise",id);
                row.putUuid("owner",permission.owner());row.putLong("version",permission.version());permissions.add(row);});n.put("ownerReopen",permissions);
        }else n.remove("ownerReopen");
        var checked=new NbtList();procurementFacts.forEach((id,value)->{var row=new NbtCompound();row.putUuid("enterprise",id);row.putString("facts",value);checked.add(row);});n.put("procurementFacts",checked);
        n.putInt("schema",3);var due=new NbtList();next.forEach((id,tick)->{var r=new NbtCompound();r.putUuid("id",id);r.putLong("tick",tick);due.add(r);});n.put("next",due);
        var jobs=new NbtList();paid.forEach(id->jobs.add(NbtHelper.fromUuid(id)));n.put("paid",jobs);
        var enabled=new NbtList();employment.forEach(id->enabled.add(NbtHelper.fromUuid(id)));n.put("employment",enabled);
        var optedIn=new NbtList();inquiries.forEach(id->optedIn.add(NbtHelper.fromUuid(id)));n.put("inquiries",optedIn);
        var rows=new NbtList();for(var e:events){var r=new NbtCompound();r.putLong("tick",e.tick());r.putUuid("enterprise",e.enterprise());r.putUuid("actor",e.actor());r.putString("choice",e.choice());r.putString("result",e.result());r.putString("provider",e.provider());if(e.roundTick()!=null)r.putLong("roundTick",e.roundTick());rows.add(r);}n.put("events",rows);
        var planned=new NbtList();plans.forEach((id,plan)->{var r=new NbtCompound();r.putUuid("enterprise",id);r.putUuid("actor",plan.actor());
            r.putLong("version",plan.version());r.putString("goal",plan.goal().name());r.putLong("tick",plan.tick());r.putString("provider",plan.provider());planned.add(r);});n.put("plans",planned);return n;
    }
}
