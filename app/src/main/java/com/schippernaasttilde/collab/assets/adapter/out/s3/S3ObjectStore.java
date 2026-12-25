package com.schippernaasttilde.collab.assets.adapter.out.s3;

import com.schippernaasttilde.collab.assets.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.assets.config.AssetsProperties;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import java.net.URI;
import java.time.Duration;
import java.util.OptionalLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
@Profile("app")
class S3ObjectStore implements ObjectStore, AutoCloseable {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

  /** Copying 100 MB takes a while; the rest answers at once. */
  private static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);

  private final AssetsProperties properties;
  private final S3Client client;
  private final S3Presigner presigner;

  S3ObjectStore(AssetsProperties properties) {
    this.properties = properties;
    var s3 = properties.s3();
    var credentials =
        StaticCredentialsProvider.create(
            AwsBasicCredentials.create(s3.accessKey(), s3.secretKey()));
    client =
        S3Client.builder()
            .endpointOverride(s3.endpoint())
            .region(Region.of(s3.region()))
            .credentialsProvider(credentials)
            .forcePathStyle(true)
            // Not every S3 server knows the newer checksums.
            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
            .httpClientBuilder(
                UrlConnectionHttpClient.builder()
                    .connectionTimeout(CONNECT_TIMEOUT)
                    .socketTimeout(CALL_TIMEOUT))
            .overrideConfiguration(it -> it.apiCallTimeout(CALL_TIMEOUT))
            .build();
    presigner =
        S3Presigner.builder()
            .endpointOverride(s3.publicEndpoint())
            .region(Region.of(s3.region()))
            .credentialsProvider(credentials)
            .s3Client(client)
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
  }

  @Override
  public SignedUrl presignUpload(String key, String contentType, long sizeBytes) {
    var signed =
        presigner.presignPutObject(it ->
            it.signatureDuration(properties.uploadUrlTtl())
                .putObjectRequest(put ->
                    put.bucket(properties.bucketUploads())
                        .key(key)
                        .contentType(contentType)
                        .contentLength(sizeBytes)));
    return new SignedUrl(URI.create(signed.url().toString()), signed.expiration());
  }

  @Override
  public SignedUrl presignDownload(String key, String contentType, String contentDisposition) {
    return presignGet(
        properties.downloadUrlTtl(),
        it ->
            it.bucket(properties.bucketUploads())
                .key(key)
                .responseContentType(contentType)
                .responseContentDisposition(contentDisposition));
  }

  @Override
  public SignedUrl presignThumbnail(String key) {
    return presignGet(
        properties.thumbnailUrlTtl(),
        it -> it.bucket(properties.bucketThumbnails()).key(key).responseContentType("image/webp"));
  }

  private SignedUrl presignGet(Duration timeToLive, Consumer<GetObjectRequest.Builder> request) {
    var signed =
        presigner.presignGetObject(
            it -> it.signatureDuration(timeToLive).getObjectRequest(request));
    return new SignedUrl(URI.create(signed.url().toString()), signed.expiration());
  }

  @Override
  public OptionalLong size(String key) {
    return call(
        () ->
            OptionalLong.of(
                client
                    .headObject(it -> it.bucket(properties.bucketUploads()).key(key))
                    .contentLength()),
        OptionalLong.empty());
  }

  @Override
  public boolean copy(String from, String to) {
    var bucket = properties.bucketUploads();
    return call(
        () -> {
          client.copyObject(it ->
              it.sourceBucket(bucket).sourceKey(from).destinationBucket(bucket).destinationKey(to));
          return true;
        },
        false);
  }

  @Override
  public void delete(String key) {
    call(
        () -> client.deleteObject(it -> it.bucket(properties.bucketUploads()).key(key)) != null,
        false);
  }

  private static <T> T call(Supplier<T> request, T whenMissing) {
    try {
      return request.get();
    } catch (S3Exception e) {
      if (e.statusCode() == 404 && !(e instanceof NoSuchBucketException)) {
        return whenMissing;
      }
      throw new DependencyUnavailable("Object storage", e);
    } catch (SdkException e) {
      throw new DependencyUnavailable("Object storage", e);
    }
  }

  @Override
  public void close() {
    presigner.close();
    client.close();
  }
}
