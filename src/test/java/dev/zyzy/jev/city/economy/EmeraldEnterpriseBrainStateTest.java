package dev.zyzy.jev.city.economy;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldEnterpriseBrainStateTest {
    @Test void explicitOwnerReopenPermissionSurvivesNormalNbtWithoutInventingLegacyPermission() {
        var s=new EmeraldEnterpriseBrainState();UUID farm=UUID.randomUUID(),owner=UUID.randomUUID(),job=UUID.randomUUID();
        s.defer(farm,1200);s.employment(farm,true);s.inquiries(farm,true);s.paidJob(job);
        var original=s.writeNbt(new NbtCompound(),null);
        var permissions=new net.minecraft.nbt.NbtList();var row=new NbtCompound();
        row.putUuid("enterprise",farm);row.putUuid("owner",owner);row.putLong("version",2);permissions.add(row);
        var saved=original.copy();saved.put("ownerReopen",permissions);
        var restored=EmeraldEnterpriseBrainState.fromNbt(saved,null);
        var roundTrip=restored.writeNbt(new NbtCompound(),null);
        assertEquals(permissions,roundTrip.getList("ownerReopen",net.minecraft.nbt.NbtElement.COMPOUND_TYPE));
        assertEquals(1200,restored.next(farm));assertTrue(restored.employment(farm));assertTrue(restored.inquiries(farm));assertTrue(restored.paid(job));
        var legacy=EmeraldEnterpriseBrainState.fromNbt(original,null).writeNbt(new NbtCompound(),null);
        assertTrue(legacy.getList("ownerReopen",net.minecraft.nbt.NbtElement.COMPOUND_TYPE).isEmpty(),"Missing old metadata grants no reopen permission");
    }
    @Test void normalReloadKeepsCooldownEmploymentWageReceiptsAndChoices() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();
        s.defer(e,1200);s.employment(e,true);s.paidJob(job);s.event(50,e,actor,"INVEST_2","transferred","jev-1.13.0");
        var restored=EmeraldEnterpriseBrainState.fromNbt(s.writeNbt(new NbtCompound(),null),null);
        assertEquals(1200,restored.next(e));assertTrue(restored.employment(e));assertTrue(restored.paid(job));assertEquals(s.events(),restored.events());
    }
    @Test void finiteDecisionHistoryDoesNotEvictRecentWageReceipts() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();s.paidJob(job);
        for(int i=0;i<90;i++)s.event(i,e,actor,"WAIT","selected","jev-1.13.0");
        assertEquals(64,s.events().size());assertEquals(26,s.events().getFirst().tick());assertTrue(s.paid(job));
    }
    @Test void normalReloadKeepsExplicitInquiriesAndBoundedOptInDoesNotEraseOtherState() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();
        assertFalse(s.inquiries(e));s.defer(e,1200);s.employment(e,true);s.paidJob(job);
        s.event(50,e,actor,"HOLD","selected","jev-1.13.0");s.inquiries(e,true);
        var saved=s.writeNbt(new NbtCompound(),null);assertEquals(3,saved.getInt("schema"));
        var restored=EmeraldEnterpriseBrainState.fromNbt(saved,null);
        assertTrue(restored.inquiries(e));assertFalse(restored.inquiries(actor));
        assertEquals(1200,restored.next(e));assertTrue(restored.employment(e));assertTrue(restored.paid(job));assertEquals(s.events(),restored.events());
        restored.inquiries(e,false);
        assertFalse(EmeraldEnterpriseBrainState.fromNbt(restored.writeNbt(new NbtCompound(),null),null).inquiries(e));
        for(int i=0;i<128;i++)restored.inquiries(new UUID(40,i),true);
        var full=restored.writeNbt(new NbtCompound(),null);
        assertThrows(IllegalArgumentException.class,()->restored.inquiries(e,true));
        assertEquals(full,restored.writeNbt(new NbtCompound(),null));assertTrue(restored.paid(job));
        restored.inquiries(new UUID(40,0),true);
        assertEquals(128,restored.writeNbt(new NbtCompound(),null).getList("inquiries",11).size());
    }
    @Test void schemaOneReloadKeepsExistingHistoryAndLeavesInquiriesOff() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();
        s.defer(e,1200);s.employment(e,true);s.paidJob(job);s.event(50,e,actor,"INVEST_2","transferred","jev-1.13.0");
        var old=s.writeNbt(new NbtCompound(),null);old.putInt("schema",1);old.remove("inquiries");old.remove("plans");
        var restored=EmeraldEnterpriseBrainState.fromNbt(old,null);
        assertFalse(restored.inquiries(e));assertFalse(restored.inquiries(actor));
        assertEquals(1200,restored.next(e));assertTrue(restored.employment(e));assertTrue(restored.paid(job));assertEquals(s.events(),restored.events());
        var upgraded=restored.writeNbt(new NbtCompound(),null);assertEquals(3,upgraded.getInt("schema"));
        assertTrue(upgraded.getList("inquiries",11).isEmpty());
        assertNull(restored.plan(e));assertTrue(restored.plans().isEmpty());assertTrue(upgraded.getList("plans",10).isEmpty());
        for(String key:List.of("next","employment","paid","events"))assertEquals(old.get(key),upgraded.get(key));
        var reloaded=EmeraldEnterpriseBrainState.fromNbt(upgraded,null);
        assertFalse(reloaded.inquiries(e));assertTrue(reloaded.paid(job));assertEquals(s.events(),reloaded.events());
    }
    @Test void normalSaveKeepsModelPlanAndChangingOrClearingItDoesNotExecuteBusiness() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();
        s.defer(e,1200);s.employment(e,true);s.inquiries(e,true);s.paidJob(job);s.event(20,e,actor,"HOLD","selected","jev-1.13.0");
        var first=new EmeraldEnterpriseBrainState.Plan(actor,4,EmeraldEnterpriseGoal.OWN_FOOD,30,"jev-1.13.0");s.plan(e,first);
        var snapshot=s.plans();assertEquals(first,snapshot.get(e));
        assertThrows(UnsupportedOperationException.class,()->snapshot.clear());
        var next=new EmeraldEnterpriseBrainState.Plan(actor,4,EmeraldEnterpriseGoal.WIND_DOWN,60,"jev-1.13.0");s.plan(e,next);
        assertEquals(first,snapshot.get(e),"previous async observations must remain stable");
        var saved=s.writeNbt(new NbtCompound(),null);var restored=EmeraldEnterpriseBrainState.fromNbt(saved,null);
        assertEquals(next,restored.plan(e));assertEquals(saved,restored.writeNbt(new NbtCompound(),null));
        assertEquals(1200,restored.next(e));assertTrue(restored.employment(e));assertTrue(restored.inquiries(e));assertTrue(restored.paid(job));
        assertEquals(s.events(),restored.events(),"recording a preference must not synthesize an action receipt");
        restored.clearPlan(e);assertNull(restored.plan(e));assertTrue(restored.plans().isEmpty());
        assertTrue(EmeraldEnterpriseBrainState.fromNbt(restored.writeNbt(new NbtCompound(),null),null).plans().isEmpty());
        assertTrue(restored.employment(e));assertTrue(restored.inquiries(e));assertTrue(restored.paid(job));
    }
    @Test void schemaTwoPreservesEveryExistingFieldAndDoesNotInventAModelPlan() {
        var s=new EmeraldEnterpriseBrainState();UUID e=UUID.randomUUID(),actor=UUID.randomUUID(),job=UUID.randomUUID();
        s.defer(e,1200);s.employment(e,true);s.inquiries(e,true);s.paidJob(job);s.event(50,e,actor,"TAKE_FOOD_2","transferred","jev-1.13.0");
        var old=s.writeNbt(new NbtCompound(),null);old.putInt("schema",2);old.remove("plans");
        var restored=EmeraldEnterpriseBrainState.fromNbt(old,null);assertNull(restored.plan(e));assertTrue(restored.plans().isEmpty());
        assertTrue(restored.inquiries(e));var upgraded=restored.writeNbt(new NbtCompound(),null);
        for(String key:List.of("next","employment","inquiries","paid","events"))assertEquals(old.get(key),upgraded.get(key));
        assertEquals(3,upgraded.getInt("schema"));assertTrue(upgraded.getList("plans",10).isEmpty());
    }
    @Test void boundedPlanChangesAndMalformedNewRowsRejectWithoutChangingOtherState() {
        var s=new EmeraldEnterpriseBrainState();UUID actor=UUID.randomUUID(),job=UUID.randomUUID();s.paidJob(job);
        var plan=new EmeraldEnterpriseBrainState.Plan(actor,1,EmeraldEnterpriseGoal.NO_PLAN,0,"jev");
        for(int i=0;i<128;i++)s.plan(new UUID(70,i),plan);
        var full=s.writeNbt(new NbtCompound(),null);
        assertThrows(IllegalArgumentException.class,()->s.plan(new UUID(70,128),plan));assertEquals(full,s.writeNbt(new NbtCompound(),null));
        s.plan(new UUID(70,0),plan);assertEquals(128,s.plans().size());assertTrue(s.paid(job));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(null,1,EmeraldEnterpriseGoal.NO_PLAN,0,"jev"));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(actor,0,EmeraldEnterpriseGoal.NO_PLAN,0,"jev"));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(actor,1,null,0,"jev"));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(actor,1,EmeraldEnterpriseGoal.NO_PLAN,-1,"jev"));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(actor,1,EmeraldEnterpriseGoal.NO_PLAN,0," "));
        assertThrows(IllegalArgumentException.class,()->new EmeraldEnterpriseBrainState.Plan(actor,1,EmeraldEnterpriseGoal.NO_PLAN,0,"x".repeat(129)));
        var base=new EmeraldEnterpriseBrainState();base.plan(new UUID(70,0),plan);var saved=base.writeNbt(new NbtCompound(),null);
        var missing=saved.copy();missing.remove("plans");assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseBrainState.fromNbt(missing,null));
        var duplicate=saved.copy();var rows=duplicate.getList("plans",10);rows.add(rows.getCompound(0).copy());
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseBrainState.fromNbt(duplicate,null));
        var oversized=full.copy();var many=oversized.getList("plans",10);many.add(many.getCompound(0).copy());
        assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseBrainState.fromNbt(oversized,null));
        for(String defect:List.of("actor","version","goal","tick","provider")) {
            var damaged=saved.copy();var row=damaged.getList("plans",10).getCompound(0);
            switch(defect) {
                case "actor" -> row.putString("actor","not-a-uuid");
                case "version" -> row.putInt("version",1);
                case "goal" -> row.putString("goal","AUTOMATIC_SPENDING");
                case "tick" -> row.putLong("tick",-1);
                case "provider" -> row.putString("provider","");
            }
            assertThrows(IllegalArgumentException.class,()->EmeraldEnterpriseBrainState.fromNbt(damaged,null));
        }
        assertEquals(saved,base.writeNbt(new NbtCompound(),null));assertEquals(full,s.writeNbt(new NbtCompound(),null));
    }
}
