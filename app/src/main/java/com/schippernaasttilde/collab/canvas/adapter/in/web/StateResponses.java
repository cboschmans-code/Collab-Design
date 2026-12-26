package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.view.StateView;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** A stored state as a download, read from the database while it is sent. */
public final class StateResponses {

  private StateResponses() {}

  public static ResponseEntity.BodyBuilder headers(StateView state) {
    return ResponseEntity.ok()
        .header("X-Snapshot-Version", String.valueOf(state.version()))
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .contentLength(state.sizeBytes());
  }

  public static ResponseEntity<Resource> of(StateView state) {
    return headers(state).body(body(state));
  }

  public static Resource body(StateView state) {
    return new InputStreamResource(state.content());
  }
}
