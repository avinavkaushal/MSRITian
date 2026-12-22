package dev.msritian.ui

/** The invitation belongs to the first successful import, even if setup needed multiple attempts. */
internal fun shouldOfferTour(homeReady: Boolean, importedProfile: String?, visibleProfile: String?) =
    homeReady && importedProfile != null && importedProfile == visibleProfile
