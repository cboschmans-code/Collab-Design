package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.util.UUID;

@Embeddable
record GrantRow(
    @Enumerated(EnumType.STRING) GrantView.SubjectType subjectType,
    UUID subjectId,
    @Enumerated(EnumType.STRING) GrantView.Role role,
    UUID grantedBy,
    Instant grantedAt) {}
