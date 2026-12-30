package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.InvalidField;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Map;
import java.util.UUID;

/** Announces a file. The browser then puts it in storage itself. */
@UseCase
public interface RequestUploadUseCase {

  Either<AssetFailure, UploadTicket> handle(RequestUpload command);

  record RequestUpload(
      UUID userId,
      UUID workspaceId,
      OwnerType ownerType,
      UUID ownerId,
      String fileName,
      String contentType,
      long sizeBytes) {

    public RequestUpload {
      if (!Input.isText(fileName) || !Input.isText(contentType)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RequestUpload> validateThenCreate(
        UUID userId,
        UUID workspaceId,
        OwnerType ownerType,
        UUID ownerId,
        String fileName,
        String contentType,
        long sizeBytes) {
      return Validation.combine(
              Input.text(fileName, InvalidField.FILE_NAME),
              Input.text(contentType, InvalidField.CONTENT_TYPE))
          .ap((validName, validType) ->
              new RequestUpload(
                  userId, workspaceId, ownerType, ownerId, validName, validType, sizeBytes));
    }
  }

  record UploadTicket(UUID assetId, SignedUrl url, Map<String, String> headers) {}
}
