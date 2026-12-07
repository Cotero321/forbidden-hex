package com.example.akaishi.forbidden.armor;

public enum ArmorStyle {
    LIGHT("light", 2, 1, 1, 1),
    HEAVY("heavy", 3, 1, 1, 0),
    ROBE("robe", 1, 1, 1, 2);

    private final String id;
    private final int metals;
    private final int leathers;
    private final int threads;
    private final int silks;

    ArmorStyle(String id, int metals, int leathers, int threads, int silks) {
        this.id = id;
        this.metals = metals;
        this.leathers = leathers;
        this.threads = threads;
        this.silks = silks;
    }

    public String id() { return id; }
    public int metals() { return metals; }
    public int secondaryMetals() { return this == ROBE ? 0 : 1; }
    public int leathers() { return leathers; }
    public int threads() { return threads; }
    public int silks() { return silks; }

    public boolean accepts(ArmorPart part) {
        return this == ROBE ? part != ArmorPart.BOOTS || part == ArmorPart.BOOTS : true;
    }

    public static ArmorStyle byId(String id) {
        for (ArmorStyle value : values()) if (value.id.equals(id)) return value;
        return null;
    }
}
