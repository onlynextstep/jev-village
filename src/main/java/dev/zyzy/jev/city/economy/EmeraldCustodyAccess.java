package dev.zyzy.jev.city.economy;

import net.minecraft.nbt.NbtElement;

/** Raw malformed evidence survives reads/saves. Installation cannot clear or repair it. */
public interface EmeraldCustodyAccess {
    NbtElement jev$emeraldCustodyTag();
    void jev$installEmeraldCustody(EmeraldCustodyStamp stamp);
}
