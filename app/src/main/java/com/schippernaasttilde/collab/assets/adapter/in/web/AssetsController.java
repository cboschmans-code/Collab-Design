package com.schippernaasttilde.collab.assets.adapter.in.web;

import static com.schippernaasttilde.collab.assets.adapter.in.web.AssetProblems.valid;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.in.ConfirmUploadUseCase;
import com.schippernaasttilde.collab.assets.application.port.in.ConfirmUploadUseCase.ConfirmUpload;
import com.schippernaasttilde.collab.assets.application.port.in.DeleteAssetUseCase;
import com.schippernaasttilde.collab.assets.application.port.in.DeleteAssetUseCase.DeleteAsset;
import com.schippernaasttilde.collab.assets.application.port.in.ReadAssets;
import com.schippernaasttilde.collab.assets.application.port.in.RequestUploadUseCase;
import com.schippernaasttilde.collab.assets.application.port.in.RequestUploadUseCase.RequestUpload;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.shared.ratelimit.RateLimits;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class AssetsController implements com.schippernaasttilde.contracts.assets.api.AssetsApi {

  private static final String UPLOADS = "asset-uploads";

  private final RequestUploadUseCase requestUpload;
  private final ConfirmUploadUseCase confirmUpload;
  private final ReadAssets reads;
  private final DeleteAssetUseCase deleteAsset;
  private final RateLimits rateLimits;
  private final int uploadsPerMinute;

  AssetsController(
      RequestUploadUseCase requestUpload,
      ConfirmUploadUseCase confirmUpload,
      ReadAssets reads,
      DeleteAssetUseCase deleteAsset,
      RateLimits rateLimits,
      @Value("${collab.assets.uploads-per-minute}") int uploadsPerMinute) {
    this.requestUpload = requestUpload;
    this.confirmUpload = confirmUpload;
    this.reads = reads;
    this.deleteAsset = deleteAsset;
    this.rateLimits = rateLimits;
    this.uploadsPerMinute = uploadsPerMinute;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.UploadTicket> requestUpload(
      com.schippernaasttilde.contracts.assets.model.NewUpload request) {
    var userId = CurrentUser.get().id();
    rateLimits.check(UPLOADS, userId, uploadsPerMinute, Duration.ofMinutes(1));
    var ticket =
        valid(
                RequestUpload.validateThenCreate(
                    userId,
                    request.getWorkspaceId(),
                    OwnerType.valueOf(request.getOwnerType().name()),
                    request.getOwnerId(),
                    request.getFileName(),
                    request.getContentType(),
                    request.getSizeBytes()))
            .flatMap(requestUpload::handle)
            .getOrElseThrow(AssetProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new com.schippernaasttilde.contracts.assets.model.UploadTicket(
                ticket.assetId(),
                ticket.url().url().toString(),
                ticket.headers(),
                ticket.url().expiresAt()));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.Asset> completeUpload(
      UUID id) {
    return ResponseEntity.ok(
        asset(
            confirmUpload
                .handle(new ConfirmUpload(CurrentUser.get().id(), id))
                .getOrElseThrow(AssetProblems::exception)));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.Asset> getAsset(UUID id) {
    return ResponseEntity.ok(
        asset(reads.get(CurrentUser.get().id(), id).getOrElseThrow(AssetProblems::exception)));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.AssetList> getAssets(
      List<UUID> ids) {
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.assets.model.AssetList(
            reads.getMany(CurrentUser.get().id(), ids).stream()
                .map(AssetsController::asset)
                .toList()));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.SignedUrl> downloadAsset(
      UUID id, Boolean redirect) {
    var url =
        reads.downloadUrl(CurrentUser.get().id(), id).getOrElseThrow(AssetProblems::exception);
    return answer(url, redirect);
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.assets.model.SignedUrl> getAssetThumbnail(
      UUID id, Integer size, Boolean redirect) {
    var url =
        reads
            .thumbnailUrl(CurrentUser.get().id(), id, size)
            .getOrElseThrow(AssetProblems::exception);
    return answer(url, redirect);
  }

  @Override
  public ResponseEntity<Void> deleteAsset(UUID id) {
    deleteAsset
        .handle(new DeleteAsset(CurrentUser.get().id(), id))
        .getOrElseThrow(AssetProblems::exception);
    return ResponseEntity.noContent().build();
  }

  private static ResponseEntity<com.schippernaasttilde.contracts.assets.model.SignedUrl> answer(
      SignedUrl url, boolean redirect) {
    return redirect
        ? ResponseEntity.status(HttpStatus.FOUND).location(url.url()).build()
        : ResponseEntity.ok(
            new com.schippernaasttilde.contracts.assets.model.SignedUrl(
                url.url().toString(), url.expiresAt()));
  }

  private static com.schippernaasttilde.contracts.assets.model.Asset asset(AssetView it) {
    return new com.schippernaasttilde.contracts.assets.model.Asset(
            it.id(),
            it.workspaceId(),
            com.schippernaasttilde.contracts.assets.model.OwnerType.valueOf(it.ownerType().name()),
            it.ownerId(),
            it.uploadedBy(),
            it.fileName(),
            it.contentType(),
            it.sizeBytes(),
            com.schippernaasttilde.contracts.assets.model.AssetStatus.valueOf(it.status().name()),
            it.hasThumbnail(),
            it.createdAt())
        .width(it.width())
        .height(it.height());
  }
}
