package dev.zyzy.jev.city.durability;
public interface FoodScatterItemAccess extends FoodEndpointAccess {
    FoodScatterItemState jev$scatterItemState();
    @Override default FoodEndpointState jev$foodEndpointState(){return jev$scatterItemState().endpoint();}
}
