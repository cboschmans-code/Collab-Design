package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.QueryThumbnails;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.canvas.api.ThumbnailsApi;
import com.schippernaasttilde.contracts.canvas.model.SignedUrl;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class ThumbnailsController implements ThumbnailsApi {

  private final QueryThumbnails queries;

  ThumbnailsController(QueryThumbnails queries) {
    this.queries = queries;
  }

  @Override
  public ResponseEntity<SignedUrl> getDocumentThumbnail(UUID id, Boolean redirect) {
    var link =
        queries.thumbnail(CurrentUser.get().id(), id).getOrElseThrow(CanvasProblems::exception);
    return redirect
        ? ResponseEntity.status(HttpStatus.FOUND).location(link.url()).build()
        : ResponseEntity.ok(Links.body(link));
  }
}
