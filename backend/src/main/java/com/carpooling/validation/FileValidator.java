package com.carpooling.validation;

import com.carpooling.exception.ApiException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Set;

/**
 * Checks uploads by their real content ("magic bytes"), not by the file name or the
 * Content-Type header sent by the client, both of which can be faked.
 */
public final class FileValidator {

    public static final long MAX_BYTES = 5L * 1024 * 1024;

    public enum Kind {
        JPEG("image/jpeg", "jpg"), PNG("image/png", "png"), PDF("application/pdf", "pdf");

        public final String contentType;
        public final String extension;

        Kind(String contentType, String extension) {
            this.contentType = contentType;
            this.extension = extension;
        }
    }

    public static final Set<Kind> IMAGES = Set.of(Kind.JPEG, Kind.PNG);
    public static final Set<Kind> DOCUMENTS = Set.of(Kind.JPEG, Kind.PNG, Kind.PDF);

    private FileValidator() {
    }

    public static Kind validate(MultipartFile file, Set<Kind> allowed) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("FILE_REQUIRED", "Please attach a file");
        }
        if (file.getSize() > MAX_BYTES) {
            throw ApiException.badRequest("FILE_TOO_LARGE", "The file is too large (maximum 5 MB)");
        }
        byte[] head = new byte[8];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The file could not be read");
        }
        Kind kind = detect(Arrays.copyOf(head, read));
        if (kind == null || !allowed.contains(kind)) {
            throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED",
                    "Only " + allowed.stream().map(k -> k.extension.toUpperCase()).sorted().toList() + " files are allowed");
        }
        return kind;
    }

    static Kind detect(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) {
            return Kind.JPEG;
        }
        if (h.length >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'
                && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A) {
            return Kind.PNG;
        }
        if (h.length >= 5 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F' && h[4] == '-') {
            return Kind.PDF;
        }
        return null;
    }
}
