package dev.zyzy.jev.city;

import dev.zyzy.jev.debug.NavigationPreviewAccess;
import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState;
import dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.Account;
import dev.zyzy.jev.village.ChiefSnapshot;
import dev.zyzy.jev.village.VillageChiefService;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Chief-owned, temporary physical investigation. Arrival never creates inventory knowledge. */
public final class CityChiefSurvey {
    public record CommonTarget(Account treasury,CityRegistryState.CropPlot crop) { }
    /** This boot's exact known institutional address; never a persisted route permit. */
    public record PublicPointTarget(ServerWorld world,UUID city,UUID chief,long epoch,long noticeVersion,BlockPos point) {
        public PublicPointTarget {
            Objects.requireNonNull(world);Objects.requireNonNull(city);Objects.requireNonNull(chief);point=Objects.requireNonNull(point).toImmutable();
            if(epoch<0||noticeVersion<1)throw new IllegalArgumentException("survey-public-point-binding");
        }
    }
    public record Target(BlockPos position, String purpose, ChiefSnapshot.SurveySite observation,List<CityRegistryState.CropPlot> group,CommonTarget common,PublicPointTarget publicPoint) {
        public Target(BlockPos position,String purpose,ChiefSnapshot.SurveySite observation){this(position,purpose,observation,List.of(),null,null);}
        public Target(BlockPos position,String purpose,ChiefSnapshot.SurveySite observation,List<CityRegistryState.CropPlot> group){this(position,purpose,observation,group,null,null);}
        public Target(BlockPos position,String purpose,ChiefSnapshot.SurveySite observation,List<CityRegistryState.CropPlot> group,CommonTarget common){this(position,purpose,observation,group,common,null);}
        public Target {
            position = position.toImmutable();
            group=List.copyOf(group);
            if (observation == null || !observation.purpose().equals(purpose)) throw new IllegalArgumentException("survey target");
            boolean farm=purpose.equals("public_farm")||purpose.equals("public_farm_store_geometry");
            if(farm!=!group.isEmpty()||purpose.equals("public_farm_store_geometry")!=(common!=null)
                    ||common!=null&&(!group.contains(common.crop())||common.treasury()==null))throw new IllegalArgumentException("survey-register-target");
            if(purpose.equals("public_point")!=(publicPoint!=null)||publicPoint!=null&&!position.equals(publicPoint.point()))
                throw new IllegalArgumentException("survey-public-point-target");
        }
    }
    public record Capture(List<Target> targets,ChiefSnapshot.SurveyWindow window,long revision){public Capture{targets=List.copyOf(targets);}}
    record FarmFoot(BlockPos registeredPosition,BlockPos position,CommonTarget common,boolean normalized) { }
    private record FootBinding(BlockPos position,CommonTarget common) { }

    /** The original page is unchanged: exhaust its feet before trying one ground height per same column. */
    static FarmFoot evaluateFarmFeet(PublicAssetSurveyWindow.Anchor entry,Account treasury,
                                    Function<BlockPos,BlockPos> ground,Function<FarmFoot,String> problem,
                                    BiConsumer<FarmFoot,String> diagnostic){
        var original=new ArrayList<FarmFoot>();
        for(var foot:entry.feet())original.add(new FarmFoot(foot,foot,
                entry.common()?new CommonTarget(treasury,entry.pairs().get(foot)):null,false));
        var checked=new HashSet<FootBinding>();
        for(int pass=0;pass<2;pass++)for(var source:original){
            var position=pass==0?source.position():ground.apply(source.registeredPosition());
            var candidate=new FarmFoot(source.registeredPosition(),position,source.common(),pass==1);
            String rejection;
            if(position==null)rejection="ground-unavailable";
            else if(pass==1&&position.equals(source.registeredPosition()))rejection="ground-unchanged";
            else if(!checked.add(new FootBinding(position,candidate.common())))rejection="duplicate";
            else rejection=problem.apply(candidate);
            diagnostic.accept(candidate,rejection);
            if(rejection==null)return candidate;
        }
        return null;
    }
    private final VillagerEntity chief;
    private final OwnedRouteDoors doors=new OwnedRouteDoors();
    private final OwnedRouteRecalculation.Diagnostic recalculation=new OwnedRouteRecalculation.Diagnostic();
    private String lastInstall="unknown";
    private Long lastDiagnosticTick;
    private Boolean lastOwnWalk,lastOwnBrainPath,lastOwnNativePath;
    private BlockPos lastSelected,lastNativeTarget,lastPathTarget,lastPathEnd;
    private record Visit(String result, int movementCount) { }
    private final PublicAssetSurveyWindow windows=new PublicAssetSurveyWindow();
    private PublicAssetSurveyWindow.Page page;
    private Capture capture;
    private Account windowTreasury;
    private CityRegistryState.PublicPointNotice windowPublicPoint;
    private long captureRevision;
    private String windowResult="unknown";
    private List<Map<String,Object>> windowDetails=List.of();
    private final Map<BlockPos, Visit> results = new LinkedHashMap<>();
    private ServerWorld world;
    private UUID cityId;
    private long epoch;
    public record Completion(UUID token,String result,boolean moved) { }
    private UUID token;
    private Completion completion;
    private Target target;
    private WalkTarget walk;
    private Path path;
    private Vec3d start;
    private long until, accepted, moved, arrived, cancelled, previewChecks, previewChanges;
    private boolean movementRecorded;
    private long captureTick = -1;
    private boolean captureComplete;
    private int publicConsidered, nearbyConsidered, publicCandidates, nearbyCandidates;
    private int geometryRejected, previewRejected, endpointRejected;
    private String outcome = "none";
    private String lastAcceptedPurpose = "none";

