package com.schippernaasttilde.collab.worker.adapter.out.s3;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.shared.storage.S3Clients;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.config.WorkerProperties;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
@Profile("worker")
class S3ObjectStore implements ObjectStore, DisposableBean {

  /** For a file of 100 MB. */
  private static final Duration CALL_TIMEOUT = Duration.ofMinutes(2);

  private static final Duration LINK_TTL = Duration.ofMinutes(5);

  private static final int MAX_DELETES = 1_000;

  private final String uploads;
  private final String thumbnails;
  private final String exports;
  private final S3Client client;
  private final S3Presigner presigner;

  S3ObjectStore(WorkerProperties properties) {
    var storage = properties.storage();
    uploads = storage.bucketUploads();
    thumbnails = storage.bucketThumbnails();
    exports = storage.bucketExports();
    client =
        S3Clients.create(
            storage.endpoint(),
            storage.region(),
            storage.accessKey(),
            storage.secretKey(),
            CALL_TIMEOUT);
    presigner =
        S3Presigner.builder()
            .endpointOverride(storage.endpoint())
            .region(Region.of(storage.region()))
            .credentialsProvider(S3Clients.credentials(storage.accessKey(), storage.secretKey()))
            .s3Client(client)
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
  }

  @Override
  public Optional<String> download(String key, Path to) {
    try {
      return Optional.of(
          client.getObject(
              it -> it.bucket(uploads).key(key),
              (response, content) -> {
                var digest = MessageDigest.getInstance("SHA-256");
                try (var hashing = new DigestInputStream(content, digest)) {
                  Files.copy(hashing, to, StandardCopyOption.REPLACE_EXISTING);
                }
                return HexFormat.of().formatHex(digest.digest());
              }));
    } catch (S3Exception e) {
      if (e.statusCode() == 404 && !(e instanceof NoSuchBucketException)) {
        return Optional.empty();
      }
      throw new DependencyUnavailable("Object storage", e);
    } catch (SdkException e) {
      throw new DependencyUnavailable("Object storage", e);
    }
  }

  @Override
  public void putThumbnail(String key, Path file) {
    put(thumbnails, key, "image/webp", file);
  }

  @Override
  public void putExport(String key, String contentType, Path file) {
    put(exports, key, contentType, file);
  }

  private void put(String bucket, String key, String contentType, Path file) {
    try {
      client.putObject(it -> it.bucket(bucket).key(key).contentType(contentType), file);
    } catch (SdkException e) {
      throw new DependencyUnavailable("Object storage", e);
    }
  }

  @Override
  public URI linkToUpload(String key) {
    return link(uploads, key);
  }

  @Override
  public URI linkToThumbnail(String key) {
    return link(thumbnails, key);
  }

  private URI link(String bucket, String key) {
    var signed =
        presigner.presignGetObject(it ->
            it.signatureDuration(LINK_TTL).getObjectRequest(get -> get.bucket(bucket).key(key)));
    return URI.create(signed.url().toString());
  }

  @Override
  public void delete(List<String> keys) {
    var byBucket =
        keys.stream()
            .collect(Collectors.groupingBy(it -> it.endsWith(".webp") ? thumbnails : uploads));
    byBucket.forEach((bucket, all) -> {
      for (int i = 0; i < all.size(); i += MAX_DELETES) {
        delete(bucket, all.subList(i, Math.min(all.size(), i + MAX_DELETES)));
      }
    });
  }

  private void delete(String bucket, List<String> keys) {
    var objects = keys.stream().map(it -> ObjectIdentifier.builder().key(it).build()).toList();
    try {
      var result =
          client.deleteObjects(
              it -> it.bucket(bucket).delete(delete -> delete.objects(objects).quiet(true)));
      for (var error : result.errors()) {
        if (!"NoSuchKey".equals(error.code())) {
          throw new IllegalStateException("Could not delete " + error.key() + ": " + error.code());
        }
      }
    } catch (SdkException e) {
      throw new DependencyUnavailable("Object storage", e);
    }
  }

  @Override
  public void destroy() {
    presigner.close();
    client.close();
  }
}
