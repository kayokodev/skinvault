package com.kayokosdev.skinvault

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.nio.file.Files

/**
 * Settings stored in `config/skinvault/config.json`.
 *
 * The API key is a secret: it lives in this separate file (not in skins.json, which
 * people may share) and is never logged.
 */
@Serializable
data class MineSkinSettings(
    /** Get one at https://account.mineskin.org/keys */
    val apiKey: String = "",
    /** "unlisted" (default), "public" or "private" */
    val visibility: String = "unlisted",
    /** "auto" (default, detected by MineSkin), "classic" or "slim" */
    val variant: String = "auto"
)

object SkinVaultConfig {

    private val logger = LoggerFactory.getLogger("SkinVault/Config")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    private val configDir = FabricLoader.getInstance().configDir.resolve("skinvault")
    private val configFile = configDir.resolve("config.json")

    private val validVisibilities = setOf("public", "unlisted", "private")
    private val validVariants = setOf("classic", "slim")

    /** Re-read on every call so edits to the file take effect without restarting the game. */
    fun load(): MineSkinSettings {
        if (!Files.exists(configFile)) {
            writeTemplate()
            return MineSkinSettings()
        }
        return try {
            val raw = json.decodeFromString<MineSkinSettings>(Files.readString(configFile))
            raw.copy(
                apiKey = raw.apiKey.trim(),
                visibility = raw.visibility.trim().lowercase().takeIf { it in validVisibilities } ?: "unlisted",
                variant = raw.variant.trim().lowercase().takeIf { it in validVariants } ?: "auto"
            )
        } catch (e: Exception) {
            logger.error("Failed to read config.json: ${e.message}")
            MineSkinSettings()
        }
    }

    /** Creates an empty config so the player can find and fill it in. */
    private fun writeTemplate() {
        try {
            Files.createDirectories(configDir)
            Files.writeString(configFile, json.encodeToString(MineSkinSettings()))
        } catch (e: Exception) {
            logger.error("Failed to create config.json: ${e.message}")
        }
    }
}