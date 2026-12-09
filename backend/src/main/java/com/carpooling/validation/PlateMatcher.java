package com.carpooling.validation;

import java.util.Locale;

/**
 * Compares a number plate read from a photo (OCR) with a typed registration number.
 * Spaces, dashes and other symbols are ignored, and characters that OCR commonly confuses
 * (O/D/Q and 0, I/L and 1, Z and 2, S and 5, G and 6, B and 8) are treated as equal.
 * The mobile app uses the same rules (lib/shared/plate_match.dart).
 */
public final class PlateMatcher {

    private PlateMatcher() {
    }

    /** Upper-case letters and digits only. */
    public static String compact(String raw) {
        return raw == null ? "" : raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /** Maps look-alike characters to one form so OCR slips do not cause a mismatch. */
    static String canonical(String compact) {
        StringBuilder sb = new StringBuilder(compact.length());
        for (char c : compact.toCharArray()) {
            sb.append(switch (c) {
                case 'O', 'D', 'Q' -> '0';
                case 'I', 'L' -> '1';
                case 'Z' -> '2';
                case 'S' -> '5';
                case 'G' -> '6';
                case 'B' -> '8';
                default -> c;
            });
        }
        return sb.toString();
    }

    /** True when the plate text read from the photo contains the registration number. */
    public static boolean matches(String registrationNumber, String plateRead) {
        String reg = canonical(compact(registrationNumber));
        String read = canonical(compact(plateRead));
        return reg.length() >= 4 && read.contains(reg);
    }
}
