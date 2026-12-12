package dev.zyzy.jev.village;

import java.util.*;

/** Immutable anonymous public production/treasury observations, captured on the server thread. */
public record LaborSnapshot(Map<String, Object> observation, List<Candidate> workers,
                            List<BuyerCandidate> buyers, Review review, List<GrantCandidate> recipients, List<ChiefSnapshot.SurveySite> surveys, boolean procurement) {
    public LaborSnapshot(Map<String,Object> observation,List<Candidate> workers,List<BuyerCandidate> buyers,Review review,List<GrantCandidate> recipients,List<ChiefSnapshot.SurveySite> surveys){
        this(observation,workers,buyers,review,recipients,surveys,false);
    }
    /** One company's explicit public inquiry, not a general city planning/counteroffer question. */
    public static LaborSnapshot procurement(Map<String,Object> publicFacts,int maxCarrots){
        if(maxCarrots<1||maxCarrots>64)throw new IllegalArgumentException("chief-procurement-supply");
        return new LaborSnapshot(publicFacts,List.of(),List.of(new BuyerCandidate("b0",maxCarrots)),null,List.of(),List.of(),true);
    }
    public static final String CANDIDATE_WINDOW_MEANING="Rotating window: up to 8 per list. Unlisted is not absent or unwilling. Past requests are not current eligibility or consent.";
    public enum SeedSource { PRIVATE_SEED, HARVEST_YIELD }
    public static String workTerms(SeedSource source) {
        return source==SeedSource.HARVEST_YIELD
                ? "HARVEST_YIELD: inspect the offered carrot and harvest once only if mature on arrival; use one actual yield carrot to replant, deliver all net G-1 to the public barrel; private old food is not seed or cargo. Yield unknown. Real successful replant with G=1/net0 still earns the agreed wage, no fake delivery. G=0/refused harvest earns no wage."
                : "PRIVATE_SEED: use one existing ordinary private carrot to replant; harvest actual G, deliver net G-1, retaining the existing ordinary planting reserve. Yield unknown; wages only after full positive net delivery.";
    }
    public enum Kind { WAGE, SALE }
    public record Review(Kind kind, int wage, int carrots, int price, SeedSource seedSource) {
        public Review(Kind kind,int wage,int carrots,int price){this(kind,wage,carrots,price,SeedSource.PRIVATE_SEED);}
        public Review {
            if (kind == null || seedSource==null
                    || kind == Kind.WAGE && (wage < 1 || wage > 64 || carrots != 0 || price != 0)
                    || kind == Kind.SALE && (wage != 0 || carrots < 1 || carrots > 64 || price < 1 || price > 128))
                throw new IllegalArgumentException("chief-labor-review");
        }
    }
    public LaborSnapshot(Map<String, Object> observation, List<Candidate> workers, List<BuyerCandidate> buyers) {
        this(observation, workers, buyers, null, List.of());
    }
    public LaborSnapshot(Map<String,Object> observation,List<Candidate> workers,List<BuyerCandidate> buyers,Review review) {
        this(observation,workers,buyers,review,List.of());
    }
    public LaborSnapshot(Map<String,Object> observation,List<Candidate> workers,List<BuyerCandidate> buyers,Review review,List<GrantCandidate> recipients) {
        this(observation,workers,buyers,review,recipients,List.of());
    }
    public record GrantCandidate(String alias,int maxCarrots,Resident resident,boolean self) {
        public GrantCandidate {
            if(alias==null||!alias.matches("g[0-7]")||maxCarrots<1||maxCarrots>64)
                throw new IllegalArgumentException("chief-labor-grant-candidate");
        }
    }
    /** Same-city public identity and current sight, never a wallet or permission. */
    public record Resident(String id, FoodReport food, float healthHp) {
        public Resident {
            if(id==null||!id.matches("r[0-9a-f]{16}")||!Float.isFinite(healthHp)||healthHp<0)
                throw new IllegalArgumentException("chief-labor-resident");
        }
    }
    public record Candidate(String alias, int wageLimit, Resident resident, boolean privateSeed, boolean harvestYield,
                            Map<String,Object> laborTerms) {
        public Candidate(String alias,int wageLimit,Resident resident,boolean privateSeed,boolean harvestYield){this(alias,wageLimit,resident,privateSeed,harvestYield,null);}
        public Candidate(String alias,int wageLimit) {this(alias,wageLimit,null);}
        public Candidate(String alias,int wageLimit,Resident resident){this(alias,wageLimit,resident,true,false);}
        public Candidate {
            if (alias == null || !alias.matches("f[0-7]") || wageLimit < 1 || !privateSeed&&!harvestYield)
                throw new IllegalArgumentException("chief-labor-candidate");
            if(laborTerms!=null)laborTerms=freezeMap(laborTerms,0);
        }
    }
    public record FoodReport(int consumableCarrots, boolean pendingMeal) {
        public FoodReport {
            if(consumableCarrots<0||consumableCarrots>512)throw new IllegalArgumentException("chief-labor-food-report");
        }
    }
    public record BuyerCandidate(String alias, int maxCarrots, FoodReport food, String workerAlias, boolean self, Resident resident) {
        public BuyerCandidate(String alias,int maxCarrots) {this(alias,maxCarrots,null,null,false,null);}
        public BuyerCandidate(String alias,int maxCarrots,FoodReport food,String workerAlias,boolean self) {
            this(alias,maxCarrots,food,workerAlias,self,null);
        }
        public BuyerCandidate {
            if (alias == null || !alias.matches("b[0-7]") || maxCarrots < 1
                    ||workerAlias!=null&&!workerAlias.matches("f[0-7]")||self&&workerAlias!=null)
                throw new IllegalArgumentException("chief-labor-buyer");
        }
    }
    public LaborSnapshot {
        if (observation == null || workers == null || buyers == null || workers.size() > 8 || buyers.size() > 8 || recipients==null || recipients.size()>8
                || surveys==null || surveys.size()>8
                || review != null && (!workers.isEmpty() || !buyers.isEmpty() || !recipients.isEmpty() || !surveys.isEmpty()))
            throw new IllegalArgumentException("chief-labor-snapshot");
        observation = freezeMap(observation, 0);
        if(procurement&&(review!=null||!workers.isEmpty()||buyers.size()!=1||!recipients.isEmpty()||!surveys.isEmpty()))throw new IllegalArgumentException("chief-procurement-snapshot");
        workers = List.copyOf(workers); buyers = List.copyOf(buyers);recipients=List.copyOf(recipients);surveys=List.copyOf(surveys);
        for(int i=0;i<surveys.size();i++)if(!surveys.get(i).alias().equals("i"+i))throw new IllegalArgumentException("chief-labor-alias");
        for(int i=0;i<recipients.size();i++)if(!recipients.get(i).alias().equals("g"+i))throw new IllegalArgumentException("chief-labor-alias");
        for (int i = 0; i < workers.size(); i++)
            if (!workers.get(i).alias().equals("f" + i)) throw new IllegalArgumentException("chief-labor-alias");
        for (int i = 0; i < buyers.size(); i++) {
            var buyer=buyers.get(i);boolean linked=buyer.workerAlias()==null;
            for(var worker:workers)if(worker.alias().equals(buyer.workerAlias()))linked=true;
            if(!buyer.alias().equals("b"+i)||!linked)throw new IllegalArgumentException("chief-labor-alias");
        }
    }
    private static Map<String, Object> freezeMap(Map<?, ?> source, int depth) {
        if (depth > 8 || source.size() > 64) throw new IllegalArgumentException("chief-labor-observation");
        var result = new LinkedHashMap<String, Object>();
        for (var entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String key) || key.isBlank() || key.length() > 64)
                throw new IllegalArgumentException("chief-labor-observation");
            result.put(key, freeze(entry.getValue(), depth + 1));
        }
        return Collections.unmodifiableMap(result);
    }
    private static Object freeze(Object value, int depth) {
        if (depth > 8) throw new IllegalArgumentException("chief-labor-observation");
        if (value == null || value instanceof Boolean) return value;
        if (value instanceof String text && text.length() <= 512) return text;
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) return value;
        if (value instanceof Float number && Float.isFinite(number)) return value;
        if (value instanceof Double number && Double.isFinite(number)) return value;
        if (value instanceof Map<?, ?> map) return freezeMap(map, depth);
        if (value instanceof List<?> list && list.size() <= 64) {
            var copy = new ArrayList<Object>();
            for (Object entry : list) copy.add(freeze(entry, depth + 1));
            return Collections.unmodifiableList(copy);
        }
        throw new IllegalArgumentException("chief-labor-observation");
    }
}
