package dev.msritian.ui

import android.content.Context
import dev.msritian.portal.PortalSyncEnvironment
import java.time.LocalDateTime

internal fun Context.expectedHomeGreeting(): String =
    getString(homeGreetingResource(LocalDateTime.now(PortalSyncEnvironment.clock()).hour))
