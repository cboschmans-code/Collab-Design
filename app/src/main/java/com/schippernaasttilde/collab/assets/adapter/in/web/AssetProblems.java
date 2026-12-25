package com.schippernaasttilde.collab.assets.adapter.in.web;

import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotFound;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotReady;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.IllegalTransition;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidContentType;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileName;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileSize;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidUpload;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.NotPermitted;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.QuotaExceeded;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.ThumbnailNotFound;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.UploadIncomplete;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** One problem code per error. The switches have no default, so a new error has to be added. */
final class AssetProblems {

  record InvalidField(String field, String code) {}

  private AssetProblems() {}

  static ErrorResponseException exception(AssetError error) {
    var problem = of(error);
    return new ErrorResponseException(HttpStatus.valueOf(problem.getStatus()), problem, null);
  }

  private static ProblemDetail of(AssetError error) {
    return switch (error) {
      case InvalidUpload it -> invalid(it.errors());
      case InvalidInput it -> invalid(List.of(it));
      case NotPermitted it -> Problems.of(HttpStatus.FORBIDDEN, "NOT_PERMITTED");
      case AssetNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "ASSET_NOT_FOUND");
      case ThumbnailNotFound it -> Problems.of(HttpStatus.NOT_FOUND, "THUMBNAIL_NOT_FOUND");
      case UploadIncomplete it -> Problems.of(HttpStatus.CONFLICT, "UPLOAD_INCOMPLETE");
      case AssetNotReady it -> Problems.of(HttpStatus.CONFLICT, "ASSET_NOT_READY");
      case IllegalTransition it -> Problems.of(HttpStatus.CONFLICT, "ILLEGAL_ASSET_TRANSITION");
      case QuotaExceeded it -> Problems.of(HttpStatus.CONTENT_TOO_LARGE, "QUOTA_EXCEEDED");
    };
  }

  private static ProblemDetail invalid(List<InvalidInput> errors) {
    var problem = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_UPLOAD");
    problem.setProperty("errors", errors.stream().map(AssetProblems::field).toList());
    return problem;
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidFileName it -> new InvalidField("fileName", "INVALID_FILE_NAME");
      case InvalidContentType it -> new InvalidField("contentType", "INVALID_CONTENT_TYPE");
      case InvalidFileSize it -> new InvalidField("sizeBytes", "INVALID_FILE_SIZE");
    };
  }
}
