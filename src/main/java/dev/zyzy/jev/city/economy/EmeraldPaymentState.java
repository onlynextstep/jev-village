package dev.zyzy.jev.city.economy;

import java.nio.file.Files;
import java.util.*;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.PersistentState;

/** Ordinary current-map payment history. Cash stays in inventories; this is never a spendable balance. */
public final class EmeraldPaymentState extends PersistentState {
    public static final String ID = "jev_emerald_payments_v1";
    public static final int MAX_RECENT = 256;
    public static final long REQUEST_TICKS = 200;
    private static final Type<EmeraldPaymentState> TYPE = new Type<>(EmeraldPaymentState::new,
            EmeraldPaymentState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public record Payment(UUID requestId, UUID source, UUID target, int amount, long requestedTick, boolean internal, int carrots, int oakPlanks,int woodenHoes,int hoeDamage) {
        public Payment(UUID requestId,UUID source,UUID target,int amount,long requestedTick,boolean internal,int carrots,int oakPlanks){this(requestId,source,target,amount,requestedTick,internal,carrots,oakPlanks,0,-1);}
        public Payment(UUID requestId, UUID source, UUID target, int amount, long requestedTick) {
            this(requestId, source, target, amount, requestedTick, false, 0, 0);
        }
        public Payment(UUID requestId, UUID source, UUID target, int amount, long requestedTick, boolean internal) {
            this(requestId, source, target, amount, requestedTick, internal, 0, 0);
        }
        public Payment(UUID requestId, UUID source, UUID target, int amount, long requestedTick, boolean internal, int carrots) {
            this(requestId, source, target, amount, requestedTick, internal, carrots, 0);
        }
        public Payment {
            Objects.requireNonNull(requestId); Objects.requireNonNull(source); Objects.requireNonNull(target);
            if (source.equals(target) || amount <= 0 || requestedTick < 0 || carrots < 0
                    || oakPlanks < 0 || oakPlanks > 8 || carrots != 0 && oakPlanks != 0
                    || woodenHoes<0||woodenHoes>8||(woodenHoes==0?hoeDamage!=-1:!dev.zyzy.jev.city.WoodToolItems.supportedHoeDamage(hoeDamage)||carrots!=0||oakPlanks!=0)
                    || internal && (carrots != 0 || oakPlanks != 0||woodenHoes!=0))
                throw new IllegalArgumentException("economy-invalid-payment");
        }
    }
    public record Totals(long income, long expense) { }
    private final LinkedHashMap<UUID, Payment> recent = new LinkedHashMap<>();
    private final Map<UUID, Totals> totals = new HashMap<>();

    public static EmeraldPaymentState get(ServerWorld world) {
        var state = lookup(world);
        if (state != null) return state;
        state = new EmeraldPaymentState(); world.getPersistentStateManager().set(ID, state); return state;
    }
    public static EmeraldPaymentState lookup(ServerWorld world) {
        var state = world.getPersistentStateManager().get(TYPE, ID);
        if (state != null) return state;
        if (Files.exists(world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/" + ID + ".dat")))
            throw new IllegalStateException("economy-payment-history-unreadable");
        return null;
    }
    public Totals totals(UUID account) { return totals.getOrDefault(account, new Totals(0, 0)); }

    /** True means an exact duplicate, which must not be executed again. */
    public boolean check(Payment payment, long now) {
        if (now < payment.requestedTick() || now - payment.requestedTick() > REQUEST_TICKS)
            throw new IllegalArgumentException("economy-request-expired");
        var old = recent.get(payment.requestId());
        if (old != null) {
            if (!old.equals(payment)) throw new IllegalArgumentException("economy-request-id-conflict");
            return true;
        }
        // An unexpired ID is never evicted to make space for another payment.
        recent.values().removeIf(p -> now >= p.requestedTick() && now - p.requestedTick() > REQUEST_TICKS);
        if (recent.size() >= MAX_RECENT) throw new IllegalStateException("economy-payments-busy");
        var from = totals(payment.source()); var to = totals(payment.target());
        Math.addExact(from.expense(), payment.amount()); Math.addExact(to.income(), payment.amount());
        if (!totals.containsKey(payment.source()) && totals.size() >= EmeraldAccountRegistryState.MAX_ACCOUNTS
                || !totals.containsKey(payment.target()) && totals.size() + (totals.containsKey(payment.source()) ? 0 : 1)
                >= EmeraldAccountRegistryState.MAX_ACCOUNTS)
            throw new IllegalStateException("economy-history-capacity");
        return false;
    }
    /** Called only after check and successful physical execution in the same server callback. */
    public void record(Payment payment) {
        var from = totals(payment.source()); var to = totals(payment.target());
        if (!payment.internal()) {
            totals.put(payment.source(), new Totals(from.income(), Math.addExact(from.expense(), payment.amount())));
            totals.put(payment.target(), new Totals(Math.addExact(to.income(), payment.amount()), to.expense()));
        }
        recent.put(payment.requestId(), payment); markDirty();
    }
    static EmeraldPaymentState fromNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        if ((n.getInt("schema") != 1&&n.getInt("schema")!=2) || !n.contains("recent", NbtElement.LIST_TYPE)
                || !n.contains("totals", NbtElement.LIST_TYPE)) throw new IllegalArgumentException("economy-payment-schema");
        var state = new EmeraldPaymentState();
        var payments = (NbtList) n.get("recent"); var accounts = (NbtList) n.get("totals");
        if (!payments.isEmpty() && payments.getHeldType() != NbtElement.COMPOUND_TYPE
                || !accounts.isEmpty() && accounts.getHeldType() != NbtElement.COMPOUND_TYPE)
            throw new IllegalArgumentException("economy-payment-history-type");
        if (payments.size() > MAX_RECENT || accounts.size() > EmeraldAccountRegistryState.MAX_ACCOUNTS)
            throw new IllegalArgumentException("economy-payment-history-capacity");
        for (var entry : payments) {
            var p = (NbtCompound) entry;
            if (!p.contains("amount", NbtElement.INT_TYPE) || !p.contains("requestedTick", NbtElement.LONG_TYPE)
                    || p.contains("carrots") && !p.contains("carrots", NbtElement.INT_TYPE)
                    || p.contains("oakPlanks") && !p.contains("oakPlanks", NbtElement.INT_TYPE)
                    ||p.contains("woodenHoes")&&(n.getInt("schema")!=2||!p.contains("woodenHoes",3)||!p.contains("hoeDamage",3))||p.contains("hoeDamage")&&!p.contains("woodenHoes",3))
                throw new IllegalArgumentException("economy-invalid-payment-history");
            var payment = new Payment(p.getUuid("requestId"), p.getUuid("source"), p.getUuid("target"),
                    p.getInt("amount"), p.getLong("requestedTick"), p.getBoolean("internal"), p.getInt("carrots"), p.getInt("oakPlanks"),p.getInt("woodenHoes"),p.contains("hoeDamage")?p.getInt("hoeDamage"):-1);
            if (state.recent.put(payment.requestId(), payment) != null)
                throw new IllegalArgumentException("economy-duplicate-history-id");
        }
        for (var entry : accounts) {
            var a = (NbtCompound) entry;
            if (!a.contains("income", NbtElement.LONG_TYPE) || !a.contains("expense", NbtElement.LONG_TYPE))
                throw new IllegalArgumentException("economy-invalid-history-total");
            long income = a.getLong("income"), expense = a.getLong("expense");
            if (income < 0 || expense < 0 || state.totals.put(a.getUuid("accountId"), new Totals(income, expense)) != null)
                throw new IllegalArgumentException("economy-invalid-history-total");
        }
        return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        n.putInt("schema", recent.values().stream().anyMatch(p->p.woodenHoes()!=0)?2:1);
        var payments = new NbtList(); var accounts = new NbtList();
        for (var p : recent.values()) {
            var entry = new NbtCompound(); entry.putUuid("requestId", p.requestId());
            entry.putUuid("source", p.source()); entry.putUuid("target", p.target());
            entry.putInt("amount", p.amount()); entry.putLong("requestedTick", p.requestedTick()); payments.add(entry);
            if (p.internal()) entry.putBoolean("internal", true);
            if (p.carrots() != 0) entry.putInt("carrots", p.carrots());
            if (p.oakPlanks() != 0) entry.putInt("oakPlanks", p.oakPlanks());
            if(p.woodenHoes()!=0){entry.putInt("woodenHoes",p.woodenHoes());entry.putInt("hoeDamage",p.hoeDamage());}
        }
        totals.forEach((id, t) -> {
            var entry = new NbtCompound(); entry.putUuid("accountId", id);
            entry.putLong("income", t.income()); entry.putLong("expense", t.expense()); accounts.add(entry);
        });
        n.put("recent", payments); n.put("totals", accounts); return n;
    }
}
