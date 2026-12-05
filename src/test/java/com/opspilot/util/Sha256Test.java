package com.opspilot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class Sha256Test {

    @Test
    void producesTheLowerCaseHexDigestOfTheUtf8Bytes() {
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                Sha256.hex("abc")
        );
    }

    @Test
    void hashesNonAsciiTextAsUtf8() {
        assertEquals(64, Sha256.hex("descrição").length());
        assertNotEquals(Sha256.hex("descricao"), Sha256.hex("descrição"));
    }
}
