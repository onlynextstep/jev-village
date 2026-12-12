package dev.zyzy.jev.debug;

import com.google.gson.Gson;
import dev.zyzy.jev.JevMinecraft;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Opt-in local diagnostics only; callers are the original server-thread candidate chain. */
public final class LaborCandidateTrace {
    private static final boolean ENABLED=Boolean.getBoolean("jev.debug.laborCandidate");
    private static final AtomicLong IDS=new AtomicLong();
    private static final Gson JSON=new com.google.gson.GsonBuilder().serializeNulls().create();
    private LaborCandidateTrace(){ }
    public static final class Trace {
        private final LinkedHashMap<String,Object> row=new LinkedHashMap<>();
        private String firstFalse;
        private Trace() { }
        public String firstBlocker() { return firstFalse; }
        private Trace(ServerWorld world,UUID actor,UUID city,BlockPos crop,BlockPos store,Object source){
            row.put("id",IDS.incrementAndGet());row.put("tick",world.getTime());row.put("actor",String.valueOf(actor));
            row.put("city",String.valueOf(city));row.put("crop",String.valueOf(crop));row.put("store",String.valueOf(store));row.put("source",String.valueOf(source));
        }
    }
    /** A single local check, independent of logging and without any world reads. */
    public static Trace preview() { return new Trace(); }
    public static Trace begin(ServerWorld world,UUID actor,UUID city,BlockPos crop,BlockPos store,Object source){
        return ENABLED?new Trace(world,actor,city,crop,store,source):null;
    }
    public static boolean check(Trace trace,String condition,boolean actual){
        if(trace!=null&&!actual&&trace.firstFalse==null)trace.firstFalse=condition;return actual;
    }
    public static boolean blocked(Trace trace,String condition,boolean actual){check(trace,condition,!actual);return actual;}
    public static void fact(Trace trace,String key,Object actual){if(trace!=null)trace.row.put(key,actual);}
    public static boolean finish(Trace trace,boolean result){
        if(trace!=null){trace.row.put("event","canLaborCommute");trace.row.put("result",result);trace.row.put("firstFalse",trace.firstFalse);JevMinecraft.LOGGER.info("[DEBUG-labor-candidate] {}",JSON.toJson(trace.row));}return result;
    }
    public static void observed(ServerWorld world,UUID actor,UUID city,BlockPos crop,BlockPos store,String guard,boolean blocked,Boolean valid,Boolean mature){
        if(!ENABLED)return;var trace=new Trace(world,actor,city,crop,store,"not-yet-selected");
        trace.row.put("event",crop==null?"candidateReadiness":"fieldObservation");trace.row.put("guard",guard);trace.row.put("blocked",blocked);trace.row.put("validObservation",valid);trace.row.put("mature",mature);
        JevMinecraft.LOGGER.info("[DEBUG-labor-candidate] {}",JSON.toJson(trace.row));
    }
}
