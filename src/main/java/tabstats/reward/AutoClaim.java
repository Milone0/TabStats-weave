package tabstats.reward;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.util.ChatColor;
import tabstats.util.Handler;
import tabstats.util.Log;
import tabstats.util.OwnChat;
import tabstats.recorder.Recorder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Picks up all rewards of the Delivery Man when the player opens his menu ({@link DeliveryRun}), and
 * picks a card behind every reward link the server writes, by the player's ranking. The links count
 * whoever asked for them, so one the player clicked for is taken care of as well.
 *
 * <p>Client thread, but for the website.
 */
public final class AutoClaim {
    private static final int NBT_COMPOUND = 10;
    private static final int NBT_STRING = 8;

    private enum LinkState {
        PICKING, PICKED, FAILED
    }

    private static final AutoClaim INSTANCE = new AutoClaim();

    /**
     * The answer to a click in the menu. From the start of the line, so that a link in someone's message does
     * not count. Nor does the server's reminder of a reward not picked yet, which comes without a click.
     */
    private static final Pattern LINK = Pattern.compile("Click the link to visit our website and claim your reward:\\s*"
            + "https?://(?:rewards\\.)?hypixel\\.net/claim-reward/([A-Za-z0-9]{4,32})\\s*");
    /** Followed by an advertisement. The menu is closed along with it. */
    private static final String RANK_TOO_LOW = "You do not have the rank required for this bonus!";
    /** The book with the link opens along with the chat line. */
    private static final long BOOK_MS = 3_000L;

    private final RewardSite site = new RewardSite(RewardSite.URL);
    private DeliveryRun run;
    /** Where the run began. In another world, maybe a game by then, the menu must not be opened. */
    private World runWorld;
    /** Set on the network thread, so ahead of the menu being closed. */
    private volatile boolean closedByServer;
    /** Whether the menu that is open was gone through already. */
    private boolean menuHandled;
    private String lastLink;
    private LinkState linkState;
    private long lastLinkAt;

    private AutoClaim() {
    }

    public static AutoClaim get() {
        return INSTANCE;
    }

    /** The link's id if the line is the one the server gives it in, else null. */
    static String linkIn(String line) {
        Matcher link = LINK.matcher(line.trim());
        return link.matches() ? link.group(1) : null;
    }

    /** The server closes a menu. It does not say so when the player closed it. */
    public void onServerClose() {
        this.closedByServer = true;
    }

    /** Offers a line of the server, without its colours. */
    public void offer(String line, long now) {
        if (line == null || !ModConfig.getInstance().isAutoClaimEnabled()) {
            return;
        }

        // Not for what the player clicks in the menu
        if (this.run != null && this.run.hasClickedDelivery() && line.trim().startsWith(RANK_TOO_LOW)) {
            Recorder.write("claim", "is", "rank too low");
            tell(ChatColor.RED + "Your rank is not " + ModConfig.getInstance().getRank().getLabel()
                    + "? Choose the right one under /tabstats > Quality of Life > Auto Claim Reward.");
            this.run.stop();
            return;
        }

        String link = linkIn(line);
        // The server gives the same link until a card is picked
        boolean known = link != null && link.equals(this.lastLink);
        if (link == null) {
            return;
        }
        // For its book to be closed, also when the menu was not up to date and gave a used one
        this.lastLinkAt = now;
        Recorder.write("claim", "is", "link", "known", known, "state", this.linkState, "run", this.run == null ? null : this.run.getState());
        if (known && this.linkState == LinkState.PICKED) {
            return;
        }
        if (this.run != null) {
            this.run.onLink(now);
        }
        if (!known || this.linkState == LinkState.FAILED) {
            this.lastLink = link;
            this.linkState = LinkState.PICKING;
            claim(link);
        }
    }

    private void claim(String link) {
        Handler.asExecutor(() -> {
            try {
                RewardSite.Offer offer = this.site.load(link);
                if (Recorder.isOn()) {
                    List<String> cards = new ArrayList<>();
                    offer.cards.forEach(card -> cards.add(card.describe()));
                    Recorder.write("claim", "is", "cards", "cards", cards, "ad", offer.adMs,
                            "ranking", ModConfig.getInstance().getRewardRanking().getOrder());
                }
                if (offer.adMs > 0L) {
                    // Players without a rank have to watch a video first. The wait is the same here
                    tell(ChatColor.GRAY + "Picking your reward in " + offer.adMs / 1000L + "s, when the video would be over.");
                }
                Handler.schedule(() -> pick(link, offer), offer.adMs);
            } catch (IOException | RuntimeException ex) {
                failed(link, ex);
            }
        });
    }

    private void pick(String link, RewardSite.Offer offer) {
        if (!ModConfig.getInstance().isAutoClaimEnabled() || !TabStats.isActive()) {
            // Switched off while the video would have run, to pick by hand, or gone
            picked(link, false);
            return;
        }

        try {
            int best = RewardCard.best(offer.cards, ModConfig.getInstance().getRewardRanking());
            this.site.claim(offer, best);
            List<String> others = new ArrayList<>(offer.cards.size());
            for (int i = 0; i < offer.cards.size(); i++) {
                if (i != best) {
                    others.add(offer.cards.get(i).describe());
                }
            }
            tell(ChatColor.GREEN + "Picked " + offer.cards.get(best).describe() + ChatColor.GRAY
                    + " over " + String.join(ChatColor.GRAY + " and ", others));
            picked(link, true);
        } catch (IOException | RuntimeException ex) {
            failed(link, ex);
        }
    }

