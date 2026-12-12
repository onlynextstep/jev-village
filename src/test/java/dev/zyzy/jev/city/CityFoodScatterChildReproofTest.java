package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import java.util.*;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Tests the owner gate's route/key/ACK boundaries, not native IO or a game.
 * Actual native payload, codec and replay tests remain in the reproof suite. */
class CityFoodScatterChildReproofTest {
    private static final FoodEndpointSaveWitness.Route A=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
    private static final FoodEndpointSaveWitness.Route B=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private static final UUID SESSION=UUID.randomUUID(),WORKER=UUID.randomUUID();
    private static final FoodScatterChildReproofRecords.Role SOURCE=FoodScatterChildReproofRecords.Role.SOURCE_ABSENCE;
    private static final FoodScatterChildReproofRecords.Role TARGET=FoodScatterChildReproofRecords.Role.TARGET_CURRENT;
    private static FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route,long sequence,long forced){
        return new FoodScatterSaveEvidence.CaptureKey(SESSION,WORKER,route,sequence,OrderedSaveAdmission.Kind.SNAPSHOT,1,"a".repeat(64),"b".repeat(64),forced);
    }
    @Test void sharedNativeCaptureWaitsForBothIndependentForcedRoles(){
        var key=key(A,10,20);
        assertFalse(CityFoodScatterChildReproof.requiredRolesPresent(A,A,key,Map.of(key,Map.of(SOURCE,"ack"))));
        assertFalse(CityFoodScatterChildReproof.requiredRolesPresent(A,A,key,Map.of(key,Map.of(TARGET,"ack"))));
        assertTrue(CityFoodScatterChildReproof.requiredRolesPresent(A,A,key,Map.of(key,Map.of(SOURCE,"ack",TARGET,"ack"))));
    }
    @Test void separateNativeRoutesDoNotWaitOnTheOtherRouteRole(){
        var source=key(A,10,20);var target=key(B,11,20);
        var claims=Map.of(source,Map.of(SOURCE,"ack"),target,Map.of(TARGET,"ack"));
        assertTrue(CityFoodScatterChildReproof.requiredRolesPresent(A,B,source,claims));
        assertTrue(CityFoodScatterChildReproof.requiredRolesPresent(A,B,target,claims));
        assertFalse(CityFoodScatterChildReproof.requiredRolesPresent(A,B,source,Map.of(source,Map.of(TARGET,"ack"))));
    }
    @Test void sameBytesOtherCaptureOrAlteredWatermarkNeverBorrowsAnIntent(){
        var original=key(A,10,20);var claims=Map.of(original,Map.of(SOURCE,"ack",TARGET,"ack"));
        assertFalse(CityFoodScatterChildReproof.requiredRolesPresent(A,A,key(A,11,20),claims));
        assertFalse(CityFoodScatterChildReproof.requiredRolesPresent(A,A,key(A,10,21),claims));
        assertEquals(20,original.forcedJournalSequence());assertEquals(10,original.captureSequence());
    }
    @Test void closingCutIncludesItsHeldPrefixAndExcludesPostCutSaves(){
        var cuts=Map.of(A,10L,B,21L);
        assertTrue(CityFoodScatterChildReproof.insideClosingCut(key(A,9,20),cuts));
        assertTrue(CityFoodScatterChildReproof.insideClosingCut(key(A,10,20),cuts));
        assertFalse(CityFoodScatterChildReproof.insideClosingCut(key(A,11,20),cuts));
        assertTrue(CityFoodScatterChildReproof.insideClosingCut(key(B,21,20),cuts));
        assertFalse(CityFoodScatterChildReproof.insideClosingCut(key(B,22,20),cuts));
    }
    @Test void missingRouteCannotJoinAnAlreadyClosedRound(){
        assertFalse(CityFoodScatterChildReproof.insideClosingCut(key(B,1,20),Map.of(A,10L)));
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.roles(A,A,B));
    }
    private static NbtCompound live(UUID target){var n=new NbtCompound();n.putUuid("UUID",target);n.putString("id","minecraft:villager");n.putFloat("Health",20);n.putShort("DeathTime",(short)0);return n;}
    private static byte[] raw(NbtCompound... nodes)throws java.io.IOException{var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});var list=new NbtList();for(var n:nodes)list.add(n);root.put("Entities",list);var bytes=new java.io.ByteArrayOutputStream();NbtIo.writeUnsafe(root,new java.io.DataOutputStream(bytes));return bytes.toByteArray();}
    @Test void prefixRequiresTheActualTopLevelLivingVillagerWithExactNativeTypes()throws Exception{
        var id=UUID.randomUUID();var node=live(id);
        assertDoesNotThrow(()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
        node.putShort("Health",(short)20);
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
        node.putFloat("Health",Float.NaN);
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
        node.putFloat("Health",20);node.putInt("DeathTime",0);
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
    }
    @Test void prefixCannotBorrowPassengersDuplicateUuidOrOtherRootKind()throws Exception{
        var id=UUID.randomUUID();var node=live(id);node.put("Passengers",new NbtList());
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
        node.remove("Passengers");
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node,node.copy()),id));
        node.putString("id","minecraft:zombie");
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(node),id));
        var root=live(UUID.randomUUID());var passengers=new NbtList();passengers.add(live(id));root.put("Passengers",passengers);
        assertThrows(IllegalStateException.class,()->CityFoodScatterChildReproof.requireLiveTargetRoot(raw(root),id));
    }
}