    @FunctionalInterface public interface Installer {
        PublicLaborRoutineHandoff.Installed install(BlockPos destination,java.util.function.Predicate<Path> legal,
                java.util.function.Consumer<OwnedRouteInstallation.Result> nativeDiagnostic);
    }
    private final Installer installer;
    public CityChiefSurvey(VillagerEntity chief) {
        this(chief,(destination,legal,diagnostic)->PublicLaborRoutineHandoff.install(chief,destination,legal,null,()->{},diagnostic));
    }
    public CityChiefSurvey(VillagerEntity chief,Installer installer) { this.chief=chief;this.installer=Objects.requireNonNull(installer); }
    public boolean active() { return target != null; }

    private boolean routeContext(boolean contextAvailable){
        if (!active() || !contextAvailable || chief.getWorld() != world || !world.getServer().isOnThread()
                || world.getEntity(chief.getUuid()) != chief || world.getTime() >= until) return false;
        var registry = CityRegistryState.get(world);var city = registry.residentOwner(chief.getUuid());
        return available(world, city) && city.id().equals(cityId) && registry.knowledgeEpoch(cityId) == epoch
                && city.allowsEdit(target.position()) && world.isChunkLoaded(target.position())
                && (target.common()==null||commonBindingAvailable(world,city,target.common()))
                && publicPointBindingAvailable(world,city,target.publicPoint());
    }
    /** Hold only the three exact objects of this authorized route. */
    public boolean holdsNavigation(boolean contextAvailable) {
        return routeContext(contextAvailable)
                && chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == walk
                && chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null) == path
                && chief.getNavigation().getCurrentPath() == path;
    }
    public OwnedRouteRecalculation.Permit nativeRecalculation(java.util.function.BooleanSupplier context){
        if(!active()||!holdsNavigation(context.getAsBoolean()))return null;
        var selected=target;var originalToken=token;var oldPath=path;var oldWalk=walk;
        return new OwnedRouteRecalculation.Permit(chief,oldWalk,oldPath,selected.position(),
                ()->target==selected&&token==originalToken&&path==oldPath&&walk==oldWalk,
                ()->routeContext(context.getAsBoolean()),
                found->publicPointBindingAvailable(world,CityRegistryState.get(world).residentOwner(chief.getUuid()),selected.publicPoint())
                        &&validPath(world,CityRegistryState.get(world).residentOwner(chief.getUuid()),selected.position(),found),
                found->path=found,()->cancel(originalToken,"unavailable"),recalculation);
    }

    public void runDoors(boolean context) {
        if(!holdsNavigation(context))return;
        var city=CityRegistryState.get(world).residentOwner(chief.getUuid());
        doors.attempt(chief,world,walk,path,pos->city.allowsEdit(pos)&&!world.isOutOfHeightLimit(pos)&&world.isChunkLoaded(pos)&&world.getWorldBorder().contains(pos));
    }
    private void captureDiagnostic(BlockPos selected){
        lastDiagnosticTick=chief.getWorld() instanceof ServerWorld currentWorld?currentWorld.getTime():null;
        var current=chief.getNavigation().getCurrentPath();lastSelected=selected;lastNativeTarget=chief.getNavigation().getTargetPos();
        lastPathTarget=current==null?null:current.getTarget();lastPathEnd=current==null||current.getEnd()==null?null:current.getEnd().getBlockPos();
        if(active()){lastOwnWalk=chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null)==walk;
            lastOwnBrainPath=chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null)==path;lastOwnNativePath=current==path;}
        else lastOwnWalk=lastOwnBrainPath=lastOwnNativePath=null;
    }
    public List<Target> candidates(CityRegistryState.City city) {
        var captured=capture(city);return captured==null?List.of():captured.targets();
    }
    public Capture capture(CityRegistryState.City city) {
        if (active() || !(chief.getWorld() instanceof ServerWorld current) || !available(current, city)) return null;
        var navigation = chief.getNavigation();
        var access = (NavigationPreviewAccess)navigation;
        var before = access.jev$navigationPreviewSnapshot();
        var beforePath = navigation.getCurrentPath();
        var beforeWalk = chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        try {
            return captureCandidates(current, city);
        } finally {
            previewChecks++;
            if (!before.equals(access.jev$navigationPreviewSnapshot()) || navigation.getCurrentPath() != beforePath
                    || chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) != beforeWalk)
                previewChanges++;
        }
    }

    public boolean commit(Capture expected,boolean noCandidate){
        if(expected==null||expected!=capture||page==null||!captureComplete||!(chief.getWorld() instanceof ServerWorld current)||!available(current,CityRegistryState.get(current).residentOwner(chief.getUuid()))
                ||current!=world||CityRegistryState.get(current).knowledgeEpoch(cityId)!=epoch||noCandidate&&!expected.targets().isEmpty())return false;
        var city=CityRegistryState.get(current).residentOwner(chief.getUuid());
        if(expected.targets().stream().anyMatch(t->!publicPointBindingAvailable(current,city,t.publicPoint())))return false;
        if(!windows.commit(page))return false;windowResult=noCandidate?"no-candidate":"pending";return true;
    }
    private Capture captureCandidates(ServerWorld current, CityRegistryState.City city) {
        bind(current, city);
        captureTick = current.getTime(); captureComplete = false;
        publicConsidered = nearbyConsidered = publicCandidates = nearbyCandidates = 0;
        geometryRejected = previewRejected = endpointRejected = 0;
        var anchors = new ArrayList<PublicAssetSurveyWindow.Anchor>();
        for (var barrel : city.barrels()) anchors.add(new PublicAssetSurveyWindow.Anchor(barrel, "public_store", false));
        anchors.add(new PublicAssetSurveyWindow.Anchor(city.center(), "public_square", false));
        int reach = Math.min(24, city.radius());
        anchors.add(new PublicAssetSurveyWindow.Anchor(city.center().north(reach), "north", false));
        anchors.add(new PublicAssetSurveyWindow.Anchor(city.center().east(reach), "east", false));
        anchors.add(new PublicAssetSurveyWindow.Anchor(city.center().south(reach), "south", false));
        anchors.add(new PublicAssetSurveyWindow.Anchor(city.center().west(reach), "west", false));
        int nearbyReach = Math.min(8, city.radius());
        BlockPos body = chief.getBlockPos();
        anchors.add(new PublicAssetSurveyWindow.Anchor(body.north(nearbyReach), "near_north", true));
        anchors.add(new PublicAssetSurveyWindow.Anchor(body.east(nearbyReach), "near_east", true));
        anchors.add(new PublicAssetSurveyWindow.Anchor(body.south(nearbyReach), "near_south", true));
        anchors.add(new PublicAssetSurveyWindow.Anchor(body.west(nearbyReach), "near_west", true));
        if(windowPublicPoint!=null)anchors.add(new PublicAssetSurveyWindow.Anchor(windowPublicPoint.point(),"public_point",false));
        var plots=CityRegistryState.get(current).cropPlots(city.id());
        page=windows.page(anchors,plots,windowTreasury==null?null:windowTreasury.barrelPos());windowResult="uncommitted";
        var details=new ArrayList<Map<String,Object>>(page.excluded());
        var found = new ArrayList<Target>();
        var considered = new HashSet<BlockPos>();
        var endpoints = new HashSet<BlockPos>();
        // Geometry is public; no resident lookup, inventory read or synthetic report here.
        int oldAccepted=0,farmAccepted=0;
        for (var entry : page.selected()) {
            if(entry.purpose().equals("public_point")){
                publicConsidered++;
                var binding=new PublicPointTarget(current,city.id(),chief.getUuid(),epoch,windowPublicPoint.version(),windowPublicPoint.point());
                String rejection=!entry.position().equals(binding.point())||!publicPointBindingAvailable(current,city,binding)?"address-unavailable":standingProblem(current,city,binding.point());
                Path route=rejection==null?preview(current,city,binding.point()):null;
                if(rejection==null&&(route==null||!validPath(current,city,binding.point(),route)))rejection="path-rejected";
                if(rejection==null){
                    var previous=results.getOrDefault(binding.point(),new Visit("unvisited",0));
                    int distance=(int)Math.sqrt(chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(binding.point())));
                    var observation=new ChiefSnapshot.SurveySite("i"+found.size(),"public_point",distance,previous.result(),previous.movementCount());
                    found.add(new Target(binding.point(),"public_point",observation,List.of(),null,binding));oldAccepted++;publicCandidates++;
                }
                details.add(Map.of("anchor",entry.position().toShortString(),"purpose","public_point","noticeVersion",binding.noticeVersion(),"reason",rejection==null?"accepted":rejection));
                // The exact institutional point and a generic square may share coordinates but bind different purposes.
                continue;
            }
            if(entry.farm()){
                var selected=evaluateFarmFeet(entry,windowTreasury,foot->groundFoot(current,city,foot),candidate->{
                    var foot=candidate.position();String rejection=standingProblem(current,city,foot);
                    if(rejection==null&&candidate.common()!=null)rejection=commonProblem(current,city,foot,candidate.common());
                    Path route=rejection==null?preview(current,city,foot):null;
                    if(rejection==null&&(route==null||!validPath(current,city,foot,route)))rejection="path-rejected";
                    if(rejection==null&&!endpoints.add(foot))rejection="duplicate";
                    return rejection;
                },(candidate,rejection)->{
                    var detail=new LinkedHashMap<String,Object>();detail.put("anchor",entry.position().toShortString());
                    detail.put("registeredFoot",candidate.registeredPosition().toShortString());
                    detail.put("foot",candidate.position()==null?null:candidate.position().toShortString());
                    detail.put("heightSource",candidate.normalized()?"MOTION_BLOCKING_NO_LEAVES":"registered");
                    detail.put("purpose",entry.purpose());detail.put("reason",rejection==null?"accepted":rejection);
                    var common=candidate.common();
                    if(common!=null){detail.put("pairedRegisteredCrop",common.crop().pos().toShortString());detail.put("registeredStore",common.treasury().barrelPos().toShortString());}
                    details.add(Collections.unmodifiableMap(detail));
                });
                if(selected!=null){
                    var foot=selected.position();
                    var previous=results.getOrDefault(foot,new Visit("unvisited",0));int distance=(int)Math.sqrt(chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(foot)));
                    var observation=new ChiefSnapshot.SurveySite("i"+found.size(),entry.purpose(),distance,previous.result(),previous.movementCount(),
                            "public-asset-register-current-read",entry.group().getFirst().type().cropName(),captureTick);
                    found.add(new Target(foot,entry.purpose(),observation,entry.group(),selected.common()));farmAccepted++;
                }
                if(selected==null&&entry.feet().isEmpty()){
                    boolean disjoint=entry.common()&&entry.group().stream().allMatch(p->p.pos().getSquaredDistance(windowTreasury.barrelPos())>48*48);
                    details.add(Map.of("anchor",entry.position().toShortString(),"purpose",entry.purpose(),"reason",disjoint?"register-distance-disjoint":"standing-space"));
                }
                continue;
            }
            var anchor = entry.position();
            if (!considered.add(anchor)){details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason","duplicate"));continue;}
            if (entry.nearby()) nearbyConsidered++; else publicConsidered++;
            if (!city.allowsEdit(anchor) || !current.isChunkLoaded(anchor)) { geometryRejected++;details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason",!city.allowsEdit(anchor)?"permission":"unloaded"));continue; }
            // A nearby column may have a walkable interior below its topmost surface. Let vanilla normalize it.
            var ground = entry.nearby() ? anchor : new BlockPos(anchor.getX(),
                    current.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, anchor.getX(), anchor.getZ()), anchor.getZ());
            if (!validDestination(current, city, ground)) { geometryRejected++;details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason","geometry-rejected"));continue; }
            Path preview = preview(current, city, ground);
            if (preview == null) { previewRejected++;details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason","path-rejected"));continue; }
            BlockPos endpoint = preview.getEnd().getBlockPos();
            double distance = chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(endpoint));
            if (distance <= 4 || distance > 48 * 48 || !endpoints.add(endpoint)) { endpointRejected++;details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason","endpoint-rejected"));continue; }
            var previous = results.getOrDefault(endpoint, new Visit("unvisited", 0));
            var observation = new ChiefSnapshot.SurveySite("i" + found.size(), entry.purpose(),
                    Math.min(48, (int)Math.sqrt(distance)), previous.result(), previous.movementCount());
            found.add(new Target(endpoint, entry.purpose(), observation));
            oldAccepted++;details.add(Map.of("anchor",anchor.toShortString(),"purpose",entry.purpose(),"reason","accepted"));
            if (entry.nearby()) nearbyCandidates++; else publicCandidates++;
        }
        captureComplete = true;
        windowDetails=List.copyOf(details);
        capture=new Capture(found,new ChiefSnapshot.SurveyWindow(captureTick,page.registered(),page.oldTotal(),page.farmTotal(),page.oldCount(),page.farmCount(),oldAccepted,farmAccepted),++captureRevision);
        return capture;
    }

    private Account currentTreasury(ServerWorld current,CityRegistryState.City city){
        var registry=EmeraldAccountRegistryState.lookup(current);if(city==null||registry==null||!registry.writable())return null;
        var account=registry.treasury(city.id());return account!=null&&account.dimension().equals(current.getRegistryKey().getValue().toString())
                &&city.barrels().contains(account.barrelPos())&&city.allowsEdit(account.barrelPos())?account:null;
    }
    private boolean publicPointBindingAvailable(ServerWorld current,CityRegistryState.City city,PublicPointTarget binding){
        if(binding==null)return true;
        if(binding.world()!=current||!available(current,city)||!current.getServer().isOnThread()
                ||current.getEntity(chief.getUuid())!=chief||!city.id().equals(binding.city())||!chief.getUuid().equals(binding.chief()))return false;
        var registry=CityRegistryState.get(current);var notice=registry.knownPublicPoint(chief.getUuid());
        return registry.knowledgeEpoch(city.id())==binding.epoch()&&notice!=null&&notice.version()==binding.noticeVersion()
                &&notice.point().equals(binding.point())&&notice.changedTick()<=current.getTime();
    }
    private boolean commonBindingAvailable(ServerWorld current,CityRegistryState.City city,CommonTarget common){
        return common!=null&&common.treasury().equals(currentTreasury(current,city))
                &&CityRegistryState.get(current).cropPlots(city.id()).contains(common.crop());
    }
    private String commonProblem(ServerWorld current,CityRegistryState.City city,BlockPos foot,CommonTarget common){
        if(!commonBindingAvailable(current,city,common))return "permission";
        var barrel=common.treasury().barrelPos();var crop=common.crop().pos();var body=Vec3d.ofBottomCenter(foot);
        if(body.squaredDistanceTo(Vec3d.ofCenter(barrel))>24*24||body.squaredDistanceTo(Vec3d.ofCenter(crop))>24*24)return "distance";
        for(var target:List.of(barrel,crop)){
            if(!city.allowsEdit(target)||current.isOutOfHeightLimit(target)||!current.getWorldBorder().contains(target))return "permission";
            if(!current.isChunkLoaded(target))return "unloaded";
        }
        // Hypothetical rays filter route geometry only; they never create observed resource facts.
        var view=new LoadedBlockView(current);var eye=body.add(0,chief.getEyeY()-chief.getY(),0);var shape=net.minecraft.block.ShapeContext.of(chief);
        boolean barrelRay=predictedVisible(view,eye,barrel,shape),cropRay=predictedVisible(view,eye,crop,shape);
        return !view.complete()?"unloaded":barrelRay&&cropRay?null:"predicted-sight-blocked";
    }
    static boolean predictedVisible(net.minecraft.world.BlockView view,Vec3d eye,BlockPos target,net.minecraft.block.ShapeContext shape){
        var hit=view.raycast(new net.minecraft.world.RaycastContext(eye,Vec3d.ofCenter(target),net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                net.minecraft.world.RaycastContext.FluidHandling.NONE,shape));
        return hit.getType()==net.minecraft.util.hit.HitResult.Type.MISS
                ||hit.getType()==net.minecraft.util.hit.HitResult.Type.BLOCK&&hit.getBlockPos().equals(target);
    }

    private String standingProblem(ServerWorld current,CityRegistryState.City city,BlockPos foot){
        if(chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(foot))<=4||chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(foot))>48*48)return "distance";
        String permission=footPermissionProblem(current,city,foot);if(permission!=null)return permission;
        if(CityRegistryState.get(current).cropPlots(city.id()).stream().anyMatch(p->p.pos().equals(foot)))return "standing-space";
        var view=new LoadedBlockView(current);
        if(!standingSpace(view,foot)||!view.complete())return "standing-space";
        return null;
    }
    private BlockPos groundFoot(ServerWorld current,CityRegistryState.City city,BlockPos foot){
        if(!current.getServer().isOnThread()||footPermissionProblem(current,city,foot)!=null)return null;
        // Permission and the existing WorldChunk are checked before World.getTopY can access the column.
        return new BlockPos(foot.getX(),current.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,foot.getX(),foot.getZ()),foot.getZ());
    }
    private String footPermissionProblem(ServerWorld current,CityRegistryState.City city,BlockPos foot){
        var enterprise=dev.zyzy.jev.city.economy.EmeraldEnterpriseState.lookup(current);
        if(enterprise!=null&&!enterprise.writable())return "permission";
        for(var p:List.of(foot,foot.up(),foot.down())){
            if(!city.allowsEdit(p)||current.isOutOfHeightLimit(p)||!current.getWorldBorder().contains(p)
                    ||enterprise!=null&&enterprise.facilityOwner(p)!=null)return "permission";
            if(!current.isChunkLoaded(p)||current.getChunkManager().getWorldChunk(p.getX()>>4,p.getZ()>>4)==null)return "unloaded";
        }
        return null;
    }
    static boolean standingSpace(net.minecraft.world.BlockView view,BlockPos foot){
        var support=view.getBlockState(foot.down());return view.getBlockState(foot).isAir()&&view.getBlockState(foot.up()).isAir()
                &&support.getFluidState().isEmpty()&&!support.isOf(net.minecraft.block.Blocks.MAGMA_BLOCK)&&!support.hasBlockEntity()
                &&support.isSideSolidFullSquare(view,foot.down(),net.minecraft.util.math.Direction.UP);
    }

    public boolean start(CityRegistryState.City city, Target selected) {
        return start(city,selected,UUID.randomUUID());
    }
    /** Only this token may observe or cancel the installed route; no permission survives reload. */
    public Completion completion(UUID requested) {
        return completion!=null&&completion.token().equals(requested)?completion:null;
    }
    public boolean moved(UUID requested) {return Objects.equals(token,requested)&&active()&&movementRecorded;}
    public void cancel(UUID requested,String reason) {if(Objects.equals(token,requested))cancel(reason);}
    public boolean start(CityRegistryState.City city, Target selected,UUID requested) {
        if (active() || requested==null || selected == null || !(chief.getWorld() instanceof ServerWorld current)
                || !available(current, city)) return false;
        bind(current, city);
        if(!publicPointBindingAvailable(current,city,selected.publicPoint())
                ||selected.publicPoint()!=null&&standingProblem(current,city,selected.position())!=null)return false;
        if(!selected.group().isEmpty()&&(!CityRegistryState.get(current).cropPlots(city.id()).containsAll(selected.group())||standingProblem(current,city,selected.position())!=null
                ||selected.common()!=null&&commonProblem(current,city,selected.position(),selected.common())!=null))return false;
        lastInstall="handoff-context-unavailable";captureDiagnostic(selected.position());
        var installed=installer.install(selected.position(),found->publicPointBindingAvailable(current,city,selected.publicPoint())
                &&validPath(current,city,selected.position(),found),installation->{
            lastInstall=installation.diagnostic();captureDiagnostic(selected.position());
            if(installation.installed()==null){lastNativeTarget=installation.nativeTarget();lastPathTarget=installation.pathTarget();lastPathEnd=installation.pathEnd();}
        });
        if(installed==null)return false;
        token=requested;completion=null;target = selected; path = installed.path(); walk = installed.walk(); start = chief.getPos();
        movementRecorded = false; until = current.getTime() + 600;
        accepted++; outcome = "moving"; lastAcceptedPurpose = selected.purpose();
        return true;
    }

    /** Called after higher-priority controller work; never reapplies a replaced WALK_TARGET. */
    public boolean tick(boolean contextAvailable) {
        if (!active()) return false;
        var registry = CityRegistryState.get(world);
        var city = registry.residentOwner(chief.getUuid());
        if (!contextAvailable || chief.getWorld() != world || !available(world, city)
                || !city.id().equals(cityId) || registry.knowledgeEpoch(cityId) != epoch
                || !city.allowsEdit(target.position()) || !world.isChunkLoaded(target.position())
                || target.common()!=null&&!commonBindingAvailable(world,city,target.common())
                || !publicPointBindingAvailable(world,city,target.publicPoint())) {
            cancel("unavailable"); return false;
        }
        double currentDistance = chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(target.position()));
        boolean ownsWalk = chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == walk;
        var currentPath = chief.getNavigation().getCurrentPath();
        var rememberedPath = chief.getBrain().getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null);
        // A later task's path is not ours merely because it retained the old WALK_TARGET.
        if (!ownsWalk || currentPath != null && currentPath != path
                || rememberedPath != null && rememberedPath != path) { cancel("replaced"); return false; }
        if (!movementRecorded && ownsWalk && start.squaredDistanceTo(Vec3d.ofBottomCenter(target.position())) - currentDistance > 1) {
            movementRecorded = true; moved++;
        }
        if (currentDistance <= 4) { arrived++; finish("arrived"); return true; }
        if (world.getTime() >= until) { cancel("timeout"); return false; }
        if (currentPath == null) { cancel("unavailable"); return false; }
        return true;
    }

    public void cancel(String reason) {
        if (!active()) return;
        cancelled++; finish(reason);
    }

    private void finish(String result) {
        captureDiagnostic(target.position());doors.finish();
        var brain = chief.getBrain();
        if (result.equals("water-survival")) NativeWaterSurvival.releaseExact(chief,walk,path);
        else if (brain.getOptionalRegisteredMemory(MemoryModuleType.WALK_TARGET).orElse(null) == walk) {
            brain.forget(MemoryModuleType.WALK_TARGET);
            if (chief.getNavigation().getCurrentPath() == path) chief.getNavigation().stop();
            if (brain.getOptionalRegisteredMemory(MemoryModuleType.PATH).orElse(null) == path)
                brain.forget(MemoryModuleType.PATH);
        }
        if (results.size() >= 16 && !results.containsKey(target.position())) results.remove(results.keySet().iterator().next());
        String visited=Set.of("arrived","replaced","timeout","unavailable","food-priority","stopped").contains(result)?result:"stopped";
        results.put(target.position(), new Visit(visited, movementRecorded ? 1 : 0));
        completion=new Completion(token,result,movementRecorded);token=null;
        outcome = result; target = null; walk = null; path = null; start = null;
    }

    private void bind(ServerWorld current, CityRegistryState.City city) {
        long currentEpoch = CityRegistryState.get(current).knowledgeEpoch(city.id());
        var treasury=currentTreasury(current,city);
        var publicPoint=CityRegistryState.get(current).knownPublicPoint(chief.getUuid());
        if (world != current || !city.id().equals(cityId) || epoch != currentEpoch||!Objects.equals(windowTreasury,treasury)
                ||!Objects.equals(windowPublicPoint,publicPoint)){results.clear();windows.reset();capture=null;page=null;windowDetails=List.of();windowResult="unknown";}
        world = current; cityId = city.id(); epoch = currentEpoch;windowTreasury=treasury;windowPublicPoint=publicPoint;
    }

    private boolean available(ServerWorld current, CityRegistryState.City city) {
        return current.getRegistryKey().equals(World.OVERWORLD) && chief.getWorld() == current
                && CityRegistryState.get(current).writable() && city != null && city.foodEnabled()
                && chief.getUuid().equals(city.leader()) && Boolean.TRUE.equals(city.residents().get(chief.getUuid()))
                && city.contains(chief.getBlockPos()) && CityFoodScope.leaderAvailable(chief)
                && chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG);
    }

    private boolean validDestination(ServerWorld current, CityRegistryState.City city, BlockPos destination) {
        return city.allowsEdit(destination) && current.isChunkLoaded(destination)
                && current.getWorldBorder().contains(destination)
                && chief.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(destination)) <= 48 * 48;
    }

    private boolean validPath(ServerWorld current,CityRegistryState.City city,BlockPos destination,Path found) {
        if(!validDestination(current,city,destination)||found==null||!found.reachesTarget()||found.getEnd()==null
                ||!destination.equals(found.getTarget())||!destination.equals(found.getEnd().getBlockPos())||found.getLength()<1||found.getLength()>128)return false;
        for(int i=0;i<found.getLength();i++){var node=found.getNodePos(i);
            if(!city.allowsEdit(node)||!current.isChunkLoaded(node)||!current.getWorldBorder().contains(node))return false;}
        return true;
    }
    private Path preview(ServerWorld current, CityRegistryState.City city, BlockPos destination) {
        if (!validDestination(current, city, destination)) return null;
        return ((NavigationPreviewAccess)chief.getNavigation()).jev$withNavigationPreview(() -> {
            Path found = chief.getNavigation().findPathTo(destination, 0);
            if (found == null || !found.reachesTarget() || found.getEnd() == null || found.getLength() > 128) return null;
            for (int i = 0; i < found.getLength(); i++) {
                var node = found.getNodePos(i);
                if (!city.allowsEdit(node) || !current.isChunkLoaded(node) || !current.getWorldBorder().contains(node)) return null;
            }
            return found;
        });
    }

    public String debug() {
        return " chiefSurveyActive=" + active() + " chiefSurveyResult=" + outcome
                + " chiefSurveyLastAcceptedPurpose=" + lastAcceptedPurpose
                + " chiefSurveyAccepted=" + accepted + " chiefSurveyMoved=" + moved
                + " chiefSurveyArrived=" + arrived + " chiefSurveyCancelled=" + cancelled
                + " chiefSurveyPreviewChecks=" + previewChecks + " chiefSurveyPreviewChanges=" + previewChanges
                + " chiefSurveyCaptureTick=" + captureTick + " chiefSurveyCaptureComplete=" + captureComplete
                + " chiefSurveyPublicConsidered=" + publicConsidered + " chiefSurveyNearbyConsidered=" + nearbyConsidered
                + " chiefSurveyPublicCandidates=" + publicCandidates + " chiefSurveyNearbyCandidates=" + nearbyCandidates
                + " chiefSurveyGeometryRejected=" + geometryRejected + " chiefSurveyPreviewRejected=" + previewRejected
                + " chiefSurveyEndpointRejected=" + endpointRejected
                + " chiefSurveyDiagnosticTick="+lastDiagnosticTick+" chiefSurveyInstall="+lastInstall+" chiefSurveyOwnWalk="+lastOwnWalk+" chiefSurveyOwnBrainPath="+lastOwnBrainPath+" chiefSurveyOwnNativePath="+lastOwnNativePath
                + " chiefSurveySelected="+lastSelected+" chiefSurveyNativeTarget="+lastNativeTarget+" chiefSurveyPathTarget="+lastPathTarget+" chiefSurveyPathEnd="+lastPathEnd
                + " chiefSurveyWindowResult="+windowResult+" chiefSurveyWindow="+(capture==null?null:capture.window())+" chiefSurveyWindowDetails="+windowDetails
                +doors.debug("chiefSurvey")+recalculation.debug("chiefSurvey");
    }
}
