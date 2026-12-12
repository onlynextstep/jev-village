package dev.zyzy.jev.city.economy;

import com.google.gson.*;
import java.util.*;

/** One ordinary saved market round. Facts are memory, never reusable payment permission. */
final class EmeraldEnterpriseMarketMemory {
    private static final Gson JSON=new GsonBuilder().serializeNulls().setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).create();
    private final String source;
    private UUID buyer;
    private final ArrayList<List<Object>> steps=new ArrayList<>();
    private final Set<String> stages=new HashSet<>();
    private Integer postedCarrots,postedPrice,counterCarrots,counterPrice;
    private String outcome="unfinished";
    private Long endedTick;
    private int movedCarrots,movedEmeralds;
    EmeraldEnterpriseMarketMemory(boolean inquiry,UUID requester){source=inquiry?"ASK_QUOTE":"SELL";buyer=requester;}
    void answer(long tick,String stage,String choice){
        if(endedTick!=null||!Set.of("LOT","PRICE","TRAVEL","BUY","BID_LOT","BID","SELL_COUNTER").contains(stage)
                ||!stages.add(stage))throw new IllegalStateException("enterprise-market-memory-stage");
        steps.add(List.of(stage+":"+choice,tick));
    }
    void chosenBuyer(UUID id){buyer=Objects.requireNonNull(id);}
    UUID buyer(){return buyer;}
    boolean buyerKnowsRound(){return buyer!=null&&(source.equals("ASK_QUOTE")||postedCarrots!=null&&postedPrice!=null);}
    void posted(int carrots,int price){postedCarrots=carrots;postedPrice=price;}
    void counter(Integer carrots,Integer price){counterCarrots=carrots;counterPrice=price;}
    void transferred(String status,int carrots,int emeralds){
        if("traded".equals(status)){movedCarrots=carrots;movedEmeralds=emeralds;}
        else if(!"duplicate".equals(status))throw new IllegalArgumentException("enterprise-market-memory-receipt");
    }
    void ended(long tick,String result){if(endedTick==null){endedTick=tick;outcome=Objects.requireNonNull(result);}}
    Map<String,Object> facts(){
        var out=new LinkedHashMap<String,Object>();out.put("source",source);out.put("buyer",buyer==null?null:buyer.toString());
        out.put("steps",List.copyOf(steps));out.put("posted",pair(postedCarrots,postedPrice));
        out.put("counter",pair(counterCarrots,counterPrice));out.put("end",pair(endedTick,outcome));
        out.put("moved",List.of(movedCarrots,movedEmeralds));return Collections.unmodifiableMap(out);
    }
    String encoded(){return JSON.toJson(facts());}
    String buyerEncoded(){
        var out=new LinkedHashMap<>(facts());
        // LOT/PRICE are the operator's internal selections; the buyer sees only posted terms.
        out.put("steps",steps.stream().filter(step->Set.of("TRAVEL","BUY","BID_LOT","BID","SELL_COUNTER")
                .contains(((String)step.getFirst()).split(":",2)[0])).toList());
        return JSON.toJson(out);
    }
    static Map<String,Object> decoded(String encoded){
        var parsed=JSON.fromJson(encoded,Map.class);
        if(parsed==null||!parsed.keySet().equals(Set.of("source","buyer","steps","posted","counter","end","moved")))
            throw new IllegalArgumentException("enterprise-market-memory-row");
        return (Map<String,Object>)freeze(parsed);
    }
    private static List<Object> pair(Object a,Object b){return Collections.unmodifiableList(Arrays.asList(a,b));}
    private static Object freeze(Object value){
        if(value instanceof Map<?,?> map){var out=new LinkedHashMap<String,Object>();map.forEach((k,v)->out.put((String)k,freeze(v)));return Collections.unmodifiableMap(out);}
        if(value instanceof List<?> list)return Collections.unmodifiableList(list.stream().map(EmeraldEnterpriseMarketMemory::freeze).toList());
        return value;
    }
}
