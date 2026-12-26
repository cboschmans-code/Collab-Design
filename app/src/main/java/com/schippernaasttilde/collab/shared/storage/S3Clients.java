package com.schippernaasttilde.collab.shared.storage;

import java.net.URI;
import java.time.Duration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Object storage, as every module that uses it needs it. */
public final class S3Clients {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

  private S3Clients() {}

  /**
   * @param callTimeout for one call, including the transfer of the file
   */
  public static S3Client create(
      URI endpoint, String region, String accessKey, String secretKey, Duration callTimeout) {
    return S3Client.builder()
        .endpointOverride(endpoint)
        .region(Region.of(region))
        .credentialsProvider(credentials(accessKey, secretKey))
        .forcePathStyle(true)
        // Not every S3 server knows the newer checksums.
        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
        .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
        .httpClientBuilder(
            UrlConnectionHttpClient.builder()
                .connectionTimeout(CONNECT_TIMEOUT)
                .socketTimeout(callTimeout))
        .overrideConfiguration(it -> it.apiCallTimeout(callTimeout))
        .build();
  }

  public static StaticCredentialsProvider credentials(String accessKey, String secretKey) {
    return StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
  }
}
