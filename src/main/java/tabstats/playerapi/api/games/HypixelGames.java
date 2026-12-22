package tabstats.playerapi.api.games;

public enum HypixelGames {
    BEDWARS("Bedwars", "BEDWARS"),
    SKYWARS("SkyWars", "SKYWARS"),
    DUELS("Duels", "DUELS");

    private String apiName, gameName;

    /**
     * @param apiName Name of the Game in Hypixel's API
     * @param gameName Name of the Game which best suits the Player
     */
    HypixelGames(String apiName, String gameName) {
        this.apiName = apiName;
        this.gameName = gameName;
    }

    public String getApiName() { return this.apiName; }

    public String getGameName() { return this.gameName; }
}
