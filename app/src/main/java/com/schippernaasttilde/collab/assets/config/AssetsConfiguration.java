package com.schippernaasttilde.collab.assets.config;

import com.schippernaasttilde.collab.assets.application.service.DeleteAssetsHandler;
import com.schippernaasttilde.collab.assets.application.service.ReadAssetsHandler;
import com.schippernaasttilde.collab.assets.application.service.RecordProcessingHandler;
import com.schippernaasttilde.collab.assets.application.service.UploadAssetsHandler;
import com.schippernaasttilde.collab.assets.domain.factory.AssetFactory;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
import com.schippernaasttilde.collab.assets.domain.service.QuotaPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/**
 * What only the app role needs. The module API, for attachments and retention, is found by
 * component scanning and exists in both roles.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(AssetsProperties.class)
@Import({
  AssetFactory.class,
  UploadAssetsHandler.class,
  ReadAssetsHandler.class,
  DeleteAssetsHandler.class,
  RecordProcessingHandler.class
})
class AssetsConfiguration {

  @Bean
  QuotaPolicy quotaPolicy(AssetsProperties properties) {
    return new QuotaPolicy(properties.workspaceQuotaBytes());
  }

  @Bean
  UploadPolicy uploadPolicy(AssetsProperties properties) {
    return new UploadPolicy(properties.maxSizeBytes(), properties.scanTimeout());
  }
}
