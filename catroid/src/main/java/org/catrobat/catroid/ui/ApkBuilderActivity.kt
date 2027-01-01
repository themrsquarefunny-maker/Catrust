/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.io.StorageOperations
import org.catrobat.catroid.io.XstreamSerializer
import org.catrobat.catroid.io.asynctask.saveProjectSerialWithResult
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

/**
 * Creates a lightweight, offline standalone-build package for the current project.
 *
 * The package deliberately contains only `code.xml`, media files actually referenced
 * by looks/sounds, an optional user-chosen icon and build metadata. It does not copy
 * editor/motor UI resources, temporary files, undo data or unrelated project files.
 *
 * Android normally prevents an app process from executing a full Gradle/AAPT/D8 build
 * and signing a standalone runtime APK in its sandbox. This screen therefore reports
 * that limitation explicitly and embeds the exact local, offline Gradle command
 * supported by `standalone_apk_tasks.gradle` (`-PlocalProjectZip=...`) instead of
 * pretending that an APK was built on-device.
 */
class ApkBuilderActivity : BaseActivity() {

    private data class BuildConfig(
        val appName: String,
        val packageName: String,
        val versionName: String,
        val versionCode: Int,
        val orientation: String
    )

    private data class CreatedPackage(
        val file: File,
        val buildCommand: String,
        val localToolchainFound: Boolean,
        val includedProjectFiles: Int
    )

    private lateinit var appNameInput: EditText
    private lateinit var packageNameInput: EditText
    private lateinit var versionNameInput: EditText
    private lateinit var versionCodeInput: EditText
    private lateinit var orientationSpinner: Spinner
    private lateinit var chooseIconButton: Button
    private lateinit var buildButton: Button
    private lateinit var iconNameText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView

    private var selectedIconUri: Uri? = null
    private val executor = Executors.newSingleThreadExecutor()

