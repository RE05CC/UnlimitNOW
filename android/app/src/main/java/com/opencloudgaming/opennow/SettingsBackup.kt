package com.opencloudgaming.opennow

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val SETTINGS_BACKUP_FORMAT = "opennow-settings"
private const val SETTINGS_BACKUP_VERSION = 1
internal const val MAX_SETTINGS_BACKUP_BYTES = 2 * 1024 * 1024

@Serializable
private data class SettingsBackup(
    val format: String,
    val version: Int,
    val settings: AppSettings,
)

internal fun encodeSettingsBackup(settings: AppSettings): ByteArray {
    // A proxy URI can contain credentials or private routing data. A portable settings
    // file must never move this device's proxy to another installation.
    val backup = SettingsBackup(
        format = SETTINGS_BACKUP_FORMAT,
        version = SETTINGS_BACKUP_VERSION,
        settings = settings.copy(stream = settings.stream.copy(sessionProxyUrl = "", sessionProxyEnabled = false)),
    )
    return OpenNowJson.encodeToString(backup).toByteArray(Charsets.UTF_8).also {
        require(it.size <= MAX_SETTINGS_BACKUP_BYTES) { "Settings backup is too large" }
    }
}

internal fun decodeSettingsBackup(input: InputStream, local: AppSettings? = null): AppSettings {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(output.size() + count <= MAX_SETTINGS_BACKUP_BYTES) { "Settings backup is too large" }
        output.write(buffer, 0, count)
    }
    val bytes = output.toByteArray()
    val backup = OpenNowJson.decodeFromString<SettingsBackup>(bytes.toString(Charsets.UTF_8))
    require(backup.format == SETTINGS_BACKUP_FORMAT) { "Choose a compatible UnlimitNOW settings backup" }
    require(backup.version == SETTINGS_BACKUP_VERSION) { "Unsupported settings backup version" }
    // Keep the local route when importing either a redacted backup or a legacy
    // file containing a proxy. Importing a file cannot redirect future sessions.
    val incoming = backup.settings
    val settings = incoming.copy(stream = incoming.stream.copy(
        sessionProxyEnabled = local?.stream?.sessionProxyEnabled == true,
        sessionProxyUrl = local?.stream?.sessionProxyUrl.orEmpty(),
    ))
    return settings.withCurrentStreamPresentationDefaults()
        .normalizedForAndroid()
        .normalizingGameTouchLayouts()
}
