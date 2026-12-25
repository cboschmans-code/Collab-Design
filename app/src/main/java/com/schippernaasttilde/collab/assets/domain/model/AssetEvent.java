package com.schippernaasttilde.collab.assets.domain.model;

import org.jmolecules.event.annotation.DomainEvent;

@DomainEvent
public sealed interface AssetEvent {

  record UploadConfirmed(Asset.State asset) implements AssetEvent {}

  record AssetRemoved(Asset.State asset, UserId actor) implements AssetEvent {}
}
