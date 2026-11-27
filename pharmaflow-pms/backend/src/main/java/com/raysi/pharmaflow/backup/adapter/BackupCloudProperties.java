package com.raysi.pharmaflow.backup.adapter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "pharmaflow.backup")
public class BackupCloudProperties {

    private String localDir = "auto";
    private String encryptionMasterKey = "";
    private Providers providers = new Providers();

    public String getLocalDir() { return localDir; }
    public void setLocalDir(String localDir) { this.localDir = localDir; }
    public String getEncryptionMasterKey() { return encryptionMasterKey; }
    public void setEncryptionMasterKey(String encryptionMasterKey) { this.encryptionMasterKey = encryptionMasterKey; }
    public Providers getProviders() { return providers; }
    public void setProviders(Providers providers) { this.providers = providers; }

    public static class Providers {
        private ProviderConfig r2 = new ProviderConfig();
        private ProviderConfig b2 = new ProviderConfig();
        private ProviderConfig s3 = new ProviderConfig();

        public ProviderConfig getR2() { return r2; }
        public void setR2(ProviderConfig r2) { this.r2 = r2; }
        public ProviderConfig getB2() { return b2; }
        public void setB2(ProviderConfig b2) { this.b2 = b2; }
        public ProviderConfig getS3() { return s3; }
        public void setS3(ProviderConfig s3) { this.s3 = s3; }
    }

    public static class ProviderConfig {
        private boolean enabled;
        private String endpoint = "";
        private String region = "us-east-1";
        private String bucket = "";
        private String accessKey = "";
        private String secretKey = "";

        public boolean isConfigured() {
            return enabled
                    && !endpoint.isBlank()
                    && !bucket.isBlank()
                    && !accessKey.isBlank()
                    && !secretKey.isBlank();
        }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getBucket() { return bucket; }
        public void setBucket(String bucket) { this.bucket = bucket; }
        public String getAccessKey() { return accessKey; }
        public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
    }
}
