package net.hfstack.rallyguard.screen;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Optional;

public final class GuardSummaryText {
    private GuardSummaryText() {
    }

    public static Component rosterDetail(int level, Optional<Component> presentation, Component squad) {
        MutableComponent detail = level(level);
        presentation.filter(value -> !value.getString().isBlank()).ifPresent(value -> append(detail, value));
        return append(detail, squad);
    }

    public static Component individualDetail(
            int level,
            Component status,
            Component category,
            Component squad
    ) {
        MutableComponent detail = level(level);
        append(detail, status);
        append(detail, category);
        return append(detail, squad);
    }

    private static MutableComponent level(int level) {
        return Component.translatable("gui.rallyguard.guard.level", Math.max(1, level));
    }

    private static MutableComponent append(MutableComponent target, Component value) {
        return target.append(Component.literal(" · ")).append(value);
    }
}
