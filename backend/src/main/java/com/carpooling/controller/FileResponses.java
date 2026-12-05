package com.carpooling.controller;

import com.carpooling.integration.StorageService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Duration;

/** Serves stored files with safe headers (never rendered as HTML, never sniffed). */
final class FileResponses {

    private FileResponses() {
    }

    static ResponseEntity<byte[]> inline(StorageService.FileContent file) {
        MediaType type = file.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(file.contentType());
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "inline")
                .body(file.bytes());
    }
}
