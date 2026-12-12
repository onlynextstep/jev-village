package dev.zyzy.jev.city;

import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The ordinary entity-NBT boundary, not an alternate implementation of harvesting or inventory transfer. */
class CityCropHarvestHistoryTest {
    private NbtCompound saved() {
        var tag = new NbtCompound();
        tag.putInt("schema", 1); tag.putString("city", new UUID(1, 2).toString());
        tag.putLong("pos", new BlockPos(12, 64, -3).asLong()); tag.putLong("tick", 81);
        tag.putString("crop", "potatoes");
        var gross = new NbtCompound(); gross.putInt("minecraft:potato", 3); gross.putInt("minecraft:poisonous_potato", 1);
        var planted = new NbtCompound(); planted.putInt("minecraft:potato", 1);
        var net = new NbtCompound(); net.putInt("minecraft:potato", 2); net.putInt("minecraft:poisonous_potato", 1);
        tag.put("gross", gross); tag.put("replanted", planted); tag.put("net", net);
        return tag;
    }
    @Test void normalEntityRoundTripKeepsLastActualItemsAndDoesNotRestoreAnOrder() {
        var tag = saved(); var history = CityCropHarvestHistory.fromNbt(tag);
        assertTrue(history.writable()); assertTrue(history.present());
        var receipt = history.latest();
        assertEquals(new UUID(1, 2), receipt.city()); assertEquals(new BlockPos(12, 64, -3), receipt.pos());
        assertEquals(81, receipt.tick()); assertEquals("potatoes", receipt.crop());
        assertEquals(Map.of("minecraft:potato", 3, "minecraft:poisonous_potato", 1), receipt.gross());
        assertEquals(Map.of("minecraft:potato", 1), receipt.replanted());
        assertEquals(Map.of("minecraft:potato", 2, "minecraft:poisonous_potato", 1), receipt.net());
        assertEquals(tag, history.toNbt());
        assertEquals(tag, CityCropHarvestHistory.fromNbt(history.toNbt()).toNbt());
        assertFalse(((NbtCompound)history.toNbt()).contains("permission"));
        assertFalse(((NbtCompound)history.toNbt()).contains("pending"));
    }
    @Test void oldAbsentHistoryStaysAbsentAndMalformedNewHistoryIsUnknownAndPreserved() {
        var absent = CityCropHarvestHistory.fromNbt(null);
        assertTrue(absent.writable()); assertFalse(absent.present()); assertNull(absent.latest());
        var bad = saved(); bad.putInt("schema", 99); assertPreserved(bad);
        bad = saved(); bad.getCompound("net").putInt("minecraft:potato", 3); assertPreserved(bad);
        bad = saved(); bad.getCompound("replanted").putInt("minecraft:potato", 2); assertPreserved(bad);
        bad = saved(); bad.putInt("tick", 81); assertPreserved(bad);
        assertPreserved(NbtString.of("corrupt-original"));
    }
    private void assertPreserved(NbtElement tag) {
        var history = CityCropHarvestHistory.fromNbt(tag);
        assertTrue(history.present()); assertFalse(history.writable()); assertNull(history.latest());
        assertEquals(tag, history.toNbt());
        var good = CityCropHarvestHistory.fromNbt(saved()).latest();
        assertFalse(history.record(good)); assertEquals(tag, history.toNbt());
    }
    @Test void aNewActualResultReplacesOnlyLastHistoryAndRetainsItsOwnDropSeed() {
        var history = CityCropHarvestHistory.fromNbt(saved());
        var actual = new CityCropHarvestHistory.Receipt(new UUID(3, 4), new BlockPos(9, 65, 2), 99,
                "wheat", Map.of("minecraft:wheat", 1, "minecraft:wheat_seeds", 3),
                Map.of("minecraft:wheat_seeds", 1), Map.of("minecraft:wheat", 1, "minecraft:wheat_seeds", 2));
        assertTrue(history.record(actual));
        var restored = CityCropHarvestHistory.fromNbt(history.toNbt());
        assertEquals(actual, restored.latest());
        assertEquals(1, restored.latest().replanted().get("minecraft:wheat_seeds"));
    }
}
