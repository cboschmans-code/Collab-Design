package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.time.LocalTime;

/**
 * The settings of a user as stored.
 *
 * @param quietFrom null, as the other one, when there are no quiet hours
 */
public record NotificationSettingsRecord(
    boolean pushEnabled, LocalTime quietFrom, LocalTime quietTo) {}
