package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import dev.zyzy.jev.city.WoodToolItems;

/** Ordinary physical batch purchase. The caller supplies server-thread ownership and model approvals. */
public final class EmeraldInventoryTrade {
    private EmeraldInventoryTrade() { }
    public record Result(boolean traded, String reason, int carrots, int emeralds) { }

    public static Result trade(Inventory buyer, Inventory seller, int carrots, int price) {
        return trade(buyer,seller,carrots,price,false);
    }
    /** Planting procurement protects customized food; existing personal markets keep their semantics. */
    public static Result tradeSeedCarrots(Inventory buyer,Inventory seller,int carrots,int price){return trade(buyer,seller,carrots,price,true);}
    private static Result trade(Inventory buyer,Inventory seller,int carrots,int price,boolean ordinary){
        var result = exchange(buyer, seller, Items.CARROT, carrots, price, ordinary, "insufficient-carrots");
        return new Result(result.traded(), result.reason(), result.items(), result.emeralds());
    }
    public record WoodResult(boolean traded, String reason, int oakPlanks, int emeralds) { }
    public record HoeResult(boolean traded,String reason,int woodenHoes,int emeralds) { }
    /** One exact ordinary damage group; original stacks, never replacement new tools, are moved. */
    public static HoeResult tradeWoodenHoes(Inventory buyer,Inventory seller,int count,int damage,int price){
        if(!WoodToolItems.supportedHoeDamage(damage))return new HoeResult(false,"invalid-amount",0,0);
        var reference=new ItemStack(Items.WOODEN_HOE);reference.setDamage(damage);
        if(count<1||count>8||price<1||price>128||!WoodToolItems.ordinaryHoe(reference))return new HoeResult(false,"invalid-amount",0,0);
        var result=exchange(buyer,seller,Items.WOODEN_HOE,count,price,s->WoodToolItems.ordinaryHoe(s)&&s.getDamage()==damage,"insufficient-wooden-hoes");
        return new HoeResult(result.traded(),result.reason(),result.items(),result.emeralds());
    }
    /** Only ordinary private boards are offered; customized boards remain with their owner. */
    public static WoodResult tradeOakPlanks(Inventory buyer, Inventory seller, int oakPlanks, int price) {
        if (oakPlanks < 1 || oakPlanks > 8 || price < 1 || price > 128)
            return new WoodResult(false, "invalid-amount", 0, 0);
        var result = exchange(buyer, seller, Items.OAK_PLANKS, oakPlanks, price, true, "insufficient-oak-planks");
        return new WoodResult(result.traded(), result.reason(), result.items(), result.emeralds());
    }
    private record ExchangeResult(boolean traded, String reason, int items, int emeralds) { }
    private static ExchangeResult exchange(Inventory buyer, Inventory seller, Item item, int quantity, int price,
            boolean ordinary, String missingGoods) {
        return exchange(buyer,seller,item,quantity,price,s->!ordinary||ItemStack.areItemsAndComponentsEqual(s,new ItemStack(item)),missingGoods);
    }
    private static ExchangeResult exchange(Inventory buyer,Inventory seller,Item item,int quantity,int price,
            Predicate<ItemStack> supported,String missingGoods){
        if (quantity <= 0 || price <= 0) return rejected("invalid-amount");
        if (buyer == null || seller == null || buyer == seller) return rejected("invalid-inventory");
        if (!FoodInventoryGuard.operationAllowed(buyer, seller)) return rejected("inventory-busy");
        var buyerBefore = snapshot(buyer); var sellerBefore = snapshot(seller);
        if (buyerBefore == null || sellerBefore == null) return rejected("invalid-stack");
        var buyerAfter = copy(buyerBefore); var sellerAfter = copy(sellerBefore);
        var coins = remove(buyerAfter, Items.EMERALD, price);
        if (coins == null) return rejected("insufficient-emeralds");
        var goods = remove(sellerAfter, item, quantity, supported);
        if (goods == null) return rejected(missingGoods);
        // Both outgoing batches are removed before capacity is checked: exchanging the last
        // stack in otherwise full inventories is valid when it frees the incoming slot.
        for (var coin : coins) if (!insert(seller, sellerAfter, coin)) return rejected("insufficient-capacity");
        for (var good : goods) if (!insert(buyer, buyerAfter, good)) return rejected("insufficient-capacity");
        try {
            writeChanges(buyer, buyerBefore, buyerAfter); writeChanges(seller, sellerBefore, sellerAfter);
            buyer.markDirty(); seller.markDirty();
        } catch (RuntimeException failed) {
            restore(buyer, buyerBefore, buyerAfter, failed); restore(seller, sellerBefore, sellerAfter, failed);
            throw failed;
        }
        return new ExchangeResult(true, "traded", quantity, price);
    }
    public record GrantResult(boolean delivered,String reason,int carrots) { }
    /** Explicit no-currency grant; the caller supplies current public authority and recipient consent. */
    public static GrantResult grant(Inventory recipient,Inventory publicStore,int carrots) {
        if(carrots<1||carrots>64)return new GrantResult(false,"invalid-amount",0);
        if(recipient==null||publicStore==null||recipient==publicStore)return new GrantResult(false,"invalid-inventory",0);
        if(!FoodInventoryGuard.operationAllowed(recipient,publicStore))return new GrantResult(false,"inventory-busy",0);
        var before=snapshot(recipient);var publicBefore=snapshot(publicStore);
        if(before==null||publicBefore==null)return new GrantResult(false,"invalid-stack",0);
        var after=copy(before);var publicAfter=copy(publicBefore);
        var goods=remove(publicAfter,Items.CARROT,carrots);
        if(goods==null)return new GrantResult(false,"insufficient-carrots",0);
        for(var carrot:goods)if(!insert(recipient,after,carrot))return new GrantResult(false,"insufficient-capacity",0);
        try{writeChanges(publicStore,publicBefore,publicAfter);writeChanges(recipient,before,after);publicStore.markDirty();recipient.markDirty();}
        catch(RuntimeException failed){restore(publicStore,publicBefore,publicAfter,failed);restore(recipient,before,after,failed);throw failed;}
        return new GrantResult(true,"delivered",carrots);
    }
    private static ExchangeResult rejected(String reason) { return new ExchangeResult(false, reason, 0, 0); }
    private static List<ItemStack> snapshot(Inventory inventory) {
        var stacks = new ArrayList<ItemStack>(inventory.size());
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack == null || !stack.isEmpty() && (stack.getCount() <= 0 || stack.getCount() > inventory.getMaxCount(stack))) return null;
            stacks.add(stack.copy());
        }
        return stacks;
    }
    private static List<ItemStack> copy(List<ItemStack> stacks) {
        return new ArrayList<>(stacks.stream().map(ItemStack::copy).toList());
    }
    private static List<ItemStack> remove(List<ItemStack> planned, Item item, int count) {
        return remove(planned,item,count,false);
    }
    private static List<ItemStack> remove(List<ItemStack> planned,Item item,int count,boolean ordinary){
        return remove(planned,item,count,s->!ordinary||ItemStack.areItemsAndComponentsEqual(s,new ItemStack(item)));
    }
    private static List<ItemStack> remove(List<ItemStack> planned,Item item,int count,Predicate<ItemStack> supported){
        var moved = new ArrayList<ItemStack>(); int remaining = count;
        for (int slot = 0; slot < planned.size() && remaining > 0; slot++) {
            var stack = planned.get(slot); if (!stack.isOf(item)||!supported.test(stack)) continue;
            int taken = Math.min(stack.getCount(), remaining); moved.add(stack.copyWithCount(taken));
            stack.decrement(taken); if (stack.isEmpty()) planned.set(slot, ItemStack.EMPTY); remaining -= taken;
        }
        return remaining == 0 ? moved : null;
    }
    private static boolean insert(Inventory inventory, List<ItemStack> planned, ItemStack incoming) {
        for (int pass = 0; pass < 2 && !incoming.isEmpty(); pass++) {
            for (int slot = 0; slot < planned.size() && !incoming.isEmpty(); slot++) {
                var existing = planned.get(slot);
                if (pass == 0 ? existing.isEmpty() || !ItemStack.areItemsAndComponentsEqual(existing, incoming) : !existing.isEmpty()) continue;
                if (!inventory.isValid(slot, incoming)) continue;
                int amount = Math.min(incoming.getCount(), inventory.getMaxCount(incoming) - existing.getCount());
                if (amount <= 0) continue;
                if (existing.isEmpty()) planned.set(slot, incoming.copyWithCount(amount)); else existing.increment(amount);
                incoming.decrement(amount);
            }
        }
        return incoming.isEmpty();
    }
    private static void writeChanges(Inventory inventory, List<ItemStack> before, List<ItemStack> after) {
        for (int slot = 0; slot < before.size(); slot++)
            if (!ItemStack.areEqual(before.get(slot), after.get(slot))) inventory.setStack(slot, after.get(slot).copy());
    }
    private static void restore(Inventory inventory, List<ItemStack> before, List<ItemStack> after, RuntimeException original) {
        for (int slot = 0; slot < before.size(); slot++) {
            if (ItemStack.areEqual(before.get(slot), after.get(slot))) continue;
            try { inventory.setStack(slot, before.get(slot).copy()); }
            catch (RuntimeException failed) { original.addSuppressed(failed); }
        }
        try { inventory.markDirty(); } catch (RuntimeException failed) { original.addSuppressed(failed); }
    }
}
