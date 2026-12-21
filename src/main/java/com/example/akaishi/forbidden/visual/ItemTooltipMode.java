package com.example.akaishi.forbidden.visual;

import java.util.function.Supplier;

public enum ItemTooltipMode {
    SUMMARY,
    USAGE,
    TECHNICAL;

    private static volatile Supplier<ItemTooltipMode> clientReader = () -> SUMMARY;

    public static void installClientReader(Supplier<ItemTooltipMode> reader) {
        if (reader != null) clientReader = reader;
    }

    public static ItemTooltipMode current() {
        return clientReader.get();
    }

    public static ItemTooltipMode select(boolean shift, boolean control) {
        return control ? TECHNICAL : shift ? USAGE : SUMMARY;
    }
}
