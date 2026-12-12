package dev.zyzy.jev.village;

import java.util.*;

/** One resident's published terms and the incumbent's actual public fiscal observation. */
public record TreasuryPurchaseSnapshot(UUID termsId,String seller,int carrots,int totalEmeralds,long tick,
                                       Map<String,Object> fiscalFacts,boolean buyAvailable) {
    public TreasuryPurchaseSnapshot {
        Objects.requireNonNull(termsId);Objects.requireNonNull(seller);
        fiscalFacts=Collections.unmodifiableMap(new LinkedHashMap<>(fiscalFacts));
        if(seller.isBlank()||seller.length()>80||carrots<1||carrots>64||totalEmeralds<1||totalEmeralds>128||tick<0)
            throw new IllegalArgumentException("chief-treasury-purchase-snapshot-invalid");
    }
}
