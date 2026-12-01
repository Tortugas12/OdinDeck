package dev.odindeck.launcher.core.config

import dev.odindeck.launcher.BuildConfig

/**
 * Centralized branding configuration populated from gradle.properties via BuildConfig.
 * Changing APP_NAME, APP_ID, BRIDGE_NAME, or GITHUB_OWNER in gradle.properties rebrands the app cleanly.
 */
object BrandConfig {
    val appName: String = BuildConfig.APP_NAME
    val appId: String = BuildConfig.APP_ID
    val bridgeName: String = BuildConfig.BRIDGE_NAME
    val githubOwner: String = BuildConfig.GITHUB_OWNER

    val defaultRootFolderName: String = appName
    val themesRelativePath: String = "$defaultRootFolderName/Themes"
    const val ROMS_RELATIVE_PATH: String = "ROMs"
    val downloadNotificationChannelId: String = "${appId.replace('.', '_')}_downloads"
    val syncNotificationChannelId: String = "${appId.replace('.', '_')}_sync"
    val userAgent: String = "$appName/${BuildConfig.VERSION_NAME} (Android)"
}
