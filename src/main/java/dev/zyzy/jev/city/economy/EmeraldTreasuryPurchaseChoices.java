package dev.zyzy.jev.city.economy;

import java.util.*;

/** Complete seller menus, not a recommendation, price calculation or consent on the seller's behalf. */
public final class EmeraldTreasuryPurchaseChoices {
    private EmeraldTreasuryPurchaseChoices() { }
    public static Map<String,String> intent(){return Map.of("OFFER_TO_TREASURY","Consider selling your own ordinary carrots to this public treasury; select exact quantity and total next.","WAIT","Keep all food; publish no quotation.");}
    public static Map<String,String> lots(int available){
        if(available<1||available>64)throw new IllegalArgumentException("economy-invalid-batch");
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Do not offer food.");
        for(int n=1;n<=available;n++)choices.put("LOT_"+n,"Offer exactly "+n+" carrots.");return Collections.unmodifiableMap(choices);
    }
    public static Map<String,String> prices(){
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Do not publish a price or sell.");
        for(int n=1;n<=128;n++)choices.put("PRICE_"+n,n+" Emeralds total.");return Collections.unmodifiableMap(choices);
    }
    public static String instructions(String stage){
        return "You are this PERSONAL resident selling your own disposable ordinary carrots to the visible city TREASURY, not buying food or representing an enterprise. "
                +switch(stage){
                    case "INTENT"->"Independently choose OFFER_TO_TREASURY or WAIT. Inventory merely permits consideration, never requires sale. You choose terms later and the incumbent chief may refuse.";
                    case "LOT"->"Independently choose the exact carrot quantity from the complete legal set or WAIT. Consider your own current meals, future food and income needs. There is no mandated reserve ratio or recommended batch.";
                    case "PRICE"->"Independently choose the total integer Emerald price for your selected whole carrot batch or WAIT. All positive totals 1..128 are offered without a recommended price. A batch permits a per-carrot value below one Emerald. No quotation is income or a guarantee of purchase.";
                    default->throw new IllegalArgumentException("economy-invalid-purchase-stage");
                }+" The public buyer's cash and future actions are unknown. Existing committed seed and cargo are protected before this menu; do not subtract them twice. WAIT transfers nothing. Sales income is not wages.";
    }
}
