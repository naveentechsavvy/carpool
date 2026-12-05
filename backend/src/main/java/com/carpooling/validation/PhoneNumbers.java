package com.carpooling.validation;

import com.carpooling.exception.ApiException;

import java.util.regex.Pattern;

/**
 * Phone numbers are stored in E.164 form ({@code +919876543210}). Spaces, dashes and brackets are
 * removed; a bare 10-digit number is treated as Indian (+91), the app's first market.
 */
public final class PhoneNumbers {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern INDIAN_10_DIGIT = Pattern.compile("^[6-9]\\d{9}$");

    private PhoneNumbers() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            throw ApiException.badRequest("INVALID_PHONE", "Phone number is required");
        }
        String cleaned = raw.replaceAll("[\\s\\-()]", "");
        if (INDIAN_10_DIGIT.matcher(cleaned).matches()) {
            cleaned = "+91" + cleaned;
        }
        if (!E164.matcher(cleaned).matches()) {
            throw ApiException.badRequest("INVALID_PHONE", "Enter the phone number with country code, e.g. +919876543210");
        }
        return cleaned;
    }

    /** "+919876543210" -> "+91******3210" for logs. */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "*".repeat(phone.length() - 7) + phone.substring(phone.length() - 4);
    }
}
