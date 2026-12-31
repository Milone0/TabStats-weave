package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;
import tabstats.config.TagKind;
import tabstats.config.TagSource;
import tabstats.playerapi.api.UrchinAPI.UrchinReport;
import tabstats.playerapi.api.UrchinAPI.UrchinReportType;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlacklistTagsTest {
    private static final List<TagSource> BOTH = Arrays.asList(TagSource.URCHIN, TagSource.XADIA);

    private static XadiaAPI.XadiaTag xadia(String type, Boolean verified) {
        return new XadiaAPI.XadiaTag(type, type, "reason", verified);
    }

    private static UrchinReport urchin(UrchinReportType type) {
        return new UrchinReport(type, "2026-01-02T10:00:00Z", " seen in game ");
    }

    @Test
    void noAnswerYetIsPending() {
        BlacklistTags.Tag tag = BlacklistTags.combine("id", BOTH, new EnumMap<>(TagSource.class));

        assertTrue(tag.isPending());
        assertFalse(tag.isComplete());
    }

    @Test
    void oneCleanAnswerOfTwoShowsADashButStaysIncomplete() {
        Map<TagSource, BlacklistTags.Answer> answers = new EnumMap<>(TagSource.class);
        answers.put(TagSource.URCHIN, new BlacklistTags.Answer(null));

        BlacklistTags.Tag tag = BlacklistTags.combine("id", BOTH, answers);

        assertFalse(tag.isPending());
        assertFalse(tag.isComplete());
        assertTrue(tag.getDisplayValue().endsWith("-"));
    }

    @Test
    void theMostSeriousTagOfAnySourceIsShown() {
        Map<TagSource, BlacklistTags.Answer> answers = new EnumMap<>(TagSource.class);
        answers.put(TagSource.URCHIN, new BlacklistTags.Answer(
                BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.CAUTION)))));
        answers.put(TagSource.XADIA, new BlacklistTags.Answer(
                BlacklistTags.xadiaHit(Collections.singletonList(xadia("sniper", true)))));

        BlacklistTags.Tag tag = BlacklistTags.combine("id", BOTH, answers);

        assertTrue(tag.isComplete());
        assertTrue(tag.getDisplayValue().endsWith("S"), tag.getDisplayValue());
        assertFalse(tag.getDisplayValue().endsWith("C"));
    }

    @Test
    void theKindsOfEverySourceAreCollected() {
        Map<TagSource, BlacklistTags.Answer> answers = new EnumMap<>(TagSource.class);
        assertTrue(BlacklistTags.kinds(answers).isEmpty());

        answers.put(TagSource.URCHIN, new BlacklistTags.Answer(
                BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.CAUTION)))));
        answers.put(TagSource.XADIA, new BlacklistTags.Answer(
                BlacklistTags.xadiaHit(Collections.singletonList(xadia("hacker", true)))));

        assertEquals(EnumSet.of(TagKind.BLATANT_CHEATER, TagKind.CAUTION), BlacklistTags.kinds(answers));
    }

    @Test
    void anAnswerThatArrivesAfterForgettingIsNotKept() {
        Map<String, BlacklistTags.Answer> beforeKeyChange = BlacklistTags.answersOf(TagSource.URCHIN);
        BlacklistTags.forget(TagSource.URCHIN);

        beforeKeyChange.put("id", new BlacklistTags.Answer(null));

        assertTrue(BlacklistTags.answersOf(TagSource.URCHIN).isEmpty());
    }

    @Test
    void aSourceTurnedOffIsLeftOut() {
        Map<TagSource, BlacklistTags.Answer> answers = new EnumMap<>(TagSource.class);
        answers.put(TagSource.URCHIN, new BlacklistTags.Answer(null));
        answers.put(TagSource.XADIA, new BlacklistTags.Answer(
                BlacklistTags.xadiaHit(Collections.singletonList(xadia("hacker", true)))));

        BlacklistTags.Tag tag = BlacklistTags.combine("id", Collections.singletonList(TagSource.URCHIN), answers);

        assertTrue(tag.isComplete());
        assertTrue(tag.getDisplayValue().endsWith("-"));
    }

    @Test
    void urchinPicksItsMostSeriousReportWithReasonAndDate() {
        BlacklistTags.Hit hit = BlacklistTags.urchinHit(Arrays.asList(
                urchin(UrchinReportType.INFO), urchin(UrchinReportType.BLATANT_CHEATER), urchin(UrchinReportType.SNIPER)));

        assertTrue(hit.columnLabel.endsWith("BC"));
        assertEquals("seen in game", hit.reason);
        assertEquals("2026-01-02", hit.addedOn);
        assertNull(BlacklistTags.urchinHit(Collections.<UrchinReport>emptyList()));
    }

    @Test
    void xadiaMarksUnverifiedTagsAndNamesUnknownTypes() {
        BlacklistTags.Hit unverified = BlacklistTags.xadiaHit(Collections.singletonList(xadia("sniper", false)));
        assertTrue(unverified.chatLabel.contains("[Unverified]"));

        BlacklistTags.Hit unknown = BlacklistTags.xadiaHit(Collections.singletonList(xadia("queue_bot", true)));
        assertTrue(unknown.columnLabel.endsWith("QU"), unknown.columnLabel);
        assertTrue(unknown.chatLabel.endsWith("queue_bot"));

        BlacklistTags.Hit best = BlacklistTags.xadiaHit(Arrays.asList(xadia("alt", null), xadia("hacker", true)));
        assertTrue(best.columnLabel.endsWith("H"));
    }

    @Test
    void xadiasRiskyTypeIsKnownAndOutranksSniper() {
        BlacklistTags.Hit risky = BlacklistTags.xadiaHit(Arrays.asList(xadia("sniper", true), xadia("risky", true)));
        assertTrue(risky.columnLabel.endsWith("R"), risky.columnLabel);
        assertTrue(risky.chatLabel.endsWith("Risky"), risky.chatLabel);
    }

    @Test
    void urchinsShortFormsKeepConfirmedAndClosetApart() {
        BlacklistTags.Hit confirmed = BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.CONFIRMED_CHEATER)));
        BlacklistTags.Hit closet = BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.CLOSET_CHEATER)));
        BlacklistTags.Hit replays = BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.REPLAYS_NEEDED)));

        assertTrue(confirmed.columnLabel.endsWith("CCC"), confirmed.columnLabel);
        assertTrue(closet.columnLabel.endsWith("CC") && !closet.columnLabel.endsWith("CCC"), closet.columnLabel);
        assertTrue(replays.columnLabel.endsWith("RN"), "replays needed is no longer dropped");
    }

    @Test
    void identitiesIgnoreCaseAndDashes() {
        assertEquals(BlacklistTags.normalize("AAAA-bbbb"), BlacklistTags.normalize("aaaabbbb"));
        assertNull(BlacklistTags.normalize("  "));
    }

    @Test
    void everyTagIsDescribedWithItsSourceAndReason() {
        assertEquals("Caution (Urchin: seen in game), Sniper (Xadia: reason)", BlacklistTags.describe(Arrays.asList(
                BlacklistTags.urchinHit(Collections.singletonList(urchin(UrchinReportType.CAUTION))),
                BlacklistTags.xadiaHit(Collections.singletonList(xadia("sniper", true))))));
        assertEquals("", BlacklistTags.describe(Collections.emptyList()));
    }
}