    private void failed(String link, Exception ex) {
        Log.warn("Could not pick a daily reward", ex);
        // The message of any other exception is for the log only
        String reason = ex.getClass() == IOException.class && ex.getMessage() != null ? ": " + ex.getMessage() : "";
        tell(ChatColor.RED + "Could not pick your reward" + reason + ". Click the link above to check, or to do it yourself.");
        picked(link, false);
    }

    private static void tell(String text) {
        Handler.onClientThread(() -> OwnChat.tell(text));
    }

    private void picked(String link, boolean claimed) {
        Recorder.write("claim", "is", claimed ? "picked" : "not picked");
        Handler.onClientThread(() -> {
            if (!link.equals(this.lastLink)) {
                return;
            }
            this.linkState = claimed ? LinkState.PICKED : LinkState.FAILED;
            if (this.run != null) {
                this.run.onCards(claimed, System.currentTimeMillis());
            }
        });
    }

    /** Call every client tick. */
    public void tick(long now) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || !TabStats.isActive()
                || !ModConfig.getInstance().isAutoClaimEnabled()) {
            endRun();
            this.menuHandled = false;
            return;
        }

        if (now - this.lastLinkAt < BOOK_MS && mc.currentScreen instanceof GuiScreenBook) {
            // It has taken the place of the menu, which so was not closed by the player
            this.closedByServer = true;
            mc.displayGuiScreen(null);
        }

        if (this.run != null && this.runWorld != mc.theWorld) {
            endRun();
        }
        if (this.run != null) {
            this.run.tick(now);
            Recorder.changed("deliveryState", "", this.run.getState().name());
            if (this.run.isOver()) {
                finish();
            }
        } else if (chest() == null) {
            this.menuHandled = false;
        } else if (!this.menuHandled) {
            this.menuHandled = true;
            this.runWorld = mc.theWorld;
            this.run = new DeliveryRun(new Menu(), ModConfig.getInstance().getRank(), now);
            Recorder.write("delivery", "is", "begins", "rank", ModConfig.getInstance().getRank());
        }
    }

    private void finish() {
        Recorder.write("delivery", "is", "over", "state", this.run.getState(), "all", this.run.wasAllClaimed(),
                "next", this.run.getNextRewards(), "missing", this.run.isMenuMissing());
        if (this.run.wasAllClaimed()) {
            String next = this.run.getNextRewards();
            OwnChat.tell(ChatColor.GREEN + "All rewards for " + ModConfig.getInstance().getRank().getLabel()
                    + (this.run.hasClicked() ? " are claimed." : " are already claimed.") + ChatColor.GRAY
                    + (next.isEmpty() ? "" : " The next ones come in " + next + "."));
        } else if (this.run.isMenuMissing()) {
            OwnChat.tell(ChatColor.RED + "The Delivery Man's menu did not open again. Click him to go on.");
        }
        endRun();
    }

    private void endRun() {
        this.run = null;
        this.runWorld = null;
    }

    /** The chest of the menu, or null while there is another screen or none. */
    private static ContainerChest chest() {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen screen = mc.currentScreen;
        if (!(screen instanceof GuiChest) || !(mc.thePlayer.openContainer instanceof ContainerChest)) {
            return null;
        }
        ContainerChest chest = (ContainerChest) mc.thePlayer.openContainer;
        String title = ChatColor.stripColor(chest.getLowerChestInventory().getDisplayName().getUnformattedText());
        return DeliveryMenu.TITLE.equalsIgnoreCase(title.trim()) ? chest : null;
    }

    /** The menu in the game. */
    private final class Menu implements DeliveryRun.Game {
        private int clickedWindow = -1;

        @Override
        public DeliveryMenu menu() {
            ContainerChest chest = chest();
            if (chest == null) {
                return null;
            }
            if (chest.windowId != this.clickedWindow) {
                // The one the server closed was replaced by this one right away
                AutoClaim.this.closedByServer = false;
            }

            DeliveryMenu menu = new DeliveryMenu();
            IInventory items = chest.getLowerChestInventory();
            for (int slot = 0; slot < items.getSizeInventory(); slot++) {
                ItemStack stack = items.getStackInSlot(slot);
                if (stack != null) {
                    menu.add(slot, stack.getDisplayName(), lore(stack));
                }
            }
            if (Recorder.isOn()) {
                Recorder.changed("deliveryMenu", "", menu.describe());
            }
            return menu;
        }

        private List<String> lore(ItemStack stack) {
            List<String> lines = new ArrayList<>();
            NBTTagCompound tag = stack.getTagCompound();
            if (tag != null && tag.hasKey("display", NBT_COMPOUND)) {
                NBTTagList lore = tag.getCompoundTag("display").getTagList("Lore", NBT_STRING);
                for (int i = 0; i < lore.tagCount(); i++) {
                    lines.add(lore.getStringTagAt(i));
                }
            }
            return lines;
        }

        @Override
        public void click(int slot) {
            Minecraft mc = Minecraft.getMinecraft();
            ContainerChest chest = chest();
            if (chest != null) {
                AutoClaim.this.closedByServer = false;
                this.clickedWindow = chest.windowId;
                Recorder.write("delivery", "is", "click", "slot", slot);
                mc.playerController.windowClick(chest.windowId, slot, 0, 0, mc.thePlayer);
            }
        }

        @Override
        public boolean isClosedByServer() {
            // The book with the link takes the place of the menu
            return AutoClaim.this.closedByServer || Minecraft.getMinecraft().currentScreen instanceof GuiScreenBook;
        }

        @Override
        public boolean open() {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen != null) {
                return false;
            }
            Recorder.write("delivery", "is", "reopens");
            mc.thePlayer.sendChatMessage("/delivery");
            return true;
        }

        @Override
        public void close() {
            if (chest() != null) {
                Minecraft.getMinecraft().thePlayer.closeScreen();
            }
        }
    }
}
