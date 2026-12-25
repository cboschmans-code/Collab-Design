package com.schippernaasttilde.collab.assets.domain.model;

/** The module API has its own copy, AssetStatus. */
public enum Status {
  PENDING_UPLOAD,
  SCANNING,
  READY,
  QUARANTINED,
  FAILED,
  DELETED
}
