package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Bounded facts from this boot, never a permission or a complete employment history. */
public final class CityFoodWorkFeedback {
    public enum Status { DECLINED, CANCELLED, COMPLETED, FAILED }
    public record Entry(long tick,Action action,Status status,String diagnostic,String resident) {
        public Entry(long tick,Action action,Status status,String diagnostic) {
            this(tick,action,status,diagnostic,null);
        }
        public Entry {
            Objects.requireNonNull(action);Objects.requireNonNull(status);Objects.requireNonNull(diagnostic);
            if(tick<0||action!=Action.FARM&&action!=Action.BAKE&&action!=Action.STORE
                    ||!diagnostic.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,95}")
                    ||resident!=null&&!resident.matches("r[0-9a-f]{16}"))
                throw new IllegalArgumentException("invalid-public-food-result");
        }
    }

    private final ArrayDeque<Entry> entries=new ArrayDeque<>();
    private UUID city,leader;
    private long epoch=-1;

    public void bind(UUID city,UUID leader,long epoch) {
        Objects.requireNonNull(city);Objects.requireNonNull(leader);
        if(epoch<0)throw new IllegalArgumentException("invalid-city-epoch");
        if(!city.equals(this.city)||!leader.equals(this.leader)||epoch!=this.epoch)entries.clear();
        this.city=city;this.leader=leader;this.epoch=epoch;
    }

    public void clear() { entries.clear();city=null;leader=null;epoch=-1; }

    public void record(long tick,Action action,Status status,String diagnostic) {
        record(tick,action,status,diagnostic,null);
    }

    public void record(long tick,Action action,Status status,String diagnostic,String resident) {
        if(city==null)throw new IllegalStateException("unbound-public-food-feedback");
        entries.addLast(new Entry(tick,action,status,diagnostic,resident));
        while(entries.size()>8)entries.removeFirst();
    }

    public List<Entry> recent(long tick) {
        if(tick<0)throw new IllegalArgumentException("invalid-observation-tick");
        return entries.stream().filter(entry->entry.tick()<=tick).toList();
    }

    /** Same-city pseudonym for public intent/results only; never an asset or work permission. */
    public static String residentAlias(UUID city,UUID resident) {
        Objects.requireNonNull(city);Objects.requireNonNull(resident);
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(
                    (city+":"+resident).getBytes(StandardCharsets.UTF_8));
            return "r"+HexFormat.of().formatHex(digest,0,8);
        } catch(NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("missing-sha256",impossible);
        }
    }
}
