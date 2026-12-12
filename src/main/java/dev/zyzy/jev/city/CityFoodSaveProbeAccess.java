package dev.zyzy.jev.city;

/** Development save-probe state only; never consulted by inventory or food execution. */
public interface CityFoodSaveProbeAccess {
    CityFoodSaveProbeState jev$saveProbeState();
}
