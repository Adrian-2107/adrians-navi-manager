package de.meinpanel.aainstaller

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.AtomicFile
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Debug developer tool controlled by ADB shell (DUMP permission).
 * Status is read by the PC through run-as, never an exported status provider.
 * Installer intent sequence follows UnknownAuto/GitMag (MIT); see third_party.
 */
class InstallActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var message: TextView
    private val metaFile get() = File(filesDir, "prepared.json")
    private val statusFile get() = File(filesDir, "status.json")
    private var nonce = ""
    private var operation = ""
    private var requestId = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        message = TextView(this).apply {
            textSize = 18f
            setPadding(32, 48, 32, 32)
            text = "AA Install Helper"
        }
        setContentView(message)
        nonce = intent.getStringExtra("nonce") ?: ""
        operation = intent.getStringExtra("operation") ?: ""
        requestId = intent.getStringExtra("requestId") ?: ""
        worker.execute {
            try {
                require(Build.VERSION.SDK_INT >= 35) { "Requires Android SDK 35 or newer." }
                require(nonce.matches(Regex("[a-f0-9-]{36}"))) { "Invalid session nonce." }
                when (operation) {
                    "init" -> {
                        cleanupFiles()
                        val directory = requireNotNull(getExternalFilesDir(null))
                        require(directory.isDirectory || directory.mkdirs())
                        report("INITIALIZED", JSONObject().put("incomingDirectory", directory.absolutePath))
                    }
                    "prepare" -> prepare()
                    "inspect" -> inspect()
                    "cleanup" -> {
                        if (metaFile.exists()) checkedMeta()
                        cleanupFiles()
                        report("CLEANED")
                    }
                    "alternate" -> alternate()
                    else -> error("Unknown operation.")
                }
            } catch (exception: Exception) {
                report("ERROR", JSONObject().put("error", exception.javaClass.simpleName + ": " + exception.message))
            }
        }
    }

    private fun archive(file: File): PackageInfo =
        packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: error("APK cannot be parsed.")

    private fun installed(name: String): PackageInfo? = try {
        packageManager.getPackageInfo(name, PackageManager.GET_SIGNING_CERTIFICATES)
    } catch (_: PackageManager.NameNotFoundException) { null }

    private fun signatures(info: PackageInfo): Set<String> {
        val signatures = requireNotNull(info.signingInfo).apkContentsSigners
        require(signatures.isNotEmpty()) { "Missing APK signing certificate." }
        return signatures.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    private fun sha(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return hex(digest.digest())
    }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun checkedInstaller(flattened: String): ComponentName {
        val component = ComponentName.unflattenFromString(flattened) ?: error("Invalid installer component.")
        val info = packageManager.getActivityInfo(component, 0)
        require(info.enabled && info.exported && info.applicationInfo.enabled) { "Installer disabled or not exported." }
        require(info.applicationInfo.flags and
            (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
            "Refusing a non-system installer."
        }
        val request = Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(APK_URI, APK_MIME)
        val matches = packageManager.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY)
        require(matches.any { ComponentName(it.activityInfo.packageName, it.activityInfo.name) == component }) {
            "Component is not an APK installation handler."
        }
        return component
    }

    private fun prepare() {
        val expected = intent.getStringExtra("expectedPackage") ?: error("Missing expectedPackage.")
        require(expected.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) { "Invalid package name." }
        require(expected != packageName) { "The helper cannot replace itself." }
        val pending = File(requireNotNull(getExternalFilesDir(null)), "pending.apk")
        require(pending.isFile && pending.length() > 0) { "pending.apk missing or empty." }
        val temporary = File(cacheDir, "install.tmp")
        val apk = File(cacheDir, "install.apk")
        try {
            pending.inputStream().buffered().use { source ->
                temporary.outputStream().buffered().use { destination -> source.copyTo(destination, 64 * 1024) }
            }
            val checksum = sha(temporary)
            require(checksum == intent.getStringExtra("expectedSha256")) { "Transferred APK checksum differs." }
            val info = archive(temporary)
            require(info.packageName == expected) { "APK package differs from ExpectedPackage." }
            require(info.longVersionCode == intent.getLongExtra("expectedVersion", -1)) { "APK version differs." }
            val before = installed(expected)
            if (before != null) {
                require(info.longVersionCode >= before.longVersionCode) { "Version downgrade rejected; no app was deleted." }
                require(signatures(info) == signatures(before)) { "Signing certificate conflict; no app was deleted." }
            }
            val installer = checkedInstaller(intent.getStringExtra("installer") ?: error("Missing installer."))
            require(!apk.exists() || apk.delete())
            require(temporary.renameTo(apk)) { "Cannot publish private APK." }
            val meta = JSONObject().put("nonce", nonce).put("packageName", expected)
                .put("versionCode", info.longVersionCode).put("versionName", info.versionName)
                .put("sha256", checksum).put("signatures", signatures(info).sorted().joinToString(","))
                .put("installer", installer.flattenToString())
                .put("beforeUpdateTime", before?.lastUpdateTime ?: -1L)
                .put("alternateAttempted", false)
            atomicWrite(metaFile, meta)
            // ADB cannot grant the provider owner's permission: grant it here, explicitly.
            grantUriPermission(installer.packageName, APK_URI, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            report("READY", JSONObject(meta.toString()).put("incomingDirectory", pending.parent))
        } finally {
            temporary.delete()
            pending.delete()
        }
    }

    private fun checkedMeta(): JSONObject {
        val meta = JSONObject(metaFile.readText())
        require(meta.getString("nonce") == nonce) { "Stale or foreign installation session." }
        return meta
    }

    private fun inspect() {
        val meta = checkedMeta()
        val info = installed(meta.getString("packageName"))
        val details = JSONObject(meta.toString())
        if (info == null) {
            report(if (meta.optBoolean("alternateCancelled")) "CANCELLED" else "WAITING", details)
            return
        }
        val source = packageManager.getInstallSourceInfo(info.packageName)
        details.put("installedVersionCode", info.longVersionCode)
            .put("installedVersionName", info.versionName)
            .put("lastUpdateTime", info.lastUpdateTime)
            .put("installingPackageName", source.installingPackageName ?: JSONObject.NULL)
            .put("initiatingPackageName", source.initiatingPackageName ?: JSONObject.NULL)
            .put("originatingPackageName", source.originatingPackageName ?: JSONObject.NULL)
            .put("initiatorIsSystem", source.initiatingPackageName?.let {
                try {
                    val app = packageManager.getApplicationInfo(it, 0)
                    app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                } catch (_: PackageManager.NameNotFoundException) { false }
            } ?: false)
        val changed = info.lastUpdateTime != meta.getLong("beforeUpdateTime")
        val correct = info.longVersionCode == meta.getLong("versionCode") &&
            signatures(info).sorted().joinToString(",") == meta.getString("signatures")
        report(when {
            meta.optBoolean("alternateCancelled") -> "CANCELLED"
            changed && correct -> "INSTALLED"
            changed -> "CONFLICT"
            else -> "WAITING"
        }, details)
    }

    private fun alternate() {
        val meta = checkedMeta()
        require(!meta.optBoolean("alternateAttempted")) { "The one alternate attempt was already used." }
        val apk = File(cacheDir, "install.apk")
        require(sha(apk) == meta.getString("sha256")) { "Prepared APK changed." }
        val component = checkedInstaller(meta.getString("installer"))
        if (!packageManager.canRequestPackageInstalls()) {
            report("NEEDS_PERMISSION", JSONObject().put("message",
                "Allow AA Install Helper to install unknown apps, then return to the PC."), finish = false)
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + packageName)))
                    finish()
                } catch (exception: Exception) {
                    report("ERROR", JSONObject().put("error", exception.toString()))
                }
            }
            return
        }
        // Store the baseline again: an alternative must complete a NEW installation/update.
        meta.put("beforeUpdateTime", installed(meta.getString("packageName"))?.lastUpdateTime ?: -1L)
            .put("alternateAttempted", true)
        atomicWrite(metaFile, meta)
        grantUriPermission(component.packageName, APK_URI, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val request = Intent(Intent.ACTION_INSTALL_PACKAGE).setComponent(component).setDataAndType(APK_URI, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
            .putExtra("android.intent.extra.INSTALLER_PACKAGE_NAME", "com.android.vending")
            .putExtra("android.content.pm.extra.VERIFICATION_INSTALLER_PACKAGE", "com.android.vending")
            .putExtra("android.intent.extra.INSTALL_REASON", 1)
            .putExtra(Intent.EXTRA_REFERRER_NAME, "android-app://com.android.vending")
            .putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://com.android.vending"))
            .putExtra("android.intent.extra.ORIGINATING_URI",
                Uri.parse("https://play.google.com/store/apps/details?id=" + meta.getString("packageName")))
        if (Build.VERSION.SDK_INT >= 34) request.putExtra("android.content.pm.extra.REQUEST_UPDATE_OWNERSHIP", true)
        report("ALTERNATE_STARTED", JSONObject(meta.toString()), finish = false)
        runOnUiThread {
            try { startActivityForResult(request, 71) }
            catch (exception: Exception) {
                report("ERROR", JSONObject().put("error", exception.javaClass.simpleName + ": " + exception.message))
            }
        }
    }

    @Deprecated("Used deliberately for the single installer result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 71) return
        worker.execute {
            try {
                val meta = checkedMeta()
                meta.put("alternateResult", resultCode)
                if (resultCode != RESULT_OK) meta.put("alternateCancelled", true)
                atomicWrite(metaFile, meta)
                inspect()
            } catch (exception: Exception) {
                report("ERROR", JSONObject().put("error", exception.toString()))
            }
        }
    }

    private fun cleanupFiles() {
        revokeUriPermission(APK_URI, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val files = listOfNotNull(File(cacheDir, "install.apk"), File(cacheDir, "install.tmp"),
            getExternalFilesDir(null)?.let { File(it, "pending.apk") }, metaFile)
        files.forEach { require(!it.exists() || it.delete()) { "Could not remove temporary helper file: " + it.name } }
    }

    private fun atomicWrite(file: File, json: JSONObject) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (exception: Exception) {
            atomic.failWrite(stream)
            throw exception
        }
    }

    private fun report(status: String, details: JSONObject = JSONObject(), finish: Boolean = true) {
        details.put("status", status).put("nonce", nonce).put("operation", operation).put("requestId", requestId)
            .put("timestamp", System.currentTimeMillis()).put("sdk", Build.VERSION.SDK_INT)
        atomicWrite(statusFile, details)
        runOnUiThread {
            message.text = "AA Install Helper\n" + status + "\n" + details.optString("error", "")
            if (finish) finish()
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    companion object {
        val APK_URI: Uri = Uri.parse("content://de.meinpanel.aainstaller.apk/install.apk")
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}
