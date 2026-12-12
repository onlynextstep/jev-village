package dev.zyzy.jev.city.economy;

import java.util.*;

/** Reconsider an explicit management pause when facts change, or once a game day passes. */
final class EmeraldEnterpriseReview {
    private static final long DAY=24000;
    private record Pause(long version,long tick,Object facts,Map<String,String> choices,Map<String,Object> external) {}
    private final Map<UUID,Pause> pauses=new LinkedHashMap<>();

    boolean due(UUID enterprise,long version,long tick,Map<String,Object> facts,Map<String,String> choices) {
        return due(enterprise,version,tick,facts,choices,Map.of());
    }
    boolean due(UUID enterprise,long version,long tick,Map<String,Object> facts,Map<String,String> choices,Map<String,Object> external) {
        var p=pauses.get(enterprise);
        return p==null||p.version()!=version||tick<p.tick()||tick-p.tick()>=DAY
                ||!p.facts().equals(facts(facts))||!p.choices().equals(choices)
                ||external.entrySet().stream().anyMatch(e->!Objects.equals(p.external().get(e.getKey()),e.getValue()));
    }
    void pause(UUID enterprise,long version,long tick,Map<String,Object> facts,Map<String,String> choices) {
        pause(enterprise,version,tick,facts,choices,Map.of());
    }
    void pause(UUID enterprise,long version,long tick,Map<String,Object> facts,Map<String,String> choices,Map<String,Object> external) {
        if(!pauses.containsKey(enterprise)&&pauses.size()>=128)pauses.remove(pauses.keySet().iterator().next());
        var seen=new LinkedHashMap<String,Object>();var previous=pauses.get(enterprise);
        if(previous!=null&&previous.version()==version&&tick>=previous.tick())seen.putAll(previous.external());
        external.forEach((key,value)->{seen.remove(key);seen.put(key,snapshot(value));});
        while(seen.size()>128)seen.remove(seen.keySet().iterator().next());
        pauses.put(enterprise,new Pause(version,tick,facts(facts),Map.copyOf(choices),Collections.unmodifiableMap(seen)));
    }
    void clear(UUID enterprise) {pauses.remove(enterprise);}
    /** Only external facts already visible in the operator's four saved rounds; never another wallet. */
    static Map<String,Object> externalFacts(List<EmeraldEnterpriseBrainState.Event> events,UUID enterprise,UUID operator) {
        var out=new LinkedHashMap<String,Object>();
        for(var event:EmeraldEnterpriseService.recentActionEvents(events,enterprise,operator)){
            if(!event.provider().equals("jev-market-facts")||!event.choice().startsWith("MARKET:"))continue;
            var memory=EmeraldEnterpriseMarketMemory.decoded(event.result());
            if(!("ASK_QUOTE".equals(memory.get("source"))||"SELL".equals(memory.get("source")))
                    ||!(memory.get("buyer") instanceof String buyer))continue;
            try{if(UUID.fromString(buyer).equals(operator)){continue;}UUID.fromString(event.choice().substring(7));}
            catch(IllegalArgumentException invalid){continue;}
            var steps=(List<List<Object>>)memory.get("steps");
            var replies=steps.stream().filter(step->Set.of("TRAVEL","BUY","BID_LOT","BID")
                    .contains(((String)step.getFirst()).split(":",2)[0])).toList();
            var facts=new LinkedHashMap<String,Object>();
            if(memory.get("source").equals("ASK_QUOTE"))facts.put("requestedBy",buyer);
            if(!replies.isEmpty()){
                facts.put("buyer",buyer);facts.put("replies",replies);
                facts.put("posted",memory.get("posted"));facts.put("counter",memory.get("counter"));
            }
            var moved=(List<Number>)memory.get("moved");
            if(moved.stream().anyMatch(n->n.longValue()>0))facts.put("moved",moved);
            var end=(List<?>)memory.get("end");
            // A seller's own WAIT/DECLINE does not turn one ASK into a second external demand.
            String last=steps.isEmpty()?"":(String)steps.getLast().getFirst();
            boolean ownRefusal=Set.of("LOT:WAIT","PRICE:WAIT","SELL_COUNTER:WAIT","SELL_COUNTER:DECLINE").contains(last);
            if(end.getFirst()!=null&&!ownRefusal)facts.put("end",end);
            if(!facts.isEmpty())out.put(event.choice(),snapshot(facts));
        }
        return Collections.unmodifiableMap(out);
    }
    /** Comparison only: original immutable HTTP facts retain both exact progress values. */
    static Object foodClockBaseline(Map<String,Object> observation){
        var copy=new LinkedHashMap<>(observation);
        if(copy.get("ownMealClock") instanceof Map<?,?> clock){
            copy.put("ownMealClock",clockBaseline(clock));
        }
        if(copy.get("buyerFood") instanceof Map<?,?> food){
            var personal=new LinkedHashMap<Object,Object>(food);
            if(personal.get("ownMealClock") instanceof Map<?,?> clock)personal.put("ownMealClock",clockBaseline(clock));
            copy.put("buyerFood",personal);
        }
        return snapshot(copy);
    }
    private static Object clockBaseline(Map<?,?> clock){
        var meaningful=new LinkedHashMap<Object,Object>(clock);
        meaningful.remove("progressEligibleTicks");meaningful.remove("eligibleTicksUntilNextDue");
        return meaningful;
    }
    private static Object facts(Map<String,Object> observation) {
        var copy=new LinkedHashMap<>((Map<String,Object>)foodClockBaseline(observation));
        // The pause's own event and its timestamp are not a change in economic circumstances.
        copy.remove("recentOwnActions");
        // Elapsed progress informs ordinary requests; history and eligibility remain changed facts.
        // Age changes inform the next ordinary request; they do not create new paid reviews.
        if(copy.get("ownProductionAvailability") instanceof String production){
            int age=production.indexOf("; age=");
            if(age>=0)copy.put("ownProductionAvailability",production.substring(0,age));
        }
        return snapshot(copy);
    }
    private static Object snapshot(Object value) {
        if(value instanceof Map<?,?> m){var copy=new LinkedHashMap<Object,Object>();m.forEach((k,v)->copy.put(k,snapshot(v)));return Collections.unmodifiableMap(copy);}
        if(value instanceof List<?> l)return l.stream().map(EmeraldEnterpriseReview::snapshot).toList();
        return value;
    }
}
