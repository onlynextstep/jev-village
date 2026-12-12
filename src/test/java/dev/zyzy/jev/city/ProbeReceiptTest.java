package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.ProbeReceipt;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProbeReceiptTest {
    private ProbeReceipt initial() {
        return new ProbeReceipt(new UUID(1, 1), new UUID(2, 2), 1, new UUID(3, 3));
    }

    @Test void mergedLaterSnapshotMustContainTheEntireWatchedHistory() {
        var a = initial(); var b = a.append(new UUID(4, 4)); var c = b.append(new UUID(5, 5));
        assertTrue(c.covers(a)); assertTrue(c.covers(b)); assertFalse(a.covers(c));
        var unrelatedHigher = new ProbeReceipt(a.probeId(), a.endpointId(), 3, c.marker(),
                List.of(new ProbeReceipt.Ancestor(1, new UUID(7, 7)),
                        new ProbeReceipt.Ancestor(2, b.marker())));
        assertFalse(unrelatedHigher.covers(a)); assertFalse(unrelatedHigher.covers(b));
        var replaced = new ProbeReceipt(new UUID(8, 8), a.endpointId(), 1, a.marker());
        assertFalse(c.covers(replaced));
        var movedIdentity = new ProbeReceipt(a.probeId(), new UUID(9, 9), 1, a.marker());
        assertFalse(c.covers(movedIdentity));
    }

    @Test void chainCapacityRefusesAppendWithoutEvictingRecoveryEvidence() {
        var first = initial(); var head = first;
        for (int i = 0; i < 16; i++) head = head.append(new UUID(10, i));
        var full = head;
        assertTrue(full.covers(first)); assertEquals(17, full.sequence());
        assertThrows(IllegalArgumentException.class, () -> full.append(new UUID(20, 20)));
        assertTrue(full.covers(first));
    }

    @Test void receiptIsImmutableAndRejectsGapsAndDuplicateMarkers() {
        var first = initial(); var mutable = new ArrayList<ProbeReceipt.Ancestor>();
        mutable.add(new ProbeReceipt.Ancestor(1, first.marker()));
        var second = new ProbeReceipt(first.probeId(), first.endpointId(), 2, new UUID(4, 4), mutable);
        mutable.clear(); assertTrue(second.covers(first));
        assertThrows(UnsupportedOperationException.class, () -> second.ancestors().clear());
        assertThrows(IllegalArgumentException.class, () -> first.append(first.marker()));
        assertThrows(IllegalArgumentException.class, () -> new ProbeReceipt(first.probeId(), first.endpointId(),
                2, new UUID(4, 4), List.of(new ProbeReceipt.Ancestor(2, first.marker()))));
    }

    @Test void malformedNbtNeverCreatesAValidSaveMarker() {
        var head = initial().append(new UUID(4, 4));
        assertEquals(head, ProbeReceipt.fromNbt(head.toNbt()));
        var nbt = head.toNbt(); nbt.putInt("schema", 99);
        assertThrows(IllegalArgumentException.class, () -> ProbeReceipt.fromNbt(nbt));
        var wrongType = head.toNbt(); wrongType.putInt("sequence", 2);
        assertThrows(IllegalArgumentException.class, () -> ProbeReceipt.fromNbt(wrongType));
        var badList = head.toNbt(); var strings = new NbtList(); strings.add(NbtString.of("not-an-ancestor"));
        badList.put("ancestors", strings);
        assertThrows(IllegalArgumentException.class, () -> ProbeReceipt.fromNbt(badList));
        var badFirst = initial().toNbt(); badFirst.put("ancestors", strings.copy());
        assertThrows(IllegalArgumentException.class, () -> ProbeReceipt.fromNbt(badFirst));
    }
}
