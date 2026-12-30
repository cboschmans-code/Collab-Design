package com.schippernaasttilde.collab.assets.adapter.in.web;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotReady;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.IllegalTransition;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.InvalidUpload;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.NotPermitted;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.QuotaExceeded;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.ThumbnailNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.UploadIncomplete;
import com.schippernaasttilde.collab.shared.web.Problems;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class AssetProblems {

  record InvalidField(String field, String code) {}

  private AssetProblems() {}

  /** A command as the use cases take it, or the refusal that says what is wrong with it. */
  static <T> Either<AssetFailure, T> valid(Validation<Seq<AssetFailure.InvalidField>, T> command) {
    return command.toEither().mapLeft(fields -> new InvalidUpload(fields.toJavaList()));
  }

  static ErrorResponseException exception(AssetFailure failure) {
    var problem = of(failure);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(AssetFailure failure) {
    return switch (failure) {
      case InvalidUpload it -> invalid(it.fields());
      case NotPermitted it -> Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED");
      case AssetNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "ASSET_NOT_FOUND");
      case ThumbnailNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "THUMBNAIL_NOT_FOUND");
      case UploadIncomplete it -> Problems.of(HttpStatus.CONFLICT, "UPLOAD_INCOMPLETE");
      case AssetNotReady it -> Problems.of(HttpStatus.CONFLICT, "ASSET_NOT_READY");
      case IllegalTransition it -> Problems.of(HttpStatus.CONFLICT, "ILLEGAL_ASSET_TRANSITION");
      case QuotaExceeded it -> Problems.of(HttpStatus.CONTENT_TOO_LARGE, "QUOTA_EXCEEDED");
    };
  }

  private static ProblemDetail invalid(List<AssetFailure.InvalidField> fields) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_UPLOAD");
    problem.setProperty("errors", fields.stream().map(AssetProblems::field).toList());
    return problem;
  }

  private static InvalidField field(AssetFailure.InvalidField field) {
    return switch (field) {
      case FILE_NAME -> new InvalidField("fileName", "INVALID_FILE_NAME");
      case CONTENT_TYPE -> new InvalidField("contentType", "INVALID_CONTENT_TYPE");
      case SIZE -> new InvalidField("sizeBytes", "INVALID_FILE_SIZE");
      case SCAN_STATUS -> new InvalidField("scanStatus", "INVALID_SCAN_STATUS");
      case THUMBNAIL_KEYS -> new InvalidField("thumbnailKeys", "INVALID_THUMBNAIL_KEYS");
    };
  }
}
