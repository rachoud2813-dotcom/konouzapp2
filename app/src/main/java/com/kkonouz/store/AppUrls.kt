package com.kkonouz.store

/** Website pages the navigation bar opens in the shopping WebView (shared by MainActivity and the native screens). */
object AppUrls {
    const val HOME = "https://kkonouz.com/ar/app-home"
    const val AUTHORS = "https://kkonouz.com/ar/authors"
}

/** "Contact us" details, taken from the website's contact page. Social links: a link left empty is hidden. */
object ContactInfo {
    const val EMAIL = "info@kkonouz.com"
    const val ADDRESS = "اقامة بن مسايب الكيفان - تلمسان الجزائر"

    /** The shop's exact position and the name shown on the map pin. */
    const val LATITUDE = 34.88330652361308
    const val LONGITUDE = -1.3261263423276004
    const val MAP_LABEL = "دار كنوز للطباعة والنشر والتوزيع"

    /** Shown text -> number to dial. */
    val PHONES = listOf(
        "213+ (042) 35 - 03 - 02" to "+21342350302",
        "213 + (0) 557 - 04 - 29 - 96" to "+213557042996",
        "213 + (0) 770 - 33 - 27 - 90" to "+213770332790"
    )

    const val FACEBOOK = "https://www.facebook.com/darkkonouz/"
    const val INSTAGRAM = "https://www.instagram.com/darkkonouz13/"
    const val LINKEDIN = "https://www.linkedin.com/in/dar-konouz"
    const val X_TWITTER = "https://x.com/Darkonouz"
}
