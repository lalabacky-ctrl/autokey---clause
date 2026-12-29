package android.car.hardware;

public class CarPropertyConfig<T> {
    private final int id, mode;
    private final int[] areas;
    public CarPropertyConfig() { this(0, 1); }
    public CarPropertyConfig(int id, int mode, int... areas) { this.id = id; this.mode = mode; this.areas = areas; }
    public boolean hasArea(int area) { return false; }
    public int getPropertyId() { return id; }
    public int getAccess() { return 3; }
    public int getChangeMode() { return mode; }
    public int[] getAreaIds() { return areas; }
}
