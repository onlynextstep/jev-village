package dev.zyzy.jev.city;

import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Public entity-save format: a completed recipe, never a restored task or permission. */
class CityBreadBakingHistoryTest {
    private NbtCompound saved() {
        var nbt = new NbtCompound();
        nbt.putInt("schema", 1); nbt.putString("city", new UUID(1, 2).toString());
        nbt.putLong("workstation", new BlockPos(12, 64, -3).asLong());
        nbt.putLong("tick", 81); nbt.putInt("wheatConsumed", 3); nbt.putInt("breadProduced", 1);
        return nbt;
    }
    @Test void completedRecipeSurvivesEntitySaveWithoutRestoringPermission() {
        var history = CityBreadBakingHistory.fromNbt(saved());
        assertTrue(history.writable()); assertTrue(history.present());
        assertEquals(new UUID(1, 2), history.latest().city());
        assertEquals(new BlockPos(12, 64, -3), history.latest().workstation());
        assertEquals(81, history.latest().tick());
        assertEquals(3, history.latest().wheatConsumed()); assertEquals(1, history.latest().breadProduced());
        assertEquals(saved(), CityBreadBakingHistory.fromNbt(history.toNbt()).toNbt());
        assertFalse(((NbtCompound)history.toNbt()).contains("permission"));
        assertFalse(((NbtCompound)history.toNbt()).contains("pending"));
    }
    @Test void absentOldDataAndMalformedNewDataRemainDistinct() {
        var absent = CityBreadBakingHistory.fromNbt(null);
        assertTrue(absent.writable()); assertFalse(absent.present()); assertNull(absent.latest());
        var bad = saved(); bad.putInt("schema", 2); preserved(bad);
        bad = saved(); bad.putInt("wheatConsumed", 2); preserved(bad);
        bad = saved(); bad.putInt("breadProduced", 2); preserved(bad);
        bad = saved(); bad.putInt("tick", 81); preserved(bad);
        preserved(NbtString.of("original-invalid"));
    }
    private void preserved(NbtElement original) {
        var history = CityBreadBakingHistory.fromNbt(original);
        assertFalse(history.writable()); assertTrue(history.present()); assertNull(history.latest());
        assertEquals(original, history.toNbt());
        assertFalse(history.record(CityBreadBakingHistory.fromNbt(saved()).latest()));
        assertEquals(original, history.toNbt());
    }
    @Test void nextSuccessReplacesOnlyTheHistoricalResult() {
        var history = CityBreadBakingHistory.fromNbt(saved());
        var next = new CityBreadBakingHistory.Receipt(new UUID(3, 4), new BlockPos(8, 65, 2), 99, 3, 1);
        assertTrue(history.record(next));
        assertEquals(next, CityBreadBakingHistory.fromNbt(history.toNbt()).latest());
    }
}
