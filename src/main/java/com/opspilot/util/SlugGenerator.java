package com.opspilot.util;

public class SlugGenerator {
    private SlugGenerator() {
    }

    public static String generate(String name) {
        return name.replace(" ", "-").toLowerCase();
    }
}
