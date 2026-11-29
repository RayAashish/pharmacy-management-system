package com.raysi.pharmaflow.backup.adapter;

import com.raysi.pharmaflow.backup.port.CloudBackupPort;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;

@Component
public class S3CompatibleCloudSyncAdapter implements CloudBackupPort {

    private final BackupCloudProperties properties;

    public S3CompatibleCloudSyncAdapter(BackupCloudProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isProviderConfigured(CloudProvider provider) {
        return configFor(provider).isConfigured();
    }

    @Override
    public String getConfiguredBucket(CloudProvider provider) {
        return configFor(provider).getBucket();
    }

    @Override
    public String getConfiguredEndpoint(CloudProvider provider) {
        return configFor(provider).getEndpoint();
    }

    @Override
    public String uploadEncryptedSnapshot(CloudProvider provider, String objectKey, byte[] encryptedBytes) {
        BackupCloudProperties.ProviderConfig cfg = configFor(provider);
        if (!cfg.isConfigured()) {
            throw new BusinessRuleException("CLOUD_PROVIDER_NOT_CONFIGURED", provider + " is not configured.");
        }
        try (S3Client client = buildClient(cfg)) {
            PutObjectRequest req = PutObjectRequest.builder()
                    .bucket(cfg.getBucket())
                    .key(objectKey)
                    .contentType("application/octet-stream")
                    .build();
            client.putObject(req, RequestBody.fromBytes(encryptedBytes));
            return objectKey;
        }
    }

    @Override
    public byte[] downloadEncryptedSnapshot(CloudProvider provider, String objectKey) {
        BackupCloudProperties.ProviderConfig cfg = configFor(provider);
        if (!cfg.isConfigured()) {
            throw new BusinessRuleException("CLOUD_PROVIDER_NOT_CONFIGURED", provider + " is not configured.");
        }
        try (S3Client client = buildClient(cfg)) {
            GetObjectRequest req = GetObjectRequest.builder()
                    .bucket(cfg.getBucket())
                    .key(objectKey)
                    .build();
            return client.getObjectAsBytes(req).asByteArray();
        }
    }

    private S3Client buildClient(BackupCloudProperties.ProviderConfig cfg) {
        String regionStr = cfg.getRegion().isBlank() ? "us-east-1" : cfg.getRegion().trim();
        return S3Client.builder()
                .endpointOverride(URI.create(cfg.getEndpoint().trim()))
                .region(Region.of(regionStr))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(cfg.getAccessKey().trim(), cfg.getSecretKey().trim())
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }

    private BackupCloudProperties.ProviderConfig configFor(CloudProvider provider) {
        return switch (provider) {
            case CLOUDFLARE_R2 -> properties.getProviders().getR2();
            case BACKBLAZE_B2 -> properties.getProviders().getB2();
            case AWS_S3 -> properties.getProviders().getS3();
        };
    }
}
