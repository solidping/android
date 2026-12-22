package io.solidping.app

/**
 * The web view's Chromium. Google Play updates it apart from Android, so an old phone usually has a
 * recent one; a phone that never updated it would show a blank dashboard.
 */
object WebViewVersion {
    /** The oldest Chromium the dashboard is built for (Vite's and Tailwind's own minimum). */
    const val MINIMUM = 111

    /** True when [versionName], such as "113.0.5672.136", is known to be too old. */
    fun isOutdated(versionName: String?): Boolean {
        val major = versionName?.substringBefore(".")?.toIntOrNull() ?: return false
        return major < MINIMUM
    }
}
