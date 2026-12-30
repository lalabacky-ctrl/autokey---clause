package android.car.hardware;

public class CarPropertyConfig<T> {
    private final int id;
    private final int[] areas;
    private final Object[] range;
    public CarPropertyConfig() { this(0, new Object[]{0, 0}); }
    public CarPropertyConfig(int id, Object[] range, int... areas) { this.id = id; this.range = range; this.areas = areas; }
    public boolean hasArea(int area) { return false; }
    public int getPropertyId() { return id; }
    public int getAccess() { return 3; }
    public int getChangeMode() { return 1; }
    public int[] getAreaIds() { return areas; }
    @SuppressWarnings("unchecked") public T getMinValue(int area) { return (T) range[0]; }
    @SuppressWarnings("unchecked") public T getMaxValue(int area) { return (T) range[1]; }
}
