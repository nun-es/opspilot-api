package com.opspilot.storage.s3;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3StorageServiceTest {

    @Mock
    private S3Client s3Client;
    @Mock
    private S3Presigner s3Presigner;

    private S3StorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = new S3StorageService(
                s3Client,
                s3Presigner,
                new S3Properties(true, "us-east-1", "opspilot-bucket")
        );
    }

    @Test
    void shouldGenerateTenantIsolatedStorageKeyAndPresignedUploadUrl() throws Exception {
        UUID ticketId = UUID.randomUUID();
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://bucket.example/upload").toURL());
        when(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class)))
                .thenReturn(presigned);

        S3StorageService.PresignedUpload upload =
                storageService.generateUploadUrl(ticketId, "image/png");

        assertTrue(upload.storageKey().startsWith("tickets/" + ticketId + "/attachments/"));
        assertEquals("https://bucket.example/upload", upload.uploadUrl());
        ArgumentCaptor<PutObjectPresignRequest> captor =
                ArgumentCaptor.forClass(PutObjectPresignRequest.class);
        verify(s3Presigner).presignPutObject(captor.capture());
        PutObjectPresignRequest request = captor.getValue();
        assertEquals(Duration.ofMinutes(10), request.signatureDuration());
        assertEquals("opspilot-bucket", request.putObjectRequest().bucket());
        assertEquals(upload.storageKey(), request.putObjectRequest().key());
        assertEquals("image/png", request.putObjectRequest().contentType());
    }

    @Test
    void shouldGenerateDistinctStorageKeysForTheSameTicket() throws Exception {
        UUID ticketId = UUID.randomUUID();
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://bucket.example/upload").toURL());
        when(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class)))
                .thenReturn(presigned);

        String first = storageService.generateUploadUrl(ticketId, "image/png").storageKey();
        String second = storageService.generateUploadUrl(ticketId, "image/png").storageKey();

        assertNotEquals(first, second);
    }

    @Test
    void shouldRejectUploadUrlWithoutTicketOrContentType() {
        assertThrows(IllegalArgumentException.class,
                () -> storageService.generateUploadUrl(null, "image/png"));
        assertThrows(IllegalArgumentException.class,
                () -> storageService.generateUploadUrl(UUID.randomUUID(), null));
        assertThrows(IllegalArgumentException.class,
                () -> storageService.generateUploadUrl(UUID.randomUUID(), " "));

        verifyNoInteractions(s3Presigner);
    }

    @Test
    void shouldReadObjectMetadataFromConfiguredBucket() {
        HeadObjectResponse expected = HeadObjectResponse.builder()
                .contentLength(1024L)
                .contentType("image/png")
                .build();
        when(s3Client.headObject(any(HeadObjectRequest.class))).thenReturn(expected);

        HeadObjectResponse actual = storageService.getObjectMetadata("tickets/key");

        assertEquals(expected, actual);
        ArgumentCaptor<HeadObjectRequest> captor =
                ArgumentCaptor.forClass(HeadObjectRequest.class);
        verify(s3Client).headObject(captor.capture());
        assertEquals("opspilot-bucket", captor.getValue().bucket());
        assertEquals("tickets/key", captor.getValue().key());
    }

    @Test
    void shouldRejectMetadataLookupWithoutStorageKey() {
        assertThrows(IllegalArgumentException.class,
                () -> storageService.getObjectMetadata(null));
        assertThrows(IllegalArgumentException.class,
                () -> storageService.getObjectMetadata(" "));

        verifyNoInteractions(s3Client);
    }
}
