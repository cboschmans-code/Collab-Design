package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;

/** Ties a login to the browser that started it, through a cookie. */
final class LoginBrowser {

  private LoginBrowser() {}

  static String hash(String cookie) {
    return RefreshTokenHash.of(cookie).value();
  }
}
