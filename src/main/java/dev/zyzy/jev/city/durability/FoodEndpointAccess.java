package dev.zyzy.jev.city.durability;

/** A passive receipt slot; only the transaction owner may authorize changes to it. */
public interface FoodEndpointAccess {
    FoodEndpointState jev$foodEndpointState();
}
