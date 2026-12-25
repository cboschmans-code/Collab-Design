/**
 * Search, notifications, asset processing, exports and retention. No module may depend on this one.
 */
@ApplicationModule(allowedDependencies = {"shared", "auth", "assets", "messaging", "canvas"})
package com.schippernaasttilde.collab.worker;

import org.springframework.modulith.ApplicationModule;
