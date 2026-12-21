package dev.obot.fabric;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Turns '&amp;' colour codes into game text. */
final class Msg {

    private static final String CODES = "0123456789abcdefklmnor";

    private Msg() {
    }

    static Component of(String text) {
        MutableComponent out = Component.empty();
        if (text == null) {
            return out;
        }
        ChatFormatting colour = null;
        boolean bold = false;
        boolean italic = false;
        boolean underline = false;
        boolean strike = false;
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                if (CODES.indexOf(code) >= 0) {
                    if (part.length() > 0) {
                        out.append(styled(part.toString(), colour, bold, italic, underline, strike));
                        part.setLength(0);
                    }
                    i++;
                    if (code == 'r') {
                        colour = null;
                        bold = italic = underline = strike = false;
                    } else if (code == 'l') {
                        bold = true;
                    } else if (code == 'o') {
                        italic = true;
                    } else if (code == 'n') {
                        underline = true;
                    } else if (code == 'm') {
                        strike = true;
                    } else {
                        colour = ChatFormatting.getByCode(code);
                    }
                    continue;
                }
            }
            part.append(c);
        }
        if (part.length() > 0) {
            out.append(styled(part.toString(), colour, bold, italic, underline, strike));
        }
        return out;
    }

    private static MutableComponent styled(String text, ChatFormatting colour, boolean bold,
            boolean italic, boolean underline, boolean strike) {
        Style style = Style.EMPTY;
        if (colour != null) {
            style = style.withColor(colour);
        }
        if (bold) {
            style = style.withBold(true);
        }
        if (italic) {
            style = style.withItalic(true);
        }
        if (underline) {
            style = style.withUnderlined(true);
        }
        if (strike) {
            style = style.withStrikethrough(true);
        }
        return Component.literal(text).withStyle(style);
    }
}
