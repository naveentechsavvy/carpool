package com.carpooling.exception;

import java.time.Instant;
import java.util.Map;

/** JSON body of every error response. */
public record ApiError(int status, String code, String message, Map<String, String> fieldErrors, String path,
                       Instant timestamp) {
}
