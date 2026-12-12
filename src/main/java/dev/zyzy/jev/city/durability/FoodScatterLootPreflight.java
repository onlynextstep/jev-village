package dev.zyzy.jev.city.durability;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.zyzy.jev.city.durability.FoodInventoryImage;
import dev.zyzy.jev.city.durability.FoodResidentMigrationPlan;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Server-thread audit of the actual loaded table; never samples loot or advances RNG. */
public final class FoodScatterLootPreflight {
    private FoodScatterLootPreflight() { }
    // Audited data/minecraft/loot_table/blocks/barrel.json from the fixed 1.21.1 game jar.
    private static final String BARREL_TABLE = """
        {"type":"minecraft:block","pools":[{"bonus_rolls":0.0,
        "conditions":[{"condition":"minecraft:survives_explosion"}],
        "entries":[{"type":"minecraft:item","functions":[{"function":"minecraft:copy_components",
        "include":["minecraft:custom_name"],"source":"block_entity"}],"name":"minecraft:barrel"}],
        "rolls":1.0}],"random_sequence":"minecraft:blocks/barrel"}
        """;
    public record Audit(int maxBlockLoot, String tableDigest, FoodInventoryImage expectedLoot) {
        public Audit {
            if (maxBlockLoot != 1 || tableDigest == null || !tableDigest.matches("[0-9a-f]{64}")
                    || expectedLoot == null || expectedLoot.size() != 1) throw unsupported();
        }
        public void requireActual(FoodInventoryImage actual) {
            if (actual == null || !java.util.Arrays.equals(expectedLoot.bytes(), actual.bytes())) throw unsupported();
        }
    }
    public static Audit audit(ServerWorld world, BlockPos pos) {
        if (!world.getBlockState(pos).isOf(Blocks.BARREL)
                || !(world.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) throw unsupported();
        var lookup = world.getServer().getReloadableRegistries();
        var table = lookup.getLootTable(world.getBlockState(pos).getBlock().getLootTableKey());
        String digest = auditTable(table, lookup.getRegistryManager());
        // The audited function copies only CUSTOM_NAME from createComponentMap(), exactly as native loot.
        var item = new ItemStack(Items.BARREL);
        item.applyComponentsFrom(barrel.createComponentMap().filtered(type -> type == DataComponentTypes.CUSTOM_NAME));
        return new Audit(1, digest, FoodInventoryImage.fromStacks(List.of(item), world.getRegistryManager()));
    }
    static String auditTable(LootTable actual, RegistryWrapper.WrapperLookup lookup) {
        var ops = lookup.getOps(JsonOps.INSTANCE);
        var approved = LootTable.CODEC.parse(ops, JsonParser.parseString(BARREL_TABLE)).getOrThrow();
        JsonElement wanted = LootTable.CODEC.encodeStart(ops, approved).getOrThrow();
        JsonElement loaded = LootTable.CODEC.encodeStart(ops, actual).getOrThrow();
        if (!wanted.equals(loaded)) throw unsupported();
        // Hash the audited normalized reference, rather than depending on loaded JSON field iteration order.
        byte[] bytes = wanted.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 4096) throw unsupported();
        return FoodResidentMigrationPlan.digest(bytes);
    }
    static LootTable approvedTable(RegistryWrapper.WrapperLookup lookup) {
        return LootTable.CODEC.parse(lookup.getOps(JsonOps.INSTANCE), JsonParser.parseString(BARREL_TABLE)).getOrThrow();
    }
    private static IllegalStateException unsupported() {
        return new IllegalStateException("SCATTER_BLOCK_LOOT_SOURCE_UNSUPPORTED");
    }
}
