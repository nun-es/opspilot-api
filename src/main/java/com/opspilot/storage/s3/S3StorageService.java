
package com.opspilot.storage.s3;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.UUID;

@Service
@ConditionalOnProperty(
        prefix = "opspilot.aws.s3",
        name = "enabled",
        havingValue = "true"
)
public class S3StorageService {

    private static final Duration UPLOAD_URL_DURATION =
            Duration.ofMinutes(10);

    private static final Duration DOWNLOAD_URL_DURATION =
            Duration.ofMinutes(5);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final S3Properties properties;

    public S3StorageService(
            S3Client s3Client,
            S3Presigner s3Presigner,
            S3Properties properties
    ) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.properties = properties;
    }

    public PresignedUpload generateUploadUrl(
            UUID ticketId,
            String contentType
    ) {
        if (ticketId == null || contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Ticket ID and content type are required");
        }

        String storageKey = "tickets/" + ticketId
                + "/attachments/" + UUID.randomUUID();

        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest =
                PutObjectPresignRequest.builder()
                        .signatureDuration(UPLOAD_URL_DURATION)
                        .putObjectRequest(putObjectRequest)
                        .build();

        String uploadUrl = s3Presigner.presignPutObject(presignRequest)
                .url()
                .toString();

        return new PresignedUpload(storageKey, uploadUrl);
    }

    public String generateDownloadUrl(String storageKey) {

        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .build();

        GetObjectPresignRequest presignRequest =
                GetObjectPresignRequest.builder()
                        .signatureDuration(DOWNLOAD_URL_DURATION)
                        .getObjectRequest(getObjectRequest)
                        .build();

        return s3Presigner.presignGetObject(presignRequest)
                .url()
                .toString();
    }

    public void deleteObject(String storageKey) {

        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .build();

        s3Client.deleteObject(deleteRequest);
    }

    public record PresignedUpload(
            String storageKey,
            String uploadUrl
    ) {}

    public HeadObjectResponse getObjectMetadata(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Storage key is required");
        }

        HeadObjectRequest request = HeadObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .build();

        return s3Client.headObject(request);
    }
}
