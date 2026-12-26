package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.util.UUID;

@Embeddable
record GrantRow(
    @Enumerated(EnumType.STRING) GrantSubject.Type subjectType,
    UUID subjectId,
    @Enumerated(EnumType.STRING) GrantRole role,
    UUID grantedBy,
    Instant grantedAt) {}
