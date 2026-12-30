package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.HypixelRank;
import tabstats.config.ModConfig;
import tabstats.config.RewardKind;
import tabstats.config.TestConfig;
import tabstats.util.ChatColor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoClaimGuiTest {
    private static final int[][] SIZES = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}};

    @TempDir
    Path folder;

    private static GuiButton button(net.minecraft.client.gui.GuiScreen screen, int id) throws ReflectiveOperationException {
        return Screens.buttons(screen).stream().filter(button -> button.id == id).findFirst().get();
    }

    @Test
    void everythingFitsOnEveryScreen() throws ReflectiveOperationException {
        try (TestConfig ignored = new TestConfig(this.folder.resolve("config.json").toFile())) {
            for (int[] size : SIZES) {
                Screens.assertFits(Screens.open(new AutoClaimGui(null), size[0], size[1]));
                Screens.assertFits(Screens.open(new QualityOfLifeGui(null), size[0], size[1]));
            }
        }
    }

    @Test
    void theArrowsMoveAKindAndResetPutsItBack() throws ReflectiveOperationException {
        try (TestConfig ignored = new TestConfig(this.folder.resolve("config.json").toFile())) {
            AutoClaimGui screen = Screens.open(new AutoClaimGui(null), 960, 540);
            assertFalse(button(screen, 100).enabled, "the first cannot go up");
            // Down for the first, up for the third
            screen.actionPerformed(button(screen, 101));
            assertEquals(1, ModConfig.getInstance().getRewardRanking().placeOf(RewardKind.COSMETICS));
            screen.actionPerformed(button(screen, 104));
            assertEquals(1, ModConfig.getInstance().getRewardRanking().placeOf(RewardKind.EXPERIENCE));
            screen.actionPerformed(button(screen, 1));
            assertEquals(0, ModConfig.getInstance().getRewardRanking().placeOf(RewardKind.COSMETICS));
        }
    }

    @Test
    void onlyOneRankIsChosenAtATime() throws Exception {
        try (TestConfig ignored = new TestConfig(this.folder.resolve("config.json").toFile())) {
            AutoClaimGui screen = Screens.open(new AutoClaimGui(null), 960, 540);
            assertEquals(0, chosen(screen));
            for (HypixelRank rank : HypixelRank.values()) {
                screen.actionPerformed(button(screen, 10 + rank.ordinal()));
                screen.rebuildIfNeeded();
                assertEquals(rank, ModConfig.getInstance().getRank());
                assertEquals(1, chosen(screen));
                String saved = new String(Files.readAllBytes(this.folder.resolve("config.json")), StandardCharsets.UTF_8);
                assertTrue(saved.contains('"' + rank.name() + '"'), saved);
                assertEquals(ChatColor.GREEN + rank.getLabel(), button(screen, 10 + rank.ordinal()).displayString);
            }
        }
    }

    private static long chosen(AutoClaimGui screen) throws ReflectiveOperationException {
        return Screens.buttons(screen).stream().filter(button -> button.displayString.startsWith(ChatColor.GREEN.toString())).count();
    }

    @Test
    void theButtonBesideItSwitchesItOnAndOff() throws ReflectiveOperationException {
        try (TestConfig ignored = new TestConfig(this.folder.resolve("config.json").toFile())) {
            QualityOfLifeGui screen = Screens.open(new QualityOfLifeGui(null), 960, 540);
            assertFalse(ModConfig.getInstance().isAutoClaimEnabled());
            assertFalse(button(screen, 3).enabled, "no rank yet");
            assertEquals("Off", button(screen, 3).displayString, "a colour would hide that it is grayed out");

            AutoClaimGui settings = Screens.open(new AutoClaimGui(screen), 960, 540);
            settings.actionPerformed(button(settings, 10 + HypixelRank.VIP_PLUS.ordinal()));
            Screens.open(screen, 960, 540);
            assertTrue(button(screen, 3).enabled);
            assertFalse(ModConfig.getInstance().isAutoClaimEnabled(), "a rank alone does not switch it on");
            screen.actionPerformed(button(screen, 3));
            assertTrue(ModConfig.getInstance().isAutoClaimEnabled());
            assertTrue(button(screen, 3).displayString.endsWith("On"));
            screen.actionPerformed(button(screen, 3));
            assertFalse(ModConfig.getInstance().isAutoClaimEnabled());
        }
    }
}
