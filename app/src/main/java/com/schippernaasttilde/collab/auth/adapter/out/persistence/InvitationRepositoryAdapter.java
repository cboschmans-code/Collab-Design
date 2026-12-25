package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class InvitationRepositoryAdapter implements InvitationRepository {

  private final JpaInvitations invitations;
  private final InvitationMapper mapper;

  InvitationRepositoryAdapter(JpaInvitations invitations, InvitationMapper mapper) {
    this.invitations = invitations;
    this.mapper = mapper;
  }

  @Override
  public Optional<Invitation> findById(InvitationId id) {
    return invitations.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<Invitation> findOpen(WorkspaceId workspaceId, EmailAddress email) {
    return invitations
        .findByWorkspaceIdAndEmailAndAcceptedAtIsNullAndRevokedAtIsNull(
            workspaceId.value(), email.value())
        .map(this::toDomain);
  }

  @Override
  public List<Invitation> findOpen(EmailAddress email) {
    return invitations.findByEmailAndAcceptedAtIsNullAndRevokedAtIsNull(email.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public void save(Invitation invitation) {
    invitations.save(mapper.toEntity(invitation.state()));
  }

  private Invitation toDomain(InvitationEntity entity) {
    return Invitation.restore(mapper.toState(entity));
  }
}
