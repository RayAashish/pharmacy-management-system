package com.raysi.pharmaflow.backup.port;

public interface CloudBackupPort {

    enum CloudProvider {
        CLOUDFLARE_R2,
        BACKBLAZE_B2,
        AWS_S3
    }

    boolean isProviderConfigured(CloudProvider provider);

    String getConfiguredBucket(CloudProvider provider);

    String getConfiguredEndpoint(CloudProvider provider);

    String uploadEncryptedSnapshot(CloudProvider provider, String objectKey, byte[] encryptedBytes);

    byte[] downloadEncryptedSnapshot(CloudProvider provider, String objectKey);
}