    private val iconPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        selectedIconUri = uri
        iconNameText.text = uri?.let { queryDisplayName(it) } ?: ""
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apk_builder)
        supportActionBar?.title = getString(R.string.apk_builder_title)

        appNameInput = findViewById(R.id.apk_builder_app_name)
        packageNameInput = findViewById(R.id.apk_builder_package_name)
        versionNameInput = findViewById(R.id.apk_builder_version_name)
        versionCodeInput = findViewById(R.id.apk_builder_version_code)
        orientationSpinner = findViewById(R.id.apk_builder_orientation)
        chooseIconButton = findViewById(R.id.apk_builder_choose_icon)
        buildButton = findViewById(R.id.apk_builder_build)
        iconNameText = findViewById(R.id.apk_builder_icon_name)
        progressBar = findViewById(R.id.apk_builder_progress)
        statusText = findViewById(R.id.apk_builder_status)
        resultText = findViewById(R.id.apk_builder_result)

        val project = ProjectManager.getInstance().currentProject
        if (project == null) {
            finish()
            return
        }

        appNameInput.setText(project.name)
        packageNameInput.setText(defaultPackageName(project.name))
        versionNameInput.setText("1.0")
        versionCodeInput.setText("1")
        orientationSpinner.adapter = ArrayAdapter.createFromResource(
            this,
            R.array.apk_builder_orientations,
            android.R.layout.simple_spinner_dropdown_item
        )

        chooseIconButton.setOnClickListener {
            iconPicker.launch(arrayOf("image/*"))
        }
        buildButton.setOnClickListener { startBuild(project) }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun startBuild(project: Project) {
        val config = readConfig() ?: return
        setBusy(true, getString(R.string.apk_builder_progress_preparing))
        resultText.text = ""

        executor.execute {
            var created: CreatedPackage? = null
            try {
                val saveResult = saveProjectSerialWithResult(project, this)
                if (saveResult == XstreamSerializer.SaveResult.FAILED) {
                    throw IOException("Project could not be saved before packaging.")
                }
                updateStatus(getString(R.string.apk_builder_packaging))
                created = createPackage(project, config)
                val message = if (created.localToolchainFound) {
                    getString(R.string.apk_builder_local_limit)
                } else {
                    getString(R.string.apk_builder_error_no_toolchain)
                }
                val result = buildString {
                    append(getString(R.string.apk_builder_result_path, created.file.absolutePath))
                    append("\n\n")
                    append(getString(R.string.apk_builder_saved, created.file.name))
                    append("\n\n")
                    append(message)
                    append("\n\n")
                    append(getString(R.string.apk_builder_build_command, created.buildCommand))
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        setBusy(false, getString(R.string.apk_builder_progress_done))
                        resultText.text = result
                    }
                }
            } catch (exception: Exception) {
                Log.e(TAG, "Offline APK package creation failed", exception)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        setBusy(false, "")
                        resultText.text = exception.message
                            ?: getString(R.string.apk_builder_progress_preparing)
                    }
                }
            }
        }
    }

    private fun readConfig(): BuildConfig? {
        val appName = appNameInput.text.toString().trim()
        if (appName.isBlank()) {
            appNameInput.error = getString(R.string.apk_builder_error_invalid_name)
            return null
        }
        val packageName = packageNameInput.text.toString().trim()
        if (!PACKAGE_PATTERN.matches(packageName)) {
            packageNameInput.error = getString(R.string.apk_builder_error_invalid_package)
            return null
        }
        val versionName = versionNameInput.text.toString().trim()
        val versionCode = versionCodeInput.text.toString().trim().toIntOrNull()
        if (versionName.isBlank() || versionCode == null || versionCode <= 0) {
            versionNameInput.error = getString(R.string.apk_builder_error_invalid_name)
            versionCodeInput.error = getString(R.string.apk_builder_error_invalid_name)
            return null
        }
        val orientation = orientationSpinner.selectedItem?.toString() ?: "portrait"
        return BuildConfig(appName, packageName, versionName, versionCode, orientation)
    }

    private fun createPackage(project: Project, config: BuildConfig): CreatedPackage {
        val projectDir = project.directory
        val codeFile = File(projectDir, Constants.CODE_XML_FILE_NAME)
        if (!codeFile.isFile) {
            throw IOException("code.xml not found: ${codeFile.absolutePath}")
        }

        val workDir = File(cacheDir, "apk-builder").apply { mkdirs() }
        val innerZip = File(workDir, "project.zip")
        val iconFile = selectedIconUri?.let { decodeIconToPng(it, workDir) }
        var included = 0

        try {
            ZipOutputStream(FileOutputStream(innerZip)).use { zip ->
                zip.setLevel(1)
                val seen = mutableSetOf<String>()
                writeCodeXml(zip, codeFile, config.appName)
                seen.add(Constants.CODE_XML_FILE_NAME)
                included++

                for (scene in project.sceneList) {
                    for (sprite in scene.spriteList) {
                        for (look in sprite.lookList) {
                            val file = File(File(scene.directory, Constants.IMAGE_DIRECTORY_NAME), look.fileName)
                            if (addProjectFile(zip, projectDir, file, seen)) {
                                included++
                            }
                        }
                        for (sound in sprite.soundList) {
                            val file = File(File(scene.directory, Constants.SOUND_DIRECTORY_NAME), sound.fileName)
                            if (addProjectFile(zip, projectDir, file, seen)) {
                                included++
                            }
                        }
                    }
                }

                if (iconFile != null) {
                    addFileEntry(zip, iconFile, ICON_ENTRY_NAME)
                    included++
                } else {
                    val screenshot = listOf(
                        Constants.SCREENSHOT_MANUAL_FILE_NAME,
                        Constants.SCREENSHOT_AUTOMATIC_FILE_NAME
                    ).map { File(projectDir, it) }.firstOrNull { it.isPngFile() }
                    if (screenshot != null && addProjectFile(zip, projectDir, screenshot, seen)) {
                        included++
                    }
                }
            }

            val outputDir = File(
                getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir,
                "CatrustExports"
            ).apply { mkdirs() }
            val outputFile = File(
                outputDir,
                "${sanitizeFileName(config.packageName)}-${sanitizeFileName(config.versionName)}.zip"
            )
            if (outputFile.exists()) {
                outputFile.delete()
            }

            val toolchainFound = hasLocalToolchain()
            val command = buildCommand(config)
            val metadata = JSONObject()
                .put("appName", config.appName)
                .put("packageName", config.packageName)
                .put("versionName", config.versionName)
                .put("versionCode", config.versionCode)
                .put("orientation", config.orientation)
                .put("sourceProject", project.name)
                .put("includedProjectFiles", included)
                .put("containsEditorUiAssets", false)
                .put("containsTemporaryFiles", false)
                .put("buildCommand", command)
                .put("localToolchainFoundInAppSandbox", toolchainFound)

            ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
                zip.setLevel(1)
                addFileEntry(zip, innerZip, "project.zip")
                if (iconFile != null) {
                    addFileEntry(zip, iconFile, ICON_ENTRY_NAME)
                }
                addTextEntry(zip, "standalone-build.json", metadata.toString(2))
                addTextEntry(zip, "README-OFFLINE-BUILD.txt", readme(config, command))
            }
            return CreatedPackage(outputFile, command, toolchainFound, included)
        } finally {
            innerZip.delete()
            iconFile?.delete()
        }
    }

    private fun writeCodeXml(zip: ZipOutputStream, codeFile: File, appName: String) {
        val xml = codeFile.readText(Charsets.UTF_8).replace("\u0000", "")
        val pattern = Regex("(?s)<programName>.*?</programName>")
        if (!pattern.containsMatchIn(xml)) {
            throw IOException("code.xml does not contain a programName element.")
        }
        val updated = pattern.replaceFirst(xml, "<programName>${escapeXml(appName)}</programName>")
        zip.putNextEntry(ZipEntry(Constants.CODE_XML_FILE_NAME))
        zip.write(updated.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun addProjectFile(
        zip: ZipOutputStream,
        projectDir: File,
        file: File,
        seen: MutableSet<String>
    ): Boolean {
        if (!file.isFile) {
            throw IOException("Referenced project resource is missing: ${file.absolutePath}")
        }
        val entryName = projectDir.toPath().relativize(file.toPath()).toString()
            .replace(File.separatorChar, '/')
        if (!seen.add(entryName)) {
            return false
        }
        addFileEntry(zip, file, entryName)
        return true
    }

    private fun addFileEntry(zip: ZipOutputStream, file: File, entryName: String) {
        zip.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { input -> input.copyTo(zip) }
        zip.closeEntry()
    }

    private fun addTextEntry(zip: ZipOutputStream, entryName: String, text: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun decodeIconToPng(uri: Uri, workDir: File): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: throw IOException("Icon could not be opened.")

        var sampleSize = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= MAX_ICON_SIZE) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        } ?: throw IOException("Icon is not a readable image.")

        val scaled = if (max(bitmap.width, bitmap.height) > MAX_ICON_SIZE) {
            val scale = MAX_ICON_SIZE.toFloat() / max(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        return try {
            val output = File(workDir, ICON_ENTRY_NAME)
            FileOutputStream(output).use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("Icon could not be encoded as PNG.")
                }
            }
            output
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            bitmap.recycle()
        }
    }

    private fun hasLocalToolchain(): Boolean {
        val roots = listOfNotNull(getExternalFilesDir(null), filesDir)
            .map { File(it, "apk-builder-toolchain") }
        val required = listOf("aapt2", "d8", "apksigner", "android.jar")
        return roots.any { root -> required.all { name -> File(root, name).isFile } }
    }

    private fun buildCommand(config: BuildConfig): String {
        val suffix = config.packageName.substringAfterLast('.')
        val basePackage = config.packageName.substringBeforeLast('.')
        return "./gradlew --offline :catroid:assembleStandaloneDebug " +
            "-PlocalProjectZip=.apps/$suffix.zip -Psuffix=$suffix " +
            "-PpackageName=$basePackage -PstandaloneVersionCode=${config.versionCode} " +
            "-PstandaloneVersionName=${config.versionName} " +
            "-PstandaloneOrientation=${config.orientation}"
    }

    private fun readme(config: BuildConfig, command: String): String {
        val suffix = config.packageName.substringAfterLast('.')
        return """
            Catrust offline standalone APK build package

            App name: ${config.appName}
            Package: ${config.packageName}
            Version: ${config.versionName} (${config.versionCode})
            Orientation: ${config.orientation}

            Contents:
            - project.zip: lightweight project with code.xml and only referenced images/sounds.
            - icon.png (optional): user-selected launcher icon.
            - standalone-build.json: machine-readable build metadata.

            To build the installable standalone APK locally (no network or GitHub Actions):
            1. Copy project.zip from this package to .apps/$suffix.zip in a Catrust/Catroid checkout.
            2. Run:
               $command
            3. The debug APK is written below catroid/build/outputs/apk/standalone/debug/.

            Android prevents an ordinary app process from reliably running Gradle/AAPT/D8 and
            signing a full standalone runtime APK inside the app sandbox on stock devices.
            That platform limitation is reported in the app instead of simulating a build.
        """.trimIndent()
    }

    private fun defaultPackageName(projectName: String): String {
        val segment = StorageOperations.getSanitizedFileName(projectName)
            .replace(Regex("[^A-Za-z0-9_]"), "_")
            .trim('_')
            .let { if (it.isBlank() || it.first().isDigit()) "project_$it" else it }
        return "${packageName}.standalone.$segment"
    }

    private fun sanitizeFileName(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifBlank { "project" }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun File.isPngFile(): Boolean {
        if (!isFile) {
            return false
        }
        return try {
            FileInputStream(this).use { input ->
                val header = ByteArray(8)
                input.read(header) == header.size && PNG_HEADER.contentEquals(header)
            }
        } catch (_: IOException) {
            false
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                cursor.getString(index)?.let { return it }
            }
        }
        return uri.lastPathSegment ?: uri.toString()
    }

    private fun setBusy(busy: Boolean, message: String) {
        buildButton.isEnabled = !busy
        chooseIconButton.isEnabled = !busy
        progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        statusText.text = message
    }

    private fun updateStatus(message: String) {
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                statusText.text = message
            }
        }
    }

    companion object {
        private val TAG = ApkBuilderActivity::class.java.simpleName
        private val PACKAGE_PATTERN =
            Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        private val PNG_HEADER = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        private const val ICON_ENTRY_NAME = "icon.png"
        private const val MAX_ICON_SIZE = 512
    }
}
