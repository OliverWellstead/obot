package dev.obot.pvpbot;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/** Turns '&amp;' colour codes from the config into game text. */
final class Msg {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Msg() {
    }

    static Component of(String text) {
        return LEGACY.deserialize(text == null ? "" : text);
    }
}
