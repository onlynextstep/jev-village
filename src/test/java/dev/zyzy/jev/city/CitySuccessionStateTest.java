package dev.zyzy.jev.city;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CitySuccessionStateTest {
    @Test void onlyEnabledConfirmedLeaderDeathCreatesVacancyAndNormalSaveRetainsPublicProposalNotConsent() {
        var s=new CityRegistryState();var c=s.create("C",new BlockPos(0,64,0),32,"plains",false);
        var old=UUID.randomUUID();var next=UUID.randomUUID();s.recruit("C",old,c.center());s.recruit("C",next,c.center());s.leader("C",old);
        s.foodEnabled("C",true);s.publishPublicPoint("C",10,true);
        assertFalse(s.succession(c.id()).enabled());s.configureSuccession("C",true);
        s.died(next,20);assertNull(s.succession(c.id()).vacancy());
        s.recruit("C",UUID.randomUUID(),c.center());s.died(old,30);
        var vacancy=s.succession(c.id()).vacancy();assertNotNull(vacancy);assertEquals(old,vacancy.former());assertNull(s.find("C").leader());
        var candidate=s.find("C").residents().entrySet().stream().filter(e->e.getValue()).findFirst().orElseThrow().getKey();
        var n=s.nominateSuccessor(c.id(),vacancy.id(),candidate,1,31);
        var saved=CityRegistryState.fromNbt(s.writeNbt(new NbtCompound(),null),null);
        assertEquals(c.id(),saved.find("C").id());assertEquals(n,saved.succession(c.id()).nomination());
        assertNull(saved.find("C").leader());
        saved.finishSuccession(c.id(),n.id(),"DECLINED",40);
        assertNull(saved.succession(c.id()).nomination());assertNotNull(saved.succession(c.id()).vacancy());
        assertNull(saved.find("C").leader());
        var legacy=new CityRegistryState();var lc=legacy.create("L",c.center(),32,"plains",false);
        legacy.recruit("L",old,c.center());legacy.leader("L",old);legacy.died(old,50);
        assertNull(legacy.succession(lc.id()).vacancy());
    }
}
