package com.schippernaasttilde.collab.auth.application.view;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.time.Instant;

public record MemberView(UserSummary user, WorkspaceRole role, Instant joinedAt) {}
