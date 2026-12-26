package com.example.islab1.storage;

import com.example.islab1.config.StorageProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.storage.minio", name = "enabled", havingValue = "true")
public class MinioFileStorageService implements FileStorage {

    private final MinioClient client;
    private final StorageProperties properties;

    @PostConstruct
    void initializeBucket() {
        try {
            ensureBucket();
            log.info("MinIO storage ready: endpoint={}, bucket={}",
                    properties.getMinio().getEndpoint(), bucket());
        } catch (Exception ex) {
            log.warn("MinIO bucket is not available at startup ({}): {}. Will retry on demand.",
                    bucket(), ex.getMessage());
        }
    }

    @Override
    public String name() {
        return "minio";
    }

    @Override
    public boolean isAvailable() {
        try {
            client.bucketExists(BucketExistsArgs.builder().bucket(bucket()).build());
            return true;
        } catch (Exception ex) {
            log.debug("MinIO availability probe failed: {}", ex.getMessage());
            return false;
        }
    }

    @Override
    public void put(String key, byte[] data, String contentType) {
        try {
            ensureBucket();
            try (ByteArrayInputStream stream = new ByteArrayInputStream(data)) {
                client.putObject(PutObjectArgs.builder()
                        .bucket(bucket())
                        .object(key)
                        .stream(stream, data.length, -1)
                        .contentType(contentType == null ? "application/octet-stream" : contentType)
                        .build());
            }
        } catch (Exception ex) {
            throw new StorageUnavailableException("MinIO put failed for key '" + key + "'", ex);
        }
    }

    @Override
    public byte[] get(String key) {
        try (GetObjectResponse response = client.getObject(
                GetObjectArgs.builder().bucket(bucket()).object(key).build())) {
            return response.readAllBytes();
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equals(ex.errorResponse().code())) {
                throw new StorageException("Object not found in MinIO: " + key, ex);
            }
            throw new StorageUnavailableException("MinIO get failed for key '" + key + "'", ex);
        } catch (Exception ex) {
            throw new StorageUnavailableException("MinIO get failed for key '" + key + "'", ex);
        }
    }

    @Override
    public boolean exists(String key) {
        try {
            client.statObject(StatObjectArgs.builder().bucket(bucket()).object(key).build());
            return true;
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equals(ex.errorResponse().code())) {
                return false;
            }
            throw new StorageUnavailableException("MinIO stat failed for key '" + key + "'", ex);
        } catch (Exception ex) {
            throw new StorageUnavailableException("MinIO stat failed for key '" + key + "'", ex);
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket()).object(key).build());
        } catch (Exception ex) {
            throw new StorageUnavailableException("MinIO delete failed for key '" + key + "'", ex);
        }
    }

    private void ensureBucket() throws Exception {
        boolean found = client.bucketExists(BucketExistsArgs.builder().bucket(bucket()).build());
        if (!found) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket()).build());
            log.info("Created MinIO bucket '{}'", bucket());
        }
    }

    private String bucket() {
        return properties.getMinio().getBucket();
    }
}
