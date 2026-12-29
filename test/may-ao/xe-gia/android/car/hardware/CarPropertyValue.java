package android.car.hardware;

public class CarPropertyValue<T> {
    private final int property;
    private final T value;
    private final int area;
    public CarPropertyValue(int property, T value) { this(property, 0, value); }
    public CarPropertyValue(int property, int area, T value) { this.property = property; this.area = area; this.value = value; }
    public int getAreaId() { return area; }
    public int getPropertyId() { return property; }
    public int getStatus() { return 0; }
    public T getValue() { return value; }
}
