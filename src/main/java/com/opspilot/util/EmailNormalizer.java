package com.opspilot.util;

public class EmailNormalizer {
    private EmailNormalizer() {
    }

    public static String normalize(String email) {
        if (email == null) {
            return null;
        }

        return email
                .trim()
                .toLowerCase();
    }
}
