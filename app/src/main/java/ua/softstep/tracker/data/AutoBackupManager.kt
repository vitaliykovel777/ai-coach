package ua.softstep.tracker.data

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import ua.softstep.tracker.ui.I18n
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

object AutoBackupManager {
    private const val PREFS_NAME = "softstep_autobackup_prefs"
    private const val KEY_ENABLED = "autobackup_enabled"
    private const val KEY_TREE_URI = "autobackup_tree_uri"
    private const val KEY_FOLDER_LABEL = "autobackup_folder_label"
    private const val KEY_LAST_TIME = "autobackup_last_time"
    private const val KEY_LAST_EPOCH = "autobackup_last_epoch"
    private const val KEY_LAST_ERROR = "autobackup_last_error"
    private const val BACKUP_FILENAME = "softstep-auto-backup.json"
    private const val MIN_AUTO_INTERVAL_MS = 60_000L

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun getTreeUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            ?.trim()
        return if (raw.isNullOrEmpty()) null else try {
            Uri.parse(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun hasFolder(context: Context): Boolean = getTreeUri(context) != null

    fun getFolderLabel(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FOLDER_LABEL, "")?.trim().orEmpty()

    fun getLastBackupTime(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_TIME, "")?.trim().orEmpty()

    fun getLastError(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_ERROR, "")?.trim().orEmpty()

    fun setBackupFolder(context: Context, treeUri: Uri) {
        val label = extractReadableFolderName(treeUri)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_FOLDER_LABEL, label)
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_LAST_ERROR, "")
            .apply()
    }

    fun clearFolder(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_FOLDER_LABEL)
            .putBoolean(KEY_ENABLED, false)
            .putString(KEY_LAST_ERROR, "")
            .apply()
    }

    /**
     * Triggered automatically on state save (throttled so frequent clicks don't spam storage).
     */
    fun triggerAutoBackupAsync(context: Context, jsonContent: String) {
        val appCtx = context.applicationContext
        if (!isEnabled(appCtx)) return
        val treeUri = getTreeUri(appCtx) ?: return
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_EPOCH, 0L)
        if (now - last < MIN_AUTO_INTERVAL_MS) return

        executor.execute {
            writeBackupToTree(appCtx, treeUri, jsonContent)
        }
    }

    /**
     * Immediate manual backup triggered from Settings.
     */
    fun backupNow(
        context: Context,
        jsonContent: String,
        callback: (success: Boolean, message: String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val treeUri = getTreeUri(appCtx)
        if (treeUri == null) {
            mainHandler.post {
                callback(
                    false,
                    I18n.tr(
                        "Спочатку оберіть папку для автобекапу",
                        "Choose a backup folder first",
                        "Najpierw wybierz folder kopii",
                        "Bitte zuerst einen Backup-Ordner wählen",
                        "Elige primero una carpeta de respaldo",
                        "Escolha primeiro uma pasta de backup"
                    )
                )
            }
            return
        }
        executor.execute {
            val err = writeBackupToTree(appCtx, treeUri, jsonContent)
            mainHandler.post {
                if (err == null) {
                    val folder = getFolderLabel(appCtx)
                    callback(
                        true,
                        I18n.tr(
                            "Бекап збережено у «$folder/$BACKUP_FILENAME» ✓",
                            "Backup saved to “$folder/$BACKUP_FILENAME” ✓",
                            "Kopia zapisana w „$folder/$BACKUP_FILENAME” ✓",
                            "Backup gespeichert in „$folder/$BACKUP_FILENAME“ ✓",
                            "Copia guardada en «$folder/$BACKUP_FILENAME» ✓",
                            "Backup salvo em «$folder/$BACKUP_FILENAME» ✓"
                        )
                    )
                } else {
                    callback(false, err)
                }
            }
        }
    }

    private fun writeBackupToTree(context: Context, treeUri: Uri, jsonContent: String): String? {
        return try {
            val cr = context.contentResolver
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)

            var targetDocUri: Uri? = null
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idIdx >= 0 && nameIdx >= 0) {
                        val name = cursor.getString(nameIdx)
                        if (BACKUP_FILENAME.equals(name, ignoreCase = true)) {
                            val docId = cursor.getString(idIdx)
                            targetDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            break
                        }
                    }
                }
            }

            if (targetDocUri == null) {
                targetDocUri = DocumentsContract.createDocument(
                    cr,
                    parentDocUri,
                    "application/json",
                    BACKUP_FILENAME
                )
            }

            val finalUri = targetDocUri
                ?: return "Не вдалося створити файл бекапу в обраній папці"

            cr.openOutputStream(finalUri, "wt")?.use { out ->
                out.write(jsonContent.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return "Не вдалося відкрити файл бекапу для запису"

            val stamp = LocalDateTime.now().format(timeFmt)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_TIME, stamp)
                .putLong(KEY_LAST_EPOCH, System.currentTimeMillis())
                .putString(KEY_LAST_ERROR, "")
                .apply()
            null
        } catch (e: SecurityException) {
            val msg = "Втрачено дозвіл до папки — оберіть папку ще раз"
            saveError(context, msg)
            msg
        } catch (e: Exception) {
            val msg = "Помилка автобекапу: ${e.message ?: "невідома"}"
            saveError(context, msg)
            msg
        }
    }

    private fun saveError(context: Context, err: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ERROR, err)
            .apply()
    }

    private fun extractReadableFolderName(treeUri: Uri): String {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val cleaned = docId.substringAfter(':', docId).trim('/')
            cleaned.ifEmpty { "Обрана папка" }
        } catch (_: Exception) {
            "Обрана папка"
        }
    }
}
