package dev.msritian.ui

/** Only the fresh account screen starts a journey. A retry can finish one, never start one. */
internal enum class TourOffer {
    IDLE, ONBOARDING, IMPORTED;

    fun accountSaved(fresh: Boolean) = if (fresh) ONBOARDING else IDLE

    fun syncFinished(success: Boolean) = if (this == ONBOARDING && success) IMPORTED else this

    fun shouldPresent(homeReady: Boolean, importedProfile: String?, visibleProfile: String?) =
        this == IMPORTED && homeReady && importedProfile != null && importedProfile == visibleProfile
}
