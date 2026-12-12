package dev.zyzy.jev.city;

import java.util.*;
import net.minecraft.util.math.BlockPos;

/** Bounded register geometry, never world state, consent, a route or a reservation. */
final class PublicAssetSurveyWindow {
    static final Comparator<BlockPos> ORDER=Comparator.comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
    record Anchor(BlockPos position,String purpose,boolean nearby,List<CityRegistryState.CropPlot> group,List<BlockPos> feet,
                  Map<BlockPos,CityRegistryState.CropPlot> pairs) {
        Anchor{position=position.toImmutable();group=List.copyOf(group);feet=List.copyOf(feet);pairs=Map.copyOf(pairs);}
        Anchor(BlockPos p,String purpose,boolean nearby){this(p,purpose,nearby,List.of(),List.of(),Map.of());}
        boolean farm(){return !group.isEmpty();}
        boolean common(){return purpose.equals("public_farm_store_geometry");}
    }
    private record CommonFoot(BlockPos position,CityRegistryState.CropPlot crop,double midpointDistance) { }
    record Page(long oldCursor,long farmCursor,int oldTotal,int farmTotal,int oldCount,int farmCount,
                int registered,List<Anchor> selected,List<Map<String,Object>> excluded) {
        Page{selected=List.copyOf(selected);excluded=List.copyOf(excluded);}
    }
    private long oldCursor,farmCursor;
    private Page committed;
    void reset(){oldCursor=farmCursor=0;committed=null;}
    Page page(List<Anchor> old,List<CityRegistryState.CropPlot> plots){return page(old,plots,null);}
    Page page(List<Anchor> old,List<CityRegistryState.CropPlot> plots,BlockPos store){
        if(plots.size()>32||old.size()>18)throw new IllegalArgumentException("survey-register-bound");
        var groups=groups(plots);int oldCount=Math.min(4,old.size()),farmCount=Math.min(4,groups.size());
        int spare=8-oldCount-farmCount;int more=Math.min(spare,old.size()-oldCount);oldCount+=more;spare-=more;
        farmCount+=Math.min(spare,groups.size()-farmCount);
        var selected=new ArrayList<Anchor>();var includedOld=new HashSet<Integer>();var includedFarms=new HashSet<Integer>();
        for(int i=0;i<oldCount;i++){int index=(int)Math.floorMod(oldCursor+i,old.size());selected.add(old.get(index));includedOld.add(index);}
        var allPlots=new HashSet<BlockPos>();plots.forEach(p->allPlots.add(p.pos()));
        for(int i=0;i<farmCount;i++){
            long absolute=farmCursor+i;int index=(int)Math.floorMod(absolute,groups.size());var group=groups.get(index);
            var boundary=new TreeSet<BlockPos>(ORDER);
            for(var plot:group)for(var foot:List.of(plot.pos().north(),plot.pos().east(),plot.pos().south(),plot.pos().west()))if(!allPlots.contains(foot))boundary.add(foot);
            long round=absolute/groups.size();boolean common=store!=null&&round%2==1;
            long kindRound=store==null?round:round/2;
            var feet=new ArrayList<BlockPos>();var pairs=new LinkedHashMap<BlockPos,CityRegistryState.CropPlot>();
            if(common){
                var choices=commonFeet(group,store,allPlots);
                for(int j=0;j<Math.min(4,choices.size());j++){
                    var choice=choices.get((int)Math.floorMod(kindRound*4+j,choices.size()));
                    feet.add(choice.position());pairs.put(choice.position(),choice.crop());
                }
            }else{
                var ordered=List.copyOf(boundary);
                for(int j=0;j<Math.min(4,ordered.size());j++)feet.add(ordered.get((int)Math.floorMod(kindRound*4+j,ordered.size())));
            }
            selected.add(new Anchor(group.getFirst().pos(),common?"public_farm_store_geometry":"public_farm",false,group,feet,pairs));includedFarms.add(index);
        }
        var excluded=new ArrayList<Map<String,Object>>();
        for(int i=0;i<old.size();i++)if(!includedOld.contains(i))excluded.add(Map.of("purpose",old.get(i).purpose(),"anchor",old.get(i).position().toShortString(),"reason","window-excluded"));
        for(int i=0;i<groups.size();i++)if(!includedFarms.contains(i))excluded.add(Map.of("purpose","public_farm","anchor",groups.get(i).getFirst().pos().toShortString(),"reason","window-excluded"));
        return new Page(oldCursor,farmCursor,old.size(),groups.size(),oldCount,farmCount,plots.size(),selected,excluded);
    }
    /** At most 75 arithmetic points per registered plot; no terrain, crops, stock or residents are read. */
    private static List<CommonFoot> commonFeet(List<CityRegistryState.CropPlot> group,BlockPos store,Set<BlockPos> allPlots){
        var choices=new ArrayList<CommonFoot>();var barrel=net.minecraft.util.math.Vec3d.ofCenter(store);
        for(var crop:group){
            var field=net.minecraft.util.math.Vec3d.ofCenter(crop.pos());if(field.squaredDistanceTo(barrel)>48*48)continue;
            var midpoint=barrel.add(field).multiply(.5);int x=(int)Math.floor(midpoint.x),z=(int)Math.floor(midpoint.z);
            var heights=new LinkedHashSet<Integer>(List.of(store.getY()+1,crop.pos().getY(),(int)Math.floor(midpoint.y)));
            for(int y:heights)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
                var foot=new BlockPos(x+dx,y,z+dz);var body=net.minecraft.util.math.Vec3d.ofBottomCenter(foot);
                if(!allPlots.contains(foot)&&body.squaredDistanceTo(barrel)<=24*24&&body.squaredDistanceTo(field)<=24*24)
                    choices.add(new CommonFoot(foot,crop,body.squaredDistanceTo(midpoint)));
            }
        }
        choices.sort(Comparator.comparingDouble(CommonFoot::midpointDistance).thenComparing(CommonFoot::position,ORDER)
                .thenComparing(c->c.crop().pos(),ORDER));
        var unique=new LinkedHashMap<BlockPos,CommonFoot>();for(var choice:choices)unique.putIfAbsent(choice.position(),choice);
        return List.copyOf(unique.values());
    }
    boolean commit(Page page){
        if(page==null||page==committed||page.oldCursor()!=oldCursor||page.farmCursor()!=farmCursor)return false;
        oldCursor=Math.addExact(oldCursor,page.oldCount());farmCursor=Math.addExact(farmCursor,page.farmCount());committed=page;return true;
    }
    private static List<List<CityRegistryState.CropPlot>> groups(List<CityRegistryState.CropPlot> plots){
        var left=new ArrayList<>(plots);left.sort(Comparator.comparing(CityRegistryState.CropPlot::pos,ORDER).thenComparing(p->p.type().name()));
        var groups=new ArrayList<List<CityRegistryState.CropPlot>>();
        while(!left.isEmpty()){
            var group=new ArrayList<CityRegistryState.CropPlot>();group.add(left.removeFirst());
            for(int i=0;i<group.size();i++){
                var seed=group.get(i);
                for(var iterator=left.iterator();iterator.hasNext();){var p=iterator.next();
                    if(p.type()==seed.type()&&p.pos().getY()==seed.pos().getY()
                            &&Math.abs(p.pos().getX()-seed.pos().getX())+Math.abs(p.pos().getZ()-seed.pos().getZ())==1){group.add(p);iterator.remove();}}
            }
            group.sort(Comparator.comparing(CityRegistryState.CropPlot::pos,ORDER));groups.add(List.copyOf(group));
        }
        return List.copyOf(groups);
    }
}
