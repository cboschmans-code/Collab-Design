package com.schippernaasttilde.collab.messaging.adapter.in.ws;

/** Ends the connection with an ERROR frame that has this code as its message. */
class StompRefusal extends RuntimeException {

  private final String code;

  StompRefusal(String code) {
    super(code);
    this.code = code;
  }

  String code() {
    return code;
  }
}
