package dev.zyzy.jev.city.durability;

import java.io.IOException;
import net.minecraft.nbt.NbtCompound;

/** Native disk-read representation; keeps the bridge's existing two MiB/ eight MiB bounds. */
public final class FoodScatterNativeReads {
    private FoodScatterNativeReads() { }
    public static byte[] encodePersisted(NbtCompound persisted) throws IOException {
        return persisted==null?new byte[0]:FoodSaveAdmissionBridge.encode(persisted);
    }
}
