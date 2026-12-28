/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.source

import java.io.*
import org.apache.commons.io.FileUtils
import instafel.patcher.core.utils.Log

object APKSigner {

    private val MIN_SUBSTRING_MASK_LEN = 8

    @JvmStatic
    fun hasAnyExternalKeystoreConfig(): Boolean {
        val extPath = System.getenv("INSTAVION_KEYSTORE_PATH")?.trim().orEmpty()
        val extPass = System.getenv("INSTAVION_KEYSTORE_PASSWORD").orEmpty()
        val extAlias = System.getenv("INSTAVION_KEY_ALIAS")?.trim().orEmpty()
        val extKeyPass = System.getenv("INSTAVION_KEY_PASSWORD").orEmpty()
        return extPath.isNotEmpty() || extPass.isNotEmpty() || extAlias.isNotEmpty() || extKeyPass.isNotEmpty()
    }

    @JvmStatic
    fun hasCompleteExternalKeystoreConfig(): Boolean {
        val extPath = System.getenv("INSTAVION_KEYSTORE_PATH")?.trim().orEmpty()
        val extPass = System.getenv("INSTAVION_KEYSTORE_PASSWORD").orEmpty()
        val extAlias = System.getenv("INSTAVION_KEY_ALIAS")?.trim().orEmpty()
        val extKeyPass = System.getenv("INSTAVION_KEY_PASSWORD").orEmpty()
        return extPath.isNotEmpty() && extPass.isNotEmpty() && extAlias.isNotEmpty() && extKeyPass.isNotEmpty()
    }

    internal fun maskSecrets(line: String, secrets: List<String>): String {
        var safeLine = line
        for (secret in secrets) {
            if (secret.isEmpty()) continue
            if (secret.length >= MIN_SUBSTRING_MASK_LEN) {
                if (safeLine.contains(secret)) {
                    safeLine = safeLine.replace(secret, "***")
                }
            } else {
                // Boundary-aware replacement prevents short secrets from corrupting package names
                // (e.g. "com.instagram.android") or filenames (e.g. "testkey.keystore").
                val pattern = Regex("(?<![A-Za-z0-9._-])" + Regex.escape(secret) + "(?![A-Za-z0-9._-])")
                if (pattern.containsMatchIn(safeLine)) {
                    safeLine = pattern.replace(safeLine, "***")
                }
            }
        }
        return safeLine
    }

    @Throws(IOException::class, InterruptedException::class)
    @JvmStatic
    fun execSigner(params: List<String>, apkSignerJar: File): Int {
        return execCommandWithEnv(
            cmd = mutableListOf("java", "-jar", apkSignerJar.absolutePath).apply { addAll(params) },
            extraEnv = emptyMap(),
            secretsToMask = emptyList(),
            logPrefix = "[SIGNER]"
        )
    }

    @Throws(IOException::class, InterruptedException::class)
    @JvmStatic
    fun execToolWithEnv(
        mainClass: String,
        params: List<String>,
        apkSignerJar: File,
        extraEnv: Map<String, String>,
        secretsToMask: List<String>
    ): Int {
        val cmd = mutableListOf("java", "-cp", apkSignerJar.absolutePath, mainClass).apply {
            addAll(params)
        }
        return execCommandWithEnv(cmd, extraEnv, secretsToMask, "[SIGNER]")
    }

    @Throws(IOException::class, InterruptedException::class)
    @JvmStatic
    fun execBinary(cmd: List<String>, extraEnv: Map<String, String> = emptyMap(), logPrefix: String = "[ZIPALIGN]"): Int {
        return execCommandWithEnv(cmd, extraEnv, emptyList(), logPrefix)
    }

    @Throws(IOException::class, InterruptedException::class)
    @JvmStatic
    fun execBinaryWithEnv(
        cmd: List<String>,
        extraEnv: Map<String, String>,
        secretsToMask: List<String>,
        logPrefix: String = "[SIGNER]"
    ): Int {
        return execCommandWithEnv(cmd, extraEnv, secretsToMask, logPrefix)
    }

    @Throws(IOException::class, InterruptedException::class)
    private fun execCommandWithEnv(
        cmd: List<String>,
        extraEnv: Map<String, String>,
        secretsToMask: List<String>,
        logPrefix: String
    ): Int {
        val builder = ProcessBuilder(cmd)
        if (extraEnv.isNotEmpty()) {
            builder.environment().putAll(extraEnv)
        }
        builder.redirectErrorStream(true)
        val process = builder.start()

        val activeMasks = secretsToMask.filter { it.isNotEmpty() }.distinct()
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val safeLine = maskSecrets(line ?: "", activeMasks)
                Log.info("$logPrefix $safeLine")
            }
        }

        return process.waitFor()
    }

    @Throws(IOException::class)
    @JvmStatic
    fun moveOrDeleteApkSigner(status: Boolean, apkSignerJar: File, keystore: File) {
        if (status) {
            APKSigner::class.java.getResourceAsStream("/signing/uber-apk-signer.zip")?.use { apkSignerJarStream ->
                FileOutputStream(apkSignerJar).use { outputStream ->
                    apkSignerJarStream.copyTo(outputStream)
                }
            } ?: throw IOException("uber-apk-signer.zip not found in core resources")

            val anyExternal = hasAnyExternalKeystoreConfig()
            val completeExternal = hasCompleteExternalKeystoreConfig()
            if (anyExternal && !completeExternal) {
                throw IOException("Incomplete INSTAVION_KEYSTORE_* configuration: all four variables (PATH, PASSWORD, ALIAS, KEY_PASSWORD) are required.")
            }

            if (completeExternal) {
                val extKsPath = System.getenv("INSTAVION_KEYSTORE_PATH")?.trim().orEmpty()
                val extFile = File(extKsPath)
                if (!extFile.isFile || extFile.length() <= 0L) {
                    throw IOException("External keystore file configured by INSTAVION_KEYSTORE_PATH is missing or empty.")
                }
                return
            }

            val requireSecretKs = System.getenv("INSTAVION_REQUIRE_SECRET_KEYSTORE")?.trim().equals("true", ignoreCase = true)
            if (requireSecretKs) {
                throw IOException("INSTAVION_REQUIRE_SECRET_KEYSTORE=true, but INSTAVION_KEYSTORE_* secrets are not configured.")
            }

            val defaultKeystoreStream = APKSigner::class.java.getResourceAsStream("/signing/testkey.keystore")
                ?: throw IOException("testkey.keystore not found in core resources")
            defaultKeystoreStream.use { stream ->
                FileOutputStream(keystore).use { outputStream ->
                    stream.copyTo(outputStream)
                }
            }
        } else {
            FileUtils.deleteQuietly(apkSignerJar)
            FileUtils.deleteQuietly(keystore)
        }
    }
}
