package dev.zyzy.jev.city;

import java.util.*;
import net.minecraft.nbt.*;

/** Save-owned public office records, never an HTTP reply or a resident's consent. */
public record CitySuccession(boolean enabled,long charter,Vacancy vacancy,Nomination nomination,
                             List<String> results,long nextRequest) {
    public record Vacancy(UUID id,UUID former,long tick,long charter) {
        public Vacancy { Objects.requireNonNull(id);Objects.requireNonNull(former);if(tick<0||charter<1)throw invalid(); }
    }
    public record Nomination(UUID id,UUID candidate,long pointVersion,long published,long expires) {
        public Nomination {Objects.requireNonNull(id);Objects.requireNonNull(candidate);if(pointVersion<1||published<0||published>Long.MAX_VALUE-6000||expires!=published+6000)throw invalid();}
        public boolean open(long tick){return tick>=published&&tick<expires;}
    }
    public CitySuccession {
        results=List.copyOf(results);
        if(charter<0||enabled&&charter<1||nextRequest<0||results.size()>8||results.stream().anyMatch(s->s.length()>160)
                ||vacancy!=null&&(!enabled||vacancy.charter()!=charter)||nomination!=null&&vacancy==null)throw invalid();
    }
    public static CitySuccession disabled(){return new CitySuccession(false,0,null,null,List.of(),0);}
    public CitySuccession result(String value,long next,boolean clearVacancy){
        var rows=new ArrayList<>(results);rows.add(value);while(rows.size()>8)rows.removeFirst();
        return new CitySuccession(enabled,charter,clearVacancy?null:vacancy,null,rows,next);
    }
    public Map<String,Object> view(){
        var out=new LinkedHashMap<String,Object>();out.put("enabled",enabled);out.put("charterVersion",charter);out.put("vacancy",vacancy);
        out.put("nomination",nomination);out.put("recentResults",results);out.put("meaning","Public proposals only; no restored consent, navigation, income or private knowledge.");return out;
    }
    public NbtCompound write(){
        var n=new NbtCompound();n.putInt("schema",1);n.putBoolean("enabled",enabled);n.putLong("charter",charter);n.putLong("next",nextRequest);
        if(vacancy!=null){var v=new NbtCompound();v.putUuid("id",vacancy.id());v.putUuid("former",vacancy.former());v.putLong("tick",vacancy.tick());v.putLong("charter",vacancy.charter());n.put("vacancy",v);}
        if(nomination!=null){var v=new NbtCompound();v.putUuid("id",nomination.id());v.putUuid("candidate",nomination.candidate());v.putLong("pointVersion",nomination.pointVersion());v.putLong("published",nomination.published());v.putLong("expires",nomination.expires());n.put("nomination",v);}
        var rows=new NbtList();for(var r:results)rows.add(NbtString.of(r));n.put("results",rows);return n;
    }
    public static CitySuccession read(NbtCompound n){
        if(!n.contains("schema",3)||n.getInt("schema")!=1||!n.contains("enabled",1)||!n.contains("charter",4)||!n.contains("next",4)||!n.contains("results",9))throw invalid();
        byte enabled=n.getByte("enabled");if(enabled!=0&&enabled!=1)throw invalid();
        Vacancy vacancy=null;Nomination nomination=null;
        if(n.contains("vacancy")){if(!n.contains("vacancy",10))throw invalid();var v=n.getCompound("vacancy");uuid(v,"id");uuid(v,"former");longs(v,"tick","charter");vacancy=new Vacancy(v.getUuid("id"),v.getUuid("former"),v.getLong("tick"),v.getLong("charter"));}
        if(n.contains("nomination")){if(!n.contains("nomination",10))throw invalid();var v=n.getCompound("nomination");uuid(v,"id");uuid(v,"candidate");longs(v,"pointVersion","published","expires");nomination=new Nomination(v.getUuid("id"),v.getUuid("candidate"),v.getLong("pointVersion"),v.getLong("published"),v.getLong("expires"));}
        var list=(NbtList)n.get("results");if(list.size()>8||!list.isEmpty()&&list.getHeldType()!=8)throw invalid();var rows=new ArrayList<String>();for(int i=0;i<list.size();i++)rows.add(list.getString(i));
        return new CitySuccession(enabled==1,n.getLong("charter"),vacancy,nomination,rows,n.getLong("next"));
    }
    private static void uuid(NbtCompound n,String key){if(!n.containsUuid(key))throw invalid();}
    private static void longs(NbtCompound n,String...keys){for(var k:keys)if(!n.contains(k,4))throw invalid();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("succession-state-invalid");}
}
