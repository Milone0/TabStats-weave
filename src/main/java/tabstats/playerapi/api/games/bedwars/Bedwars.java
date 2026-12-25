package tabstats.playerapi.api.games.bedwars;

import tabstats.playerapi.api.games.HypixelGames;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatInt;
import tabstats.playerapi.api.stats.StatString;
import tabstats.util.ChatColor;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Bedwars extends BedwarsUtil {
    /**
     * @param tag the TAG cell, or null when no blacklist is on
     */
    public Bedwars(JsonObject player, Stat tag) {
        JsonObject bedwarsJson = gameStats(player, HypixelGames.BEDWARS);
        // "bedwars_level" is the star. Unlike every other Bedwars stat it lives in the achievements.
        int star = new StatInt("Level", "bedwars_level", child(player, "achievements")).getValue();

        List<Stat> stats = new ArrayList<>();
        // TAG stays the first column, so it is added before everything else
        if (tag != null) {
            stats.add(tag);
        }

        if (bedwarsJson == null) {
            // No Bedwars stats at all: besides the tag only the star column, which reads "-"
            stats.add(new StatString("STAR", this.getStarWithColor(star)));
            setFormattedStats(stats);
            return;
        }

        StatInt winstreak = new StatInt("Winstreak", "winstreak", bedwarsJson);
        int finalKills = new StatInt("Final Kills", "final_kills_bedwars", bedwarsJson).getValue();
        int finalDeaths = new StatInt("Final Deaths", "final_deaths_bedwars", bedwarsJson).getValue();
        int wins = new StatInt("Wins", "wins_bedwars", bedwarsJson).getValue();
        int losses = new StatInt("Losses", "losses_bedwars", bedwarsJson).getValue();
        int bedsBroken = new StatInt("Beds Broken", "beds_broken_bedwars", bedwarsJson).getValue();
        int bedsLost = new StatInt("Beds Lost", "beds_lost_bedwars", bedwarsJson).getValue();

        double fkdr = ratio(finalKills, finalDeaths);
        double wlr = ratio(wins, losses);
        double bblr = ratio(bedsBroken, bedsLost);

        stats.add(new StatString("STAR", this.getStarWithColor(star)));
        stats.add(new StatString("WS", formatWsValue(winstreak)));
        stats.add(new StatString("FKDR", this.getFkdrColor(fkdr).toString() + fkdr));
        stats.add(new StatString("FINALS", /* this sets the color >>*/ this.getFinalsColor(finalKills).toString() + /* this is what's actually displayed >>>*/ finalKills));
        stats.add(new StatString("WLR", this.getWlrColor(wlr).toString() + wlr));
        stats.add(new StatString("WINS", this.getWinsColor(wins).toString() + wins));
        stats.add(new StatString("BBLR", this.getBblrColor(bblr).toString() + bblr));
        setFormattedStats(stats);
    }

    /** For a player whose stats could not be loaded: only the TAG cell. */
    public Bedwars(Stat tag) {
        setFormattedStats(Collections.singletonList(tag));
    }

    @Override
    public HypixelGames getGame() {
        return HypixelGames.BEDWARS;
    }

    private String formatWsValue(StatInt wsStat) {
        if (!wsStat.isLoadedValue()) {
            return ChatColor.GRAY + "-";
        }

        int value = wsStat.getValue();
        return this.getWSColor(value).toString() + value;
    }
}
