package com.raysi.pharmaflow.backup.adapter;

import com.raysi.pharmaflow.backup.port.CloudBackupPort;

import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "pharmaflow.backup.provider", havingValue = "s3")
public class S3BackupAdapter implements CloudBackupPort {

    private final String bucket;
    private final String region;
    private final String prefix;

    public S3BackupAdapter(
            @Value("${pharmaflow.backup.s3.bucket:}") String bucket,
            @Value("${pharmaflow.backup.s3.region:us-east-1}") String region,
            @Value("${pharmaflow.backup.s3.prefix:pharmaflow-backups/}") String prefix
    ) {
        this.bucket = bucket;
        this.region = region;
        this.prefix = prefix;
    }

    @Override
    public String adapterType() {
        return "AWS_S3_CLOUD";
    }

    @Override
    public BackupSnapshotResult createSnapshot(String triggeredBy, String notes) {
        if (bucket.isBlank()) {
            throw new BusinessRuleException(
                    "S3_NOT_CONFIGURED",
                    "S3 backup adapter selected (region=" + region + ", prefix=" + prefix
                            + ") but PHARMAFLOW_S3_BUCKET and AWS credentials are not configured."
            );
        }
        throw new BusinessRuleException(
                "S3_ADAPTER_STUB",
                "AWS S3 upload stub ready for bucket s3://" + bucket + "/" + prefix
                        + ". Configure AWS SDK v2 client in Phase 2 cloud sync."
        );
    }
}
