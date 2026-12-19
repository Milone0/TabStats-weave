package tabstats.config;

public enum ModConfigNames {
    APIKEY("ApiKey"),
    RENDER_HEADER_FOOTER("RenderHeaderFooter"),
    MOD_ENABLED("ModEnabled"),
    URCHIN_API_KEY("UrchinApiKey"),
    STAT_COLUMNS("StatColumns"),
    SHOUT("Shout"),
    BED_ALERT("BedAlert"),
    STATS_SOURCE("StatsSource");

    private final String name;

    ModConfigNames(String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return name;
    }
}
