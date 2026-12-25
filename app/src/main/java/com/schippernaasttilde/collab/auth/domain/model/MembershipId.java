package com.schippernaasttilde.collab.auth.domain.model;

import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record MembershipId(WorkspaceId workspaceId, UserId userId) {}
