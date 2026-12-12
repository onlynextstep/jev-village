package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import dev.zyzy.jev.village.LaborSnapshot.SeedSource;

/** One city's fixed public terms; never a worker's consent or a resource guarantee. */
public record PublicLaborNotice(UUID id,UUID city,UUID chief,UUID treasury,BlockPos point,long pointVersion,long pointPublished,
        BlockPos crop,BlockPos store,SeedSource seedSource,int wage,long version,long publishedTick,long expiresTick,
        String scope,Status status) {
    public static final long LIFETIME=6000;
    public enum Status { OPEN,CLAIMED,WITHDRAWN,EXPIRED,INVALIDATED }
    public PublicLaborNotice {
        if(id==null||city==null||chief==null||treasury==null||point==null||crop==null||store==null||seedSource==null||status==null
                ||pointVersion<1||pointPublished<0||wage<1||wage>64||version<1||publishedTick<0||publishedTick>Long.MAX_VALUE-LIFETIME
                ||expiresTick!=publishedTick+LIFETIME||scope==null||scope.isBlank()||scope.length()>16384)
            throw new IllegalArgumentException("economy-public-notice-invalid");
        point=point.toImmutable();crop=crop.toImmutable();store=store.toImmutable();
    }
    public boolean open(long now){return status==Status.OPEN&&now>=publishedTick&&now<expiresTick;}
    public PublicLaborNotice finish(Status next){
        if(status!=Status.OPEN||next==Status.OPEN)throw new IllegalStateException("economy-public-notice-terminal");
        return new PublicLaborNotice(id,city,chief,treasury,point,pointVersion,pointPublished,crop,store,seedSource,wage,version,publishedTick,expiresTick,scope,next);
    }
    public Map<String,Object> view(){
        var out=new LinkedHashMap<String,Object>();out.put("id",id.toString());out.put("version",version);out.put("status",status.name());
        out.put("point",EmeraldLaborState.AssetObservation.position(point));out.put("crop",EmeraldLaborState.AssetObservation.position(crop));
        out.put("store",EmeraldLaborState.AssetObservation.position(store));out.put("seedSource",seedSource.name());out.put("wage",wage);
        out.put("publishedTick",publishedTick);out.put("expiresTick",expiresTick);out.put("currentMaturity",null);out.put("currentFunds",null);
        return Collections.unmodifiableMap(out);
    }
    NbtCompound write(){
        var n=new NbtCompound();n.putUuid("id",id);n.putUuid("city",city);n.putUuid("chief",chief);n.putUuid("treasury",treasury);
        n.putLong("point",point.asLong());n.putLong("pointVersion",pointVersion);n.putLong("pointPublished",pointPublished);
        n.putLong("crop",crop.asLong());n.putLong("store",store.asLong());n.putString("seedSource",seedSource.name());n.putInt("wage",wage);
        n.putLong("version",version);n.putLong("published",publishedTick);n.putLong("expires",expiresTick);n.putString("scope",scope);n.putString("status",status.name());return n;
    }
    static PublicLaborNotice read(NbtCompound n){
        for(var key:List.of("id","city","chief","treasury"))if(!n.containsUuid(key))throw new IllegalArgumentException("economy-public-notice-invalid");
        for(var key:List.of("point","pointVersion","pointPublished","crop","store","version","published","expires"))
            if(!n.contains(key,4))throw new IllegalArgumentException("economy-public-notice-invalid");
        if(!n.contains("wage",3))throw new IllegalArgumentException("economy-public-notice-invalid");
        for(var key:List.of("seedSource","scope","status"))if(!n.contains(key,8))throw new IllegalArgumentException("economy-public-notice-invalid");
        return new PublicLaborNotice(n.getUuid("id"),n.getUuid("city"),n.getUuid("chief"),n.getUuid("treasury"),BlockPos.fromLong(n.getLong("point")),
                n.getLong("pointVersion"),n.getLong("pointPublished"),BlockPos.fromLong(n.getLong("crop")),BlockPos.fromLong(n.getLong("store")),
                SeedSource.valueOf(n.getString("seedSource")),n.getInt("wage"),n.getLong("version"),n.getLong("published"),n.getLong("expires"),n.getString("scope"),Status.valueOf(n.getString("status")));
    }
    public record Receipt(UUID city,UUID chief,UUID worker,UUID notice,long version,long tick,String action,String result) {
        public Receipt {
            if(city==null||chief==null||notice==null||version<1||tick<0
                    ||!Set.of("PUBLISH","KEEP","WITHDRAW","REPLACE","READ","APPLY","WAIT","EXPIRE","INVALIDATE").contains(action)
                    ||!Set.of("POSTED","RETAINED","WITHDRAWN","REPLACED","NOT_ESTABLISHED","CLAIMED","WAIT","EXPIRED","INVALIDATED").contains(result))
                throw new IllegalArgumentException("economy-public-notice-result-invalid");
        }
        public Map<String,Object> view(){
            boolean unpublished=(action.equals("PUBLISH")||action.equals("REPLACE"))&&result.equals("NOT_ESTABLISHED");
            var out=new LinkedHashMap<String,Object>();out.put("noticeId",unpublished?null:notice.toString());out.put("version",unpublished?null:version);out.put("tick",tick);
            out.put("localProposalId",unpublished?notice.toString():null);out.put("proposedVersion",unpublished?version:null);
            Boolean created=unpublished?Boolean.FALSE:(action.equals("PUBLISH")||action.equals("REPLACE"))&&result.equals("POSTED")?Boolean.TRUE:null;
            out.put("created",created);
            out.put("action",action);out.put("result",result);out.put("resident",worker==null?null:dev.zyzy.jev.city.CityFoodWorkFeedback.residentAlias(city,worker));
            out.put("workPerformed",0);out.put("paidEmeralds",0);out.put("deliveredCarrots",0);return Collections.unmodifiableMap(out);
        }
        NbtCompound write(){var n=new NbtCompound();n.putUuid("city",city);n.putUuid("chief",chief);if(worker!=null)n.putUuid("worker",worker);
            n.putUuid("notice",notice);n.putLong("version",version);n.putLong("tick",tick);n.putString("action",action);n.putString("result",result);return n;}
        static Receipt read(NbtCompound n){
            if(!n.containsUuid("city")||!n.containsUuid("chief")||!n.containsUuid("notice")||!n.contains("version",4)||!n.contains("tick",4)
                    ||!n.contains("action",8)||!n.contains("result",8))throw new IllegalArgumentException("economy-public-notice-result-invalid");
            return new Receipt(n.getUuid("city"),n.getUuid("chief"),n.containsUuid("worker")?n.getUuid("worker"):null,n.getUuid("notice"),n.getLong("version"),n.getLong("tick"),n.getString("action"),n.getString("result"));
        }
    }
}
