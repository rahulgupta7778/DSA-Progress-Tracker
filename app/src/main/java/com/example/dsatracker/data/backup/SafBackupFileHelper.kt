package com.example.dsatracker.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Storage Access Framework (SAF) file reader/writer requiring zero broad storage permissions.
 * Verifies every written backup by re-reading byte count after closing the output stream.
 * Never logs backup file contents or user personal data.
 */
object SafBackupFileHelper {

    private const val MAX_BACKUP_FILE_BYTES = 10 * 1024 * 1024 // 10 MB safety limit

    suspend fun writeAndVerifyBackup(
        context: Context,
        uri: Uri,
        jsonContent: String,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Result<Long> = withContext(ioDispatcher) {
        try {
            val expectedBytes = jsonContent.toByteArray(Charsets.UTF_8)
            val contentResolver = context.applicationContext.contentResolver

            val outputStream = contentResolver.openOutputStream(uri, "wt")
                ?: return@withContext Result.failure(
                    IllegalStateException("Unable to open the selected file destination for writing."),
                )

            outputStream.use { stream ->
                stream.write(expectedBytes)
                stream.flush()
            }

            // Verify written file by re-opening and checking exact persisted byte length.
            val verifyStream = contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(
                    IllegalStateException("Backup file was created, but could not be verified."),
                )
            val verifiedByteCount = verifyStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                }
                total
            }

            if (verifiedByteCount != expectedBytes.size.toLong() || verifiedByteCount <= 0L) {
                return@withContext Result.failure(
                    IllegalStateException("Backup file write verification failed. Please try saving to another location."),
                )
            }

            Result.success(verifiedByteCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(
                IllegalStateException(
                    throwable.message?.takeIf { it.isNotBlank() }
                        ?: "Failed to write the backup file.",
                    throwable,
                ),
            )
        }
    }

    suspend fun readBackupText(
        context: Context,
        uri: Uri,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Result<String> = withContext(ioDispatcher) {
        try {
            val contentResolver = context.applicationContext.contentResolver
            val inputStream = contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(
                    IllegalStateException("Unable to open the selected backup file."),
                )

            val bytes = inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BACKUP_FILE_BYTES) {
                        return@withContext Result.failure(
                            IllegalStateException("The selected file exceeds the 10 MB maximum backup size."),
                        )
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }

            Result.success(bytes.toString(Charsets.UTF_8))
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(
                IllegalStateException(
                    throwable.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to read the selected backup file.",
                    throwable,
                ),
            )
        }
    }
}
