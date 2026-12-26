package com.schippernaasttilde.collab.canvas.adapter.out.s3;

import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.collab.canvas.config.CanvasProperties;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.shared.storage.S3Clients;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component("canvasObjectStore")
@Profile("app")
class S3ObjectStore implements ObjectStore, AutoCloseable {

  private static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);

  private final CanvasProperties.Storage properties;
  private final S3Client client;
  private final S3Presigner presigner;

  S3ObjectStore(CanvasProperties canvas) {
    properties = canvas.storage();
    client =
        S3Clients.create(
            properties.endpoint(),
            properties.region(),
            properties.accessKey(),
            properties.secretKey(),
            CALL_TIMEOUT);
    presigner =
        S3Presigner.builder()
            .endpointOverride(properties.publicEndpoint())
            .region(Region.of(properties.region()))
            .credentialsProvider(
                S3Clients.credentials(properties.accessKey(), properties.secretKey()))
            .s3Client(client)
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
  }

  @Override
  public SignedLink thumbnail(String key) {
    return presign(
        properties.thumbnailUrlTtl(),
        it -> it.bucket(properties.bucketThumbnails()).key(key).responseContentType("image/webp"));
  }

  @Override
  public SignedLink export(String key, String fileName) {
    var disposition =
        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build();
    return presign(
        properties.exportUrlTtl(),
        it ->
            it.bucket(properties.bucketExports())
                .key(key)
                .responseContentDisposition(disposition.toString()));
  }

  private SignedLink presign(Duration timeToLive, Consumer<GetObjectRequest.Builder> request) {
    var signed =
        presigner.presignGetObject(
            it -> it.signatureDuration(timeToLive).getObjectRequest(request));
    return new SignedLink(URI.create(signed.url().toString()), signed.expiration());
  }

  @Override
  public void deleteExports(List<String> keys) {
    var objects = keys.stream().map(it -> ObjectIdentifier.builder().key(it).build()).toList();
    try {
      var result =
          client.deleteObjects(it ->
              it.bucket(properties.bucketExports())
                  .delete(delete -> delete.objects(objects).quiet(true)));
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
  public void close() {
    presigner.close();
    client.close();
  }
}
