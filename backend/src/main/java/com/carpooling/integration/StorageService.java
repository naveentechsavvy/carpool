package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import com.carpooling.validation.FileValidator;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.UUID;

/**
 * Private file storage in MinIO (S3 API). Object names are random UUIDs, never the uploaded
 * file name. Files are only served through authorised API endpoints.
 */
@Service
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);

    public record StoredFile(String key, String contentType, long size) {
    }

    public record FileContent(byte[] bytes, String contentType) {
    }

    private final AppProperties.Storage props;
    private volatile S3Client client;
    private volatile boolean bucketReady;

    public StorageService(AppProperties props) {
        this.props = props.storage();
    }

    /** Validates the file content and stores it under {@code folder/<uuid>.<ext>}. */
    public StoredFile store(String folder, MultipartFile file, java.util.Set<FileValidator.Kind> allowed) {
        FileValidator.Kind kind = FileValidator.validate(file, allowed);
        String key = folder + "/" + UUID.randomUUID() + "." + kind.extension;
        try (InputStream in = file.getInputStream()) {
            ensureBucket();
            client().putObject(b -> b.bucket(props.bucket()).key(key).contentType(kind.contentType),
                    RequestBody.fromInputStream(in, file.getSize()));
        } catch (IOException | S3Exception | software.amazon.awssdk.core.exception.SdkClientException e) {
            log.error("File upload to storage failed", e);
            throw ApiException.unavailable("STORAGE_UNAVAILABLE", "File storage is unavailable. Please try again later.");
        }
        return new StoredFile(key, kind.contentType, file.getSize());
    }

    public FileContent read(String key) {
        try {
            ResponseBytes<GetObjectResponse> bytes = client().getObjectAsBytes(b -> b.bucket(props.bucket()).key(key));
            return new FileContent(bytes.asByteArray(), bytes.response().contentType());
        } catch (NoSuchKeyException e) {
            throw ApiException.notFound("File");
        } catch (S3Exception | software.amazon.awssdk.core.exception.SdkClientException e) {
            log.error("File read from storage failed", e);
            throw ApiException.unavailable("STORAGE_UNAVAILABLE", "File storage is unavailable. Please try again later.");
        }
    }

    /** Best-effort delete (used when a file is replaced). */
    public void deleteQuietly(String key) {
        if (key == null) {
            return;
        }
        try {
            client().deleteObject(b -> b.bucket(props.bucket()).key(key));
        } catch (RuntimeException e) {
            log.warn("Could not delete old file {}: {}", key, e.getMessage());
        }
    }

    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (bucketReady) {
                return;
            }
            try {
                client().headBucket(b -> b.bucket(props.bucket()));
            } catch (S3Exception e) {
                if (e.statusCode() != 404) {
                    throw e;
                }
                client().createBucket(b -> b.bucket(props.bucket()));
                log.info("Created storage bucket {}", props.bucket());
            }
            bucketReady = true;
        }
    }

    private S3Client client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    if (props.accessKey() == null || props.accessKey().isBlank()) {
                        throw ApiException.unavailable("STORAGE_NOT_CONFIGURED", "File storage is not configured");
                    }
                    client = S3Client.builder()
                            .endpointOverride(URI.create(props.endpoint()))
                            .region(Region.of(props.region()))
                            .credentialsProvider(StaticCredentialsProvider.create(
                                    AwsBasicCredentials.create(props.accessKey(), props.secretKey())))
                            .forcePathStyle(true)
                            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                            .build();
                }
            }
        }
        return client;
    }

    @PreDestroy
    void close() {
        if (client != null) {
            client.close();
        }
    }
}
