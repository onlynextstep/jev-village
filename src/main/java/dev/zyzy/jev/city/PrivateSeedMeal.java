package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.city.durability.FoodInventoryGuard;
import java.util.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** One live private inventory image; no cargo sharing, permanent reserve change or saved permission. */
public final class PrivateSeedMeal {
    private final List<ItemStack> original;
    private final Map<String,Integer> reserves;
    private PrivateSeedMeal(List<ItemStack> original,Map<String,Integer> reserves){this.original=List.copyOf(original);this.reserves=Map.copyOf(reserves);}
    public Map<String,Integer> reserves(){return reserves;}
    public static PrivateSeedMeal capture(Inventory inventory,int publicCargo){
        if(publicCargo!=0||inventory==null||!FoodInventoryGuard.operationAllowed(inventory))return null;
        var raw=CityFoodItems.raw(inventory,8);var available=CityFoodItems.consumable(inventory,1,0);
        if(raw==null||available==null||available.total()!=0)return null;
        var reserves=new LinkedHashMap<String,Integer>();
        if(raw.carrots()==1)reserves.put("minecraft:carrot",1);
        if(raw.potatoes()==1)reserves.put("minecraft:potato",1);
        if(reserves.isEmpty())return null;
        var image=new ArrayList<ItemStack>();for(int i=0;i<8;i++)image.add(inventory.getStack(i).copy());
        return new PrivateSeedMeal(image,reserves);
    }
    public boolean matches(Inventory inventory,int publicCargo){
        if(capture(inventory,publicCargo)==null)return false;
        for(int i=0;i<8;i++)if(!ItemStack.areEqual(original.get(i),inventory.getStack(i)))return false;
        return true;
    }
    public ItemStack consume(ResidentFoodState food,Inventory inventory,Action choice,int publicCargo){
        var item=choice==Action.EAT_PRIVATE_CARROT_RESERVE?Items.CARROT:choice==Action.EAT_PRIVATE_POTATO_RESERVE?Items.POTATO:null;
        if(item==null||!matches(inventory,publicCargo))return ItemStack.EMPTY;
        for(int slot=0;slot<original.size();slot++)if(original.get(slot).isOf(item))
            return food.eatPrivateReserve(inventory,slot,original.get(slot));
        return ItemStack.EMPTY;
    }
}
