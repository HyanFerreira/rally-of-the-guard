package net.hfstack.rallyguard.screen;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class GuardSummaryTextTest {
    @Test
    void rosterDetailPrefixesLevelBeforeRankAndSquad() {
        Component detail = GuardSummaryText.rosterDetail(
                2, Optional.of(Component.literal("Recruta")), Component.literal("Alpha")
        );

        TranslatableContents level = assertInstanceOf(TranslatableContents.class, detail.getContents());
        assertEquals("gui.rallyguard.guard.level", level.getKey());
        assertEquals(2, level.getArgs()[0]);
        assertEquals(" · Recruta · Alpha", detail.getSiblings().stream()
                .map(Component::getString).reduce("", String::concat));
    }

    @Test
    void individualDetailPrefixesLevelAndRetainsCurrentInformation() {
        Component detail = GuardSummaryText.individualDetail(
                4,
                Component.literal("Ocioso"),
                Component.literal("Infantaria"),
                Component.literal("Alpha")
        );

        TranslatableContents level = assertInstanceOf(TranslatableContents.class, detail.getContents());
        assertEquals(4, level.getArgs()[0]);
        assertEquals(" · Ocioso · Infantaria · Alpha", detail.getSiblings().stream()
                .map(Component::getString).reduce("", String::concat));
    }
}
