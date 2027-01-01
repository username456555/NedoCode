package com.ras4ek.ras4code.update

import androidx.work.Data

/** One GitHub release offered to the app; patchUrl is set when a delta from this build exists. */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkSha256: String = "",
    val apkSize: Long = 0L,
    val patchUrl: String? = null,
    val patchSha256: String = "",
    val patchSize: Long = 0L,
    val fromVersionCode: Int = 0,
    val fromVersion: String = "",
) {
    fun toData(): Data = Data.Builder()
        .putString("version", version)
        .putString("notes", notes)
        .putString("apkUrl", apkUrl)
        .putString("apkSha256", apkSha256)
        .putLong("apkSize", apkSize)
        .putString("patchUrl", patchUrl)
        .putString("patchSha256", patchSha256)
        .putLong("patchSize", patchSize)
        .putInt("fromVersionCode", fromVersionCode)
        .putString("fromVersion", fromVersion)
        .build()

    companion object {
        fun fromData(data: Data): UpdateInfo? {
            val version = data.getString("version")?.takeIf { it.isNotBlank() } ?: return null
            val apkUrl = data.getString("apkUrl")?.takeIf { it.isNotBlank() } ?: return null
            return UpdateInfo(
                version = version,
                notes = data.getString("notes").orEmpty(),
                apkUrl = apkUrl,
                apkSha256 = data.getString("apkSha256").orEmpty(),
                apkSize = data.getLong("apkSize", 0L),
                patchUrl = data.getString("patchUrl")?.takeIf { it.isNotBlank() },
                patchSha256 = data.getString("patchSha256").orEmpty(),
                patchSize = data.getLong("patchSize", 0L),
                fromVersionCode = data.getInt("fromVersionCode", 0),
                fromVersion = data.getString("fromVersion").orEmpty(),
            )
        }
    }
}
