package dev.zyzy.jev.city;

/** Bounded immutable observed food facts. Unknown counts never stand in for a known zero. */
public record CityFoodDemand(int adultResidents, int unknownResidents, int publicCarrots,
                             int personalConsumable, int pendingMeals, boolean complete,
                             int reportedResidents,long oldestReportAge,
                             int publicFoodPortions, int personalFoodPortions,
                             Integer pendingResidentsWithoutOwnMeal) {
    public CityFoodDemand(int adults,int unknown,int publicCarrots,int personal,int pending,boolean complete,
                          int reported,long oldest,int publicFood,int personalFood) {
        this(adults,unknown,publicCarrots,personal,pending,complete,reported,oldest,publicFood,personalFood,null);
    }
    public CityFoodDemand(int adults,int unknown,int publicCarrots,int personal,int pending,boolean complete,
                          int reported,long oldest) {
        this(adults,unknown,publicCarrots,personal,pending,complete,reported,oldest,publicCarrots,personal);
    }
    public CityFoodDemand(int adults,int unknown,int publicCarrots,int personal,int pending,boolean complete) {
        this(adults,unknown,publicCarrots,personal,pending,complete,0,0);
    }
    public CityFoodDemand {
        if (adultResidents < 0 || unknownResidents < 0
                || adultResidents > CityRegistryState.MAX_RESIDENTS
                || unknownResidents > CityRegistryState.MAX_RESIDENTS - adultResidents
                || publicCarrots < 0 || publicCarrots > CityRegistryState.MAX_BARRELS * 27 * 64
                || personalConsumable < 0 || personalConsumable > adultResidents * 8 * 64
                || publicFoodPortions < publicCarrots || publicFoodPortions > CityRegistryState.MAX_BARRELS * 27 * 64
                || personalFoodPortions < personalConsumable || personalFoodPortions > adultResidents * 8 * 64
                || pendingMeals < 0 || pendingMeals > adultResidents
                || complete && unknownResidents != 0 || reportedResidents<0 || reportedResidents>128
                || oldestReportAge<0 || oldestReportAge>=1200 || reportedResidents==0&&oldestReportAge!=0
                || pendingResidentsWithoutOwnMeal!=null && (pendingResidentsWithoutOwnMeal<0
                    || pendingResidentsWithoutOwnMeal>pendingMeals))
            throw new IllegalArgumentException("invalid-city-food-demand");
    }
    /** Observed unallocated public stock, not a guarantee of anyone's route, permission or pickup. */
    public int effectiveReserve() { return publicFoodPortions; }
    /** Aggregate arithmetic only: private food is neither donated nor allocated to other residents. */
    public int aggregateAfterPending() { return Math.max(0, publicFoodPortions + personalFoodPortions - pendingMeals); }
    /** A lower bound even if every observed public portion could be shared; actual access may be worse. */
    public Integer minimumUncoveredMeals() {
        return pendingResidentsWithoutOwnMeal==null?null:Math.max(0,pendingResidentsWithoutOwnMeal-publicFoodPortions);
    }
    public int warning() { return adultResidents * 2; }
    public int target() { return adultResidents * 4; }
    public boolean nextReplenishing(boolean previous) {
        if (!complete) return previous;
        if (adultResidents == 0) return false;
        // Private abundance cannot remove production choices while a resident still lacks their own due meal.
        // An older aggregate with unknown distribution is not evidence that its pending meals are covered.
        if (pendingResidentsWithoutOwnMeal==null?pendingMeals>0:pendingResidentsWithoutOwnMeal>0) return true;
        if (effectiveReserve() < warning()) return true;
        if (effectiveReserve() >= target()) return false;
        return previous;
    }
}
