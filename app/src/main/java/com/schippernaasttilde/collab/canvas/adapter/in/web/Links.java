package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.contracts.canvas.model.SignedUrl;

final class Links {

  private Links() {}

  static SignedUrl body(SignedLink link) {
    return new SignedUrl(link.url().toString(), link.expiresAt());
  }
}
