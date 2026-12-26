package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface JpaAssets extends JpaRepository<AssetEntity, UUID> {

  @Query(
      """
      select a from AssetEntity a
      where a.status = com.schippernaasttilde.collab.assets.domain.model.Status.DELETED
        and a.deletedAt < :cutoff and a.workspaceId not in :skipWorkspaces
      order by a.deletedAt
      """)
  List<AssetEntity> findDeletedBefore(Instant cutoff, Collection<UUID> skipWorkspaces, Limit limit);

  List<AssetEntity> findByWorkspaceIdAndOwnerTypeNot(
      UUID workspaceId, OwnerKind ownerType, Limit limit);
}
