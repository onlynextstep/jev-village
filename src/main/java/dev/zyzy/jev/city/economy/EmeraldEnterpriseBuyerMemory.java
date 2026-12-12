package dev.zyzy.jev.city.economy;

import java.util.*;

/** A resident's own public negotiations and actual inquiry outcomes, never payment permission. */
final class EmeraldEnterpriseBuyerMemory {
    private EmeraldEnterpriseBuyerMemory() {}
    static void market(EmeraldEnterpriseBrainState brain,long tick,UUID enterprise,UUID operator,
                       UUID negotiation,EmeraldEnterpriseMarketMemory memory){
        String encoded=memory.encoded();brain.marketEvent(tick,enterprise,operator,negotiation,encoded);
        UUID buyer=memory.buyer();
        if(memory.buyerKnowsRound()&&!buyer.equals(operator))brain.marketEvent(tick,enterprise,buyer,negotiation,memory.buyerEncoded());
    }
    static void inquiry(EmeraldEnterpriseBrainState brain,long tick,UUID actor,UUID context,UUID farm,String choice,String result){
        if(!Set.of("WAIT","ASK_QUOTE").contains(choice)||choice.equals("ASK_QUOTE")!=(farm!=null))
            throw new IllegalArgumentException("enterprise-buyer-memory-inquiry");
        brain.event(tick,farm==null?context:farm,actor,choice,result,"jev-inquiry-facts");
    }
    static List<Map<String,Object>> facts(List<EmeraldEnterpriseBrainState.Event> events,UUID buyer,UUID farm){
        var rows=new ArrayList<Map<String,Object>>();
        for(var event:events){
            if(!event.actor().equals(buyer)||farm!=null&&!event.enterprise().equals(farm))continue;
            var row=new LinkedHashMap<String,Object>();row.put("tick",event.tick());
            if(event.choice().startsWith("MARKET:")&&event.provider().equals("jev-market-facts")){
                var memory=EmeraldEnterpriseMarketMemory.decoded(event.result());
                if(!buyer.toString().equals(memory.get("buyer")))continue;
                row.putAll(memory);row.put("farm",event.enterprise().toString());
            }else if(event.provider().equals("jev-inquiry-facts")){
                row.put("source","INQUIRY");row.put("farm",event.choice().equals("ASK_QUOTE")?event.enterprise().toString():null);
                row.put("steps",List.of(List.of(event.choice(),event.tick())));
                row.put("end",List.of(event.tick(),event.result()));row.put("moved",List.of(0,0));
            }else continue;
            rows.add(Collections.unmodifiableMap(row));
        }
        return List.copyOf(rows.subList(Math.max(0,rows.size()-4),rows.size()));
    }
    static Map<String,Object> observation(Map<String,Object> facts,List<EmeraldEnterpriseBrainState.Event> events,UUID buyer){
        var out=new LinkedHashMap<String,Object>(facts);out.put("recentOwnPurchases",facts(events,buyer,null));
        return Collections.unmodifiableMap(out);
    }
}
