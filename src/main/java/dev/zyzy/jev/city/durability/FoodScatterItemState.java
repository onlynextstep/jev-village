package dev.zyzy.jev.city.durability;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;

/** Passive evidence plus process-local isolation. Never restores an ItemStack from a mirror. */
public final class FoodScatterItemState {
    // Fixed 1.21.1 ItemStack uses Object identity for equals/hashCode; keys never retain unloaded entities.
    private static final WeakHashMap<ItemStack,WeakReference<FoodScatterItemState>> STACKS=new WeakHashMap<>();
    private static final ThreadLocal<FoodScatterItemState> APPLICATION=new ThreadLocal<>();
    private FoodScatterItemOrigin origin;
    private NbtElement rejectedOrigin,mirrorRaw,migrationRaw;
    private FoodEndpointState endpoint=new FoodEndpointState();
    private FoodInventoryImage finalImage;
    private UUID holdOperation;
    private boolean unverifiedHeld,conflict,nativeReading;
    private String diagnostic="absent";
    public FoodScatterItemOrigin origin(){return origin;}
    public NbtElement originRaw(){return rejectedOrigin!=null?rejectedOrigin.copy():origin==null?null:origin.toNbt();}
    public FoodEndpointState endpoint(){return endpoint;}
    public NbtElement migrationRaw(){return migrationRaw==null?null:migrationRaw.copy();}
    public boolean hasEvidence(){return origin!=null||rejectedOrigin!=null||endpoint.present()||endpoint.hasInventoryEvidence()||endpoint.hasBirthEvidence()||endpoint.hasCancellationEvidence()||mirrorRaw!=null||migrationRaw!=null||holdOperation!=null||unverifiedHeld;}
    public boolean writable(){return rejectedOrigin==null&&!conflict&&endpoint.writable();}
    public String diagnostic(){return diagnostic;}
    public boolean held(){return unverifiedHeld||holdOperation!=null;}
    public UUID holdOperation(){return holdOperation;}
    public FoodInventoryImage finalImage(){return finalImage;}
    public void hold(UUID operation){Objects.requireNonNull(operation);if(holdOperation!=null&&!holdOperation.equals(operation)||origin!=null&&!origin.scatterOperation().equals(operation))throw conflict("hold-operation");holdOperation=operation;}
    public void releaseVerified(UUID operation){
        if(!writable()||origin==null||!origin.isFinal()||!origin.scatterOperation().equals(operation)||holdOperation!=null&&!holdOperation.equals(operation)||finalImage==null)throw conflict("release-unverified");
        holdOperation=null;unverifiedHeld=false;diagnostic="owner-verified-item";
    }
    public static FoodScatterItemState read(NbtElement raw,NbtElement receipt,NbtElement mirror){return read(raw,receipt,mirror,null,null);}
    public static FoodScatterItemState read(NbtElement raw,NbtElement receipt,NbtElement mirror,NbtElement birth,NbtElement cancellation){
        return read(raw,receipt,mirror,birth,cancellation,null);
    }
    public static FoodScatterItemState read(NbtElement raw,NbtElement receipt,NbtElement mirror,NbtElement birth,NbtElement cancellation,NbtElement migration){
        var s=new FoodScatterItemState();s.endpoint=FoodEndpointState.fromNbt(receipt);s.endpoint.readBirth(birth);s.endpoint.readCancellation(cancellation);s.mirrorRaw=mirror==null?null:mirror.copy();s.migrationRaw=migration==null?null:migration.copy();
        if(raw!=null)try{s.origin=FoodScatterItemOrigin.fromNbt(raw);}catch(IllegalArgumentException bad){s.rejectedOrigin=raw.copy();s.conflict=true;s.diagnostic="item-origin-invalid-preserved";}
        s.endpoint.readInventoryMirror(mirror);
        if(s.hasEvidence()){
            s.unverifiedHeld=true;if(s.origin!=null)s.holdOperation=s.origin.scatterOperation();
            try{
                if(s.origin==null||birth!=null||cancellation!=null||migration!=null||!s.endpoint.writable())throw new IllegalArgumentException();
                if(s.origin.provisional()){if(receipt!=null||mirror!=null)throw new IllegalArgumentException();s.diagnostic="provisional-item-owner-unverified";}
                else{s.origin.requireReceipt(s.endpoint.receipt());if(!(mirror instanceof net.minecraft.nbt.NbtByteArray a))throw new IllegalArgumentException();s.finalImage=FoodInventoryImage.fromBytes(a.getByteArray());if(s.finalImage.size()!=1||!s.finalImage.digest().equals(s.origin.imageHash()))throw new IllegalArgumentException();s.diagnostic="final-item-owner-unverified";}
            }catch(IllegalArgumentException bad){s.conflict=true;if(s.rejectedOrigin==null)s.diagnostic="item-origin-receipt-mirror-conflict-preserved";}
        }
        return s;
    }
    public void installProvisional(FoodScatterItemOrigin next){
        if(next==null||!next.provisional()||!writable()||endpoint.present()||endpoint.hasBirthEvidence()||endpoint.hasCancellationEvidence()||mirrorRaw!=null||origin!=null&&!origin.equals(next)||holdOperation!=null&&!holdOperation.equals(next.scatterOperation()))throw conflict("provisional-install");
        origin=next;hold(next.scatterOperation());unverifiedHeld=true;diagnostic="provisional-item-owner-unverified";
    }
    /** Caller must pin the original object and compare actual current Item to image before this metadata-only operation. */
    public void installFinal(FoodScatterItemOrigin expected,FoodScatterItemOrigin next,FoodEndpointReceipt receipt,FoodInventoryImage image){
        if(expected==null||!expected.provisional()||next==null||!next.isFinal()||!next.provisionalOrigin().equals(expected)||!writable()
                ||origin==null||!origin.equals(expected)&&!origin.equals(next)||image==null||image.size()!=1||!image.digest().equals(next.imageHash()))throw conflict("final-install");
        next.requireReceipt(receipt);
        if(endpoint.present()){if(!Objects.equals(endpoint.receipt(),receipt))throw conflict("final-receipt-conflict");}
        else endpoint.apply(receipt);
        origin=next;finalImage=image;mirrorRaw=new net.minecraft.nbt.NbtByteArray(image.bytes());hold(next.scatterOperation());unverifiedHeld=true;diagnostic="final-item-owner-unverified";
    }
    public void installFinal(FoodScatterItemOrigin expected,FoodScatterItemOrigin next,FoodEndpointReceipt receipt,FoodInventoryImage image,FoodInventoryImage actual){
        if(image==null||actual==null||!java.util.Arrays.equals(image.bytes(),actual.bytes()))throw conflict("actual-item-image-conflict");installFinal(expected,next,receipt,image);
    }
    public boolean matchesActual(ItemStack actual,RegistryWrapper.WrapperLookup lookup){return finalImage!=null&&java.util.Arrays.equals(finalImage.bytes(),FoodInventoryImage.fromStacks(List.of(actual),lookup).bytes());}
    public NbtElement mirrorForSave(ItemStack actual,RegistryWrapper.WrapperLookup lookup){
        if(!writable()||origin==null||origin.provisional())return mirrorRaw==null?null:mirrorRaw.copy();
        if(!matchesActual(actual,lookup))throw conflict("actual-item-changed-before-save");return new net.minecraft.nbt.NbtByteArray(finalImage.bytes());
    }
    public void beginNativeRead(){nativeReading=true;}
    public void endNativeRead(){nativeReading=false;}
    public boolean nativeReading(){return nativeReading;}
    public boolean applicationActive(){return nativeReading||APPLICATION.get()==this;}
    public void withMutation(UUID operation,Runnable action){
        if(operation==null||origin==null||!origin.scatterOperation().equals(operation)||!writable()||APPLICATION.get()!=null)throw conflict("owner-application-scope");
        APPLICATION.set(this);try{action.run();}finally{APPLICATION.remove();}
    }
    public void bindStack(ItemStack stack){
        if(!hasEvidence()||stack==null||stack.isEmpty())return;
        synchronized(STACKS){STACKS.entrySet().removeIf(e->e.getValue().get()==null);var old=STACKS.get(stack);if(old!=null&&old.get()!=null&&old.get()!=this)throw conflict("borrowed-stack-owner-conflict");if(old==null&&STACKS.size()>=FoodScatterItemOrigin.MAX_HELD_ITEMS)throw conflict("borrowed-stack-capacity");STACKS.put(stack,new WeakReference<>(this));}
    }
    public static void requireStackMutation(ItemStack stack){
        FoodScatterItemState s; synchronized(STACKS){var ref=STACKS.get(stack);s=ref==null?null:ref.get();}
        if(s!=null&&s.hasEvidence()&&!s.applicationActive())throw new IllegalStateException("food-scatter-borrowed-item-stack-held");
    }
    private IllegalStateException conflict(String reason){return new IllegalStateException("food-scatter-item-"+reason);}
}
