package com.lifedashboard.core.worker

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.lifedashboard.core.security.SecretBox
import com.lifedashboard.data.backup.BackupManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Copia cifrada automática cada semana en la carpeta que elijas (la misma contraseña que
 * pones al activarla sirve para restaurarla en otro móvil). Guarda las 4 últimas.
 */
@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val backupManager: BackupManager,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val cfg = AutoBackupConfig(context)
        val tree = cfg.treeUri ?: return Result.success()
        val password = cfg.password.takeIf { it.isNotEmpty() } ?: run {
            cfg.recordError("Vuelve a activar la copia automática (falta la contraseña)"); return Result.success()
        }
        return try {
            val resolver = context.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val name = "halo-auto-${LocalDate.now()}.halo"
            existing(tree).filter { it.second == name }.forEach { DocumentsContract.deleteDocument(resolver, it.first) }
            val doc = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
                ?: error("No se pudo crear el archivo en la carpeta")
            backupManager.createBackup(doc, password.toCharArray())
            // Mantener solo las 4 más recientes
            existing(tree).sortedByDescending { it.second }.drop(KEEP).forEach {
                try { DocumentsContract.deleteDocument(resolver, it.first) } catch (_: Exception) { }
            }
            cfg.recordSuccess()
            Result.success()
        } catch (e: SecurityException) {
            cfg.recordError("Sin acceso a la carpeta: vuelve a elegirla"); Result.success()
        } catch (e: Exception) {
            cfg.recordError(e.message ?: "Error al guardar la copia")
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    private fun existing(tree: Uri): List<Pair<Uri, String>> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = mutableListOf<Pair<Uri, String>>()
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(1) ?: continue
                if (n.startsWith("halo-auto-") && n.endsWith(".halo")) out += DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) to n
            }
        }
        return out
    }

    companion object {
        private const val KEEP = 4
        private const val NAME = "auto_backup"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("${NAME}_now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}

/** Ajustes de la copia automática (fuera de las copias: la contraseña va cifrada con el móvil). */
class AutoBackupConfig(context: Context) {
    private val prefs = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

    val treeUri: Uri? get() = prefs.getString("tree", null)?.let(Uri::parse)
    val password: String get() = SecretBox.decrypt(prefs.getString("pw", "") ?: "")
    val lastSuccessMillis: Long get() = prefs.getLong("last", 0L)
    val lastError: String? get() = prefs.getString("error", null)
    val enabled: Boolean get() = treeUri != null

    fun enable(tree: Uri, password: String) = prefs.edit().putString("tree", tree.toString()).putString("pw", SecretBox.encrypt(password)).remove("error").apply()
    fun disable() = prefs.edit().clear().apply()
    fun recordSuccess() = prefs.edit().putLong("last", System.currentTimeMillis()).remove("error").apply()
    fun recordError(msg: String) = prefs.edit().putString("error", msg).apply()
}
