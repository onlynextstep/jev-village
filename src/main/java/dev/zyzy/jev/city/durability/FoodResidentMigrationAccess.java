package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.NbtElement;

/** Same-entity metadata only. A marker never grants a native-write or inventory permission. */
public interface FoodResidentMigrationAccess {
    /** Owns its returned value; malformed loaded evidence is retained. */
    NbtElement jev$foodMigrationTag();
    /** Server-thread owner mutation; the owner must independently prove WAL ancestry before calling. */
    void jev$foodMigrationTag(NbtElement value);
}
