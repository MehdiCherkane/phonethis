package dev.phonethis.updates

import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal const val RELEASES = "https://github.com/MehdiCherkane/phonethis/releases"
internal const val MAX_METADATA = 16 * 1024
private val versionPattern = Regex("""(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})""")

internal data class Release(val version: String, val bytes: Long, val sha256: String) {
    val url get() = "$RELEASES/download/v$version/PhoneThis.apk"

    fun accepts(
        installedPackage: String, installedCode: Long, installedSigner: ByteArray,
        apkPackage: String, apkCode: Long, apkVersion: String?, apkSigner: ByteArray,
    ) = apkPackage == installedPackage && apkCode > installedCode && apkVersion == version &&
        installedSigner.isNotEmpty() && installedSigner.contentEquals(apkSigner)

    companion object {
        private fun number(version: String): Long {
            require(versionPattern.matches(version))
            return version.split('.').fold(0L) { result, part ->
                val value = part.toInt()
                require(value <= 65535)
                result * 65536 + value
            }
        }

        fun newer(json: String, installed: String): Release? {
            require(json.length <= MAX_METADATA)
            val asset = JSONObject(json).getJSONObject("PhoneThis.apk")
            val version = asset.get("version") as String
            val size = asset.get("bytes").toString().toLong()
            val sha = asset.get("sha256") as String
            require(size in 1..512L * 1024 * 1024 && sha.matches(Regex("[a-f0-9]{64}")))
            return if (number(version) > number(installed)) Release(version, size, sha) else null
        }
    }

    // Also hash the bytes written into the installer, even if the cache was verified earlier.
    fun copyVerified(input: InputStream, output: OutputStream, progress: (Int) -> Unit = {}) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= bytes)
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
            progress((total * 100 / bytes).toInt())
        }
        require(total == bytes && digest.digest().joinToString("") { "%02x".format(it) } == sha256)
    }
}
