package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import java.time.Instant;
import java.util.UUID;

/** Who a document is shared with, as stored. */
public record GrantRecord(
    GrantView.SubjectType subjectType,
    UUID subjectId,
    GrantView.Role role,
    UUID grantedBy,
    Instant grantedAt) {}
