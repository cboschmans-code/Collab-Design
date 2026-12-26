package com.schippernaasttilde.collab.canvas.application.service;

/** The limits, and what new workspaces start with. */
public record CanvasPolicy(
    long softLimitBytes, long hardLimitBytes, int maxGrants, boolean collaborationByDefault) {}
