package dev.zyzy.jev.city;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.world.Difficulty;
import java.util.UUID;

/** Stored in the same entity compound as its real inventory. No offline-time or display-day clock. */
public final class ResidentFoodState {
    public static final int DAY_TICKS = 24000, QUANTUM = 20;
    public static final int STARVATION_GRACE_TICKS = 24000, STARVATION_DAMAGE_INTERVAL_TICKS = 1200;
    public static final float STARVATION_DAMAGE_HP = 1F, MEAL_HEAL_HP = 2F;
    private static final long MAX_DAYS = 1_000_000_000L;
    private UUID city;
    private int progress;
    private long due, meals, missed;
    private boolean pending;
    private long starvationTicks;
    // A single opportunity from this live advance only; reloading never replays an old hit.
    private boolean starvationDamagePulse;
    private NbtElement rejected;
    private String diagnostic = "ok";
    public UUID city() { return city; }
    public int progress() { return progress; }
    public long due() { return due; }
    public long meals() { return meals; }
    public long missed() { return missed; }
    public boolean pending() { return pending; }
    public long starvationTicks() { return starvationTicks; }
    public String hungerPhase() {
        return !writable() || city==null ? "unknown" : !pending ? "fed"
                : starvationTicks < STARVATION_GRACE_TICKS ? "grace" : "starving";
    }
    /** -1 means no current pending meal; these are eligible game ticks, never wall-clock time. */
    public long ticksUntilDamage() {
        if (!writable() || !pending) return -1;
        if (starvationTicks < STARVATION_GRACE_TICKS) return STARVATION_GRACE_TICKS - starvationTicks;
        if (starvationDamagePulse) return 0;
        return STARVATION_DAMAGE_INTERVAL_TICKS - (starvationTicks - STARVATION_GRACE_TICKS) % STARVATION_DAMAGE_INTERVAL_TICKS;
    }
    /** Consume the current quantum's one damage opportunity, including when difficulty prevents damage. */
    public float consumeStarvationDamage(Difficulty difficulty, float health) {
        if (!writable() || !pending || !starvationDamagePulse) return 0F;
        starvationDamagePulse = false;
        if (difficulty == null || difficulty == Difficulty.PEACEFUL || !Float.isFinite(health) || health <= 0F) return 0F;
        if (difficulty == Difficulty.HARD) return STARVATION_DAMAGE_HP;
        float floor = difficulty == Difficulty.EASY ? 10F : 1F;
        return Math.min(STARVATION_DAMAGE_HP, Math.max(0F, health - floor));
    }
    public boolean clockHasCapacity() { return due < MAX_DAYS; }
    public boolean writable() { return rejected == null; }
    public String diagnostic() { return diagnostic; }
    public boolean hasState() { return city != null || rejected != null; }
    public boolean bind(UUID id) {
        if (!writable()) return false;
        if (city != null && !city.equals(id)) { diagnostic = "city-change-needs-migration"; return false; }
        city = id; diagnostic = "ok"; return true;
    }
    public void advance() {
        starvationDamagePulse = false;
        if (!writable() || city == null) return;
        if (due == MAX_DAYS) { diagnostic = "clock-capacity"; return; }
        if (pending) {
            starvationTicks += QUANTUM;
            starvationDamagePulse = starvationTicks >= STARVATION_GRACE_TICKS
                    && (starvationTicks - STARVATION_GRACE_TICKS) % STARVATION_DAMAGE_INTERVAL_TICKS == 0;
        }
        progress += QUANTUM;
        if (progress == DAY_TICKS) {
            progress = 0;
            if (pending) missed++;
            due++; pending = true;
        }
    }
    public static int carrots(Inventory inventory) {
        int count = 0;
        for (int slot = 0; slot < inventory.size(); slot++)
            if (inventory.getStack(slot).isOf(Items.CARROT)) count += inventory.getStack(slot).getCount();
        return count;
    }
    /** Deterministic one-portion accounting. A farmer's independent planting reserve is never consumed. */
    public boolean eat(Inventory inventory, int reserve) {
        if (!writable() || city == null || !pending || carrots(inventory) <= Math.max(0,reserve)) return false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isOf(Items.CARROT)) continue;
            return eatSlot(inventory, slot);
        }
        return false;
    }
    /** A default-component public parcel remains deliverable; named private food is still personal. */
    public boolean eat(Inventory inventory, int privateSeedReserve, int publicDefaultCargo) {
        if (privateSeedReserve < 0 || publicDefaultCargo < 0) return false;
        if (publicDefaultCargo == 0) return eat(inventory, privateSeedReserve);
        if (!writable() || city == null || !pending) return false;
        int ordinaryCount = dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(inventory);
        long protectedCount = (long)publicDefaultCargo + privateSeedReserve;
        if (ordinaryCount < protectedCount) return false;
        var ordinary = new ItemStack(Items.CARROT);
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (!stack.isOf(Items.CARROT)) continue;
            if (ItemStack.areItemsAndComponentsEqual(stack, ordinary) && ordinaryCount <= protectedCount) continue;
            return eatSlot(inventory, slot);
        }
        return false;
    }
    /** Consume one existing meal item, retaining seeds and the old public carrot parcel. */
    public ItemStack eatMeal(Inventory inventory, int privateSeedReserve, int publicDefaultCarrots) {
        if (!writable() || city == null || !pending) return ItemStack.EMPTY;
        var available = CityFoodItems.consumable(inventory, privateSeedReserve, publicDefaultCarrots);
        if (available == null || available.total() == 0
                || !dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(inventory)) return ItemStack.EMPTY;
        int ordinaryCarrots = publicDefaultCarrots > 0
                ? dev.zyzy.jev.city.economy.EmeraldLaborCargo.defaultCarrots(inventory) : 0;
        var ordinary = publicDefaultCarrots > 0 ? new ItemStack(Items.CARROT) : ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack.isOf(Items.CARROT)) {
                if (available.carrots() == 0 || publicDefaultCarrots > 0
                        && ItemStack.areItemsAndComponentsEqual(stack, ordinary)
                        && ordinaryCarrots <= publicDefaultCarrots) continue;
            } else if (stack.isOf(Items.POTATO)) {
                if (available.potatoes() == 0) continue;
            } else if (stack.isOf(Items.BEETROOT)) {
                if (available.beetroots() == 0) continue;
            } else if (stack.isOf(Items.BREAD)) {
                if (available.bread() == 0) continue;
            } else continue;
            return consumeMealSlot(inventory,slot);
        }
        return ItemStack.EMPTY;
    }
    /** Package-scoped: only a currently matching explicit private reserve choice calls this. */
    ItemStack eatPrivateReserve(Inventory inventory,int slot,ItemStack expected){
        if(!writable()||city==null||!pending||slot<0||slot>=inventory.size()||expected.getCount()!=1
                ||!expected.isOf(Items.CARROT)&&!expected.isOf(Items.POTATO)
                ||!ItemStack.areEqual(expected,inventory.getStack(slot))
                ||!dev.zyzy.jev.city.durability.FoodInventoryGuard.operationAllowed(inventory))return ItemStack.EMPTY;
        var available=CityFoodItems.consumable(inventory,1,0);
        return available==null||available.total()!=0?ItemStack.EMPTY:consumeMealSlot(inventory,slot);
    }
    private ItemStack consumeMealSlot(Inventory inventory,int slot){
        ItemStack before=inventory.getStack(slot).copy();long previousMeals=meals;boolean previousPending=pending;
        try{
            ItemStack eaten=inventory.removeStack(slot,1);
            if(eaten.getCount()!=1||!ItemStack.areItemsAndComponentsEqual(eaten,before))throw new IllegalStateException("meal-item-changed");
            inventory.markDirty();if(!recordConsumedMeal())throw new IllegalStateException("meal-state-changed");return eaten;
        }catch(RuntimeException failure){meals=previousMeals;pending=previousPending;inventory.setStack(slot,before);return ItemStack.EMPTY;}
    }
    private boolean eatSlot(Inventory inventory, int slot) {
        ItemStack before = inventory.getStack(slot).copy();
        try {
            ItemStack eaten = inventory.removeStack(slot,1);
            if (!eaten.isOf(Items.CARROT) || eaten.getCount()!=1) {
                inventory.setStack(slot,before); return false;
            }
            inventory.markDirty(); return recordConsumedMeal();
        } catch (RuntimeException failure) {
            inventory.setStack(slot,before); return false;
        }
    }
    public NbtElement toNbt() {
        if (!writable()) return rejected.copy();
        if (city == null) throw new IllegalStateException("food-unbound");
        NbtCompound n = new NbtCompound(); n.putInt("schema",2); n.putString("city",city.toString());
        n.putInt("progress",progress); n.putLong("due",due); n.putLong("meals",meals); n.putLong("missed",missed);
        n.putBoolean("pending",pending); n.putLong("starvationTicks",starvationTicks); return n;
    }
    boolean recordConsumedMeal() {
        if(!writable() || !pending) return false;
        meals++; pending=false; starvationTicks=0; starvationDamagePulse=false; return true;
    }
    private static void require(NbtCompound n, String field, int type) {
        if (!n.contains(field,type)) throw new IllegalArgumentException("field-type");
    }
    public static ResidentFoodState fromNbt(NbtElement data) {
        var state = new ResidentFoodState();
        if (data == null) return state;
        try {
            if (!(data instanceof NbtCompound n)) throw new IllegalArgumentException("tag-type");
            require(n,"schema",3);
            int schema=n.getInt("schema");
            if(schema!=1 && schema!=2) throw new IllegalArgumentException("unsupported-schema");
            if(schema==2)require(n,"starvationTicks",4);
            require(n,"city",8); require(n,"progress",3); require(n,"pending",1);
            for(String field : new String[]{"due","meals","missed"}) require(n,field,4);
            UUID city=UUID.fromString(n.getString("city")); int progress=n.getInt("progress");
            long due=n.getLong("due"), meals=n.getLong("meals"), missed=n.getLong("missed");
            byte pending=n.getByte("pending");
            // v1 had no physical hunger clock; old missed meals never create retroactive harm.
            long starvation=schema==2?n.getLong("starvationTicks"):0;
            if(progress<0 || progress>=DAY_TICKS || progress%QUANTUM!=0 || pending<0 || pending>1
                    || due<0 || due>MAX_DAYS || meals<0 || meals>due || missed<0 || missed>due
                    || due!=meals+missed+pending || starvation<0 || starvation>MAX_DAYS*DAY_TICKS
                    || starvation%QUANTUM!=0 || pending==0&&starvation!=0)
                throw new IllegalArgumentException("invalid-ledger");
            state.city=city; state.progress=progress; state.due=due; state.meals=meals;
            state.missed=missed; state.pending=pending==1; state.starvationTicks=starvation;
        } catch(IllegalArgumentException failure) {
            state.rejected=data.copy(); state.diagnostic="food-locked:invalid-state";
        }
        return state;
    }
}
