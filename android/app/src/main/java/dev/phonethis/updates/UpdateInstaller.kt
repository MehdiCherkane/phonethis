package dev.phonethis.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import dev.phonethis.PhoneThisApp
import java.io.File

internal class UpdateInstaller(private val context: Context) {
    private val pm = context.packageManager
    private val installer = pm.packageInstaller
    private val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val version = requireNotNull(installed.versionName)

    private fun PackageInfo.signer(): ByteArray =
        requireNotNull(signingInfo?.apkContentsSigners?.singleOrNull()).toByteArray()

    fun verify(apk: File, release: Release) {
        val info = requireNotNull(pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES))
        require(release.accepts(
            installed.packageName, installed.longVersionCode, installed.signer(),
            info.packageName, info.longVersionCode, info.versionName, info.signer(),
        ))
    }

    fun install(apk: File, release: Release, automatic: Boolean, beforeCommit: (Int) -> Unit) {
        verify(apk, release)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.bytes)
            if (Build.VERSION.SDK_INT >= 31) {
                setRequireUserAction(if (automatic) PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                    else PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, release.bytes).use { out ->
                    apk.inputStream().use { input -> release.copyVerified(input, out) }
                    session.fsync(out)
                }
                // Android fills in status extras. Keep the mutable callback explicit and private.
                val callback = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResult::class.java).setAction("dev.phonethis.INSTALL.$id"),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                beforeCommit(id)
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (id < 0 || intent.action != "dev.phonethis.INSTALL.$id") return
        val updates = (context.applicationContext as PhoneThisApp).updates
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        @Suppress("DEPRECATION")
        val approval = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        updates.installResult(id, status, approval)
    }
}
