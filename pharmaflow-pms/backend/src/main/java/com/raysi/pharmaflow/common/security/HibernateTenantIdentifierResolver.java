package com.raysi.pharmaflow.common.security;

import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

@Configuration
public class HibernateTenantIdentifierResolver implements CurrentTenantIdentifierResolver<UUID> {

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        return TenantContext.currentTenantIdOrPlatform();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return false;
    }

    @Bean
    public HibernatePropertiesCustomizer tenantHibernatePropertiesCustomizer(
            HibernateTenantIdentifierResolver resolver
    ) {
        return properties -> properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
    }
}
