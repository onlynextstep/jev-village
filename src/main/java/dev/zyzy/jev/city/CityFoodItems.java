package dev.zyzy.jev.city;

import java.util.List;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** Bounded real food items; portions are this mod's meal rule, not vanilla nutrition points. */
public final class CityFoodItems {
    private CityFoodItems() { }
    public static final List<String> FOOD_IDS = List.of("minecraft:carrot", "minecraft:potato",
            "minecraft:beetroot", "minecraft:bread");
    public static final String PORTION_RULE = "One carrot, potato, beetroot or bread item is one custom meal portion, not vanilla nutrition. Wheat, seeds and poisonous potatoes are not meal portions. Farmers retain one carrot and one potato when present; ordinary public carrot cargo remains protected.";

    public record Counts(int carrots, int potatoes, int beetroots, int bread) {
        public Counts {
            if (carrots < 0 || potatoes < 0 || beetroots < 0 || bread < 0
                    || (long)carrots + potatoes + beetroots + bread > 27 * 64)
                throw new IllegalArgumentException("invalid-food-counts");
        }
        public int total() { return carrots + potatoes + beetroots + bread; }
        public int count(String itemId) {
            return switch (itemId) {
                case "minecraft:carrot" -> carrots;
                case "minecraft:potato" -> potatoes;
                case "minecraft:beetroot" -> beetroots;
                case "minecraft:bread" -> bread;
                default -> 0;
            };
        }
    }

    public static Counts raw(Inventory inventory, int expectedSize) {
        if (inventory == null || expectedSize != 8 && expectedSize != 27 || inventory.size() != expectedSize) return null;
        int carrots = 0, potatoes = 0, beetroots = 0, bread = 0;
        for (int slot = 0; slot < expectedSize; slot++) {
            var stack = inventory.getStack(slot);
            if (stack == null || stack.getCount() < 0) return null;
            if (!supported(stack)) continue;
            if (stack.getCount() > 64) return null;
            if (stack.isOf(Items.CARROT)) carrots += stack.getCount();
            else if (stack.isOf(Items.POTATO)) potatoes += stack.getCount();
            else if (stack.isOf(Items.BEETROOT)) beetroots += stack.getCount();
            else bread += stack.getCount();
        }
        return new Counts(carrots, potatoes, beetroots, bread);
    }

    public static Counts consumable(Inventory inventory, int privateSeedReserve, int publicDefaultCarrots) {
        if (inventory == null || privateSeedReserve < 0 || privateSeedReserve > 1 || publicDefaultCarrots < 0) return null;
        Counts raw = raw(inventory, 8);
        if (raw == null) return null;
        if (publicDefaultCarrots > 0) {
            int ordinary = dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(inventory);
            // Public cargo must exist. A missing extra private seed does not make other foods unusable.
            if (ordinary < publicDefaultCarrots) return null;
        }
        return new Counts(Math.max(0, raw.carrots() - publicDefaultCarrots - privateSeedReserve),
                Math.max(0, raw.potatoes() - privateSeedReserve), raw.beetroots(), raw.bread());
    }

    public static boolean supported(ItemStack stack) {
        return stack != null && (stack.isOf(Items.CARROT) || stack.isOf(Items.POTATO)
                || stack.isOf(Items.BEETROOT) || stack.isOf(Items.BREAD));
    }

    /** A concrete personal slot may give only its own food; public parcels never become surplus. */
    public static int movableFromSlot(Inventory inventory, int slot, int privateSeedReserve,
                                      int publicDefaultCarrots, boolean pendingMeal) {
        Counts available = consumable(inventory, privateSeedReserve, publicDefaultCarrots);
        if (available == null || slot < 0 || slot >= inventory.size()) return -1;
        var stack = inventory.getStack(slot);
        String id = itemId(stack);
        if (id == null) return 0;
        int movable = Math.min(stack.getCount(), available.count(id));
        if (stack.isOf(Items.CARROT) && publicDefaultCarrots > 0
                && ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(Items.CARROT))) {
            int ordinary = dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(inventory);
            movable = Math.min(movable, Math.max(0, ordinary - publicDefaultCarrots));
        }
        return Math.min(movable, Math.max(0, available.total() - (pendingMeal ? 1 : 0)));
    }

    public static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        if (stack.isOf(Items.CARROT)) return "minecraft:carrot";
        if (stack.isOf(Items.POTATO)) return "minecraft:potato";
        if (stack.isOf(Items.BEETROOT)) return "minecraft:beetroot";
        if (stack.isOf(Items.BREAD)) return "minecraft:bread";
        return null;
    }
}
