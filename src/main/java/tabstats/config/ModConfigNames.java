package tabstats.config;

public enum ModConfigNames {
    APIKEY("ApiKey"),
    RENDER_HEADER_FOOTER("RenderHeaderFooter"),
    MOD_ENABLED("ModEnabled"),
    URCHIN_API_KEY("UrchinApiKey"),
    STAT_COLUMNS("StatColumns"),
    SHOUT("Shout"),
    BED_ALERT("BedAlert"),
    OBSIDIAN_ALERT("ObsidianAlert"),
    MENTION_STATS("MentionStats"),
    NAME_COMPLETION("NameCompletion"),
    AUTO_CLAIM("AutoClaimReward"),
    AUTO_REQUEUE("AutoRequeue"),
    RANK("Rank"),
    REWARD_RANKING("RewardRanking"),
    NICKS("Nicks"),
    STATS_SOURCE("StatsSource"),
    XADIA_API_KEY("XadiaApiKey"),
    TAG_SOURCES("TagSources"),
    XADIA_VERIFIED_ONLY("XadiaVerifiedOnly"),
    TAB_SORT("TabSort"),
    RECORD("Record");

    private final String name;

    ModConfigNames(String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return name;
    }
}
