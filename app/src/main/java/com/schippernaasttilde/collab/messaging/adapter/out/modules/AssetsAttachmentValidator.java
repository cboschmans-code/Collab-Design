package com.schippernaasttilde.collab.messaging.adapter.out.modules;

import com.schippernaasttilde.collab.assets.AssetsApi;
import com.schippernaasttilde.collab.assets.AttachmentCheck;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.messaging.application.port.out.AttachmentValidator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AssetsAttachmentValidator implements AttachmentValidator {

  private final AssetsApi assets;

  AssetsAttachmentValidator(AssetsApi assets) {
    this.assets = assets;
  }

  @Override
  public Set<UUID> refused(UUID workspaceId, UUID userId, UUID channelId, List<UUID> attachments) {
    return switch (assets.checkAttachable(
        workspaceId, userId, OwnerType.CHANNEL, channelId, attachments)) {
      case AttachmentCheck.Attachable() -> Set.of();
      case AttachmentCheck.NotAttachable(var refused) -> refused;
    };
  }
}
