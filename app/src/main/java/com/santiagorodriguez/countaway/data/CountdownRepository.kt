package com.santiagorodriguez.countaway.data

import android.content.Context
import android.util.AtomicFile
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import java.security.MessageDigest
import java.io.File
import java.io.FileNotFoundException

sealed interface CountdownLoadResult {
    data class Success(val events: List<CountdownEvent>, val tags: List<EventTag> = emptyList()) : CountdownLoadResult {
        val document: CountdownDocument get() = CountdownDocument(events, tags)
    }
    data class Failure(val problem: CountdownDataProblem) : CountdownLoadResult
}

enum class CountdownMutationResult {
    APPLIED,
    CONFLICT,
}

class ImportConflictException : Exception()

data class ImportBaseline(val count: Int?, val revision: String)

class CountdownRepository(context: Context) {
    private val baseFile = File(context.filesDir, FILE_NAME)
    private val atomicFile = AtomicFile(baseFile)

    fun loadResult(): CountdownLoadResult = synchronized(FILE_LOCK) {
        loadResultLocked()
    }

    fun exportPayload(): String = synchronized(FILE_LOCK) {
        CountdownStorageCodec.encode(loadDocumentLocked())
    }

    fun previewImport(payload: String): Int = CountdownStorageCodec.decodeForImport(payload).size

    fun importBaseline(): ImportBaseline = synchronized(FILE_LOCK) {
        val count = (loadResultLocked() as? CountdownLoadResult.Success)?.events?.size
        ImportBaseline(count, storageRevisionLocked())
    }

    /** Fingerprint even a damaged file so an approved recovery cannot overwrite newer data. */
    private fun storageRevisionLocked(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            atomicFile.openRead().use { input ->
                val buffer = ByteArray(16384)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
        } catch (missing: FileNotFoundException) {
            if (storageArtifactsExist()) throw missing
            return "absent"
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun importPayload(payload: String, expectedRevision: String? = null): Int = synchronized(FILE_LOCK) {
        val document = CountdownStorageCodec.decodeDocument(payload, enforceImportLimits = true)
        if (expectedRevision != null && expectedRevision != storageRevisionLocked()) throw ImportConflictException()
        saveLocked(document)
        document.events.size
    }

    /** Whole-list writer for fixtures. Recovery of damaged data uses importPayload in the app. */
    fun save(events: List<CountdownEvent>) = synchronized(FILE_LOCK) {
        val current = loadResultLocked() as? CountdownLoadResult.Success
        saveLocked(CountdownDocument(events, current?.tags.orEmpty()))
    }

    fun replaceCatalog(
        expected: CountdownDocument,
        replacement: List<EventTag>,
    ): CountdownMutationResult = synchronized(FILE_LOCK) {
        val current = loadDocumentLocked()
        if (current != expected) return@synchronized CountdownMutationResult.CONFLICT
        saveLocked(current.withCatalog(replacement))
        CountdownMutationResult.APPLIED
    }

    fun saveEvent(
        expectedEvent: CountdownEvent?,
        replacement: CountdownEvent,
    ): CountdownMutationResult = saveEventRevision(expectedEvent?.let(EventRevision::of), replacement)

    fun saveEventRevision(
        expectedRevision: String?,
        replacement: CountdownEvent,
    ): CountdownMutationResult = synchronized(FILE_LOCK) {
        val document = loadDocumentLocked()
        val events = document.events.toMutableList()
        if (replacement.tagIds.any { id -> document.tags.none { it.id == id } }) {
            return@synchronized CountdownMutationResult.CONFLICT
        }
        val currentIndex = events.indexOfFirst { it.id == replacement.id }

        if (expectedRevision == null) {
            if (currentIndex >= 0) return@synchronized CountdownMutationResult.CONFLICT
            events.add(replacement)
        } else {
            if (currentIndex < 0 || EventRevision.of(events[currentIndex]) != expectedRevision) {
                return@synchronized CountdownMutationResult.CONFLICT
            }
            events[currentIndex] = replacement
        }

        saveLocked(document.copy(events = events))
        CountdownMutationResult.APPLIED
    }

    fun deleteEvent(expectedEvent: CountdownEvent): CountdownMutationResult =
        deleteEventRevision(expectedEvent.id, EventRevision.of(expectedEvent))

    fun deleteEventRevision(id: String, expectedRevision: String): CountdownMutationResult = synchronized(FILE_LOCK) {
        val document = loadDocumentLocked()
        val events = document.events.toMutableList()
        val currentIndex = events.indexOfFirst { it.id == id }
        if (currentIndex < 0 || EventRevision.of(events[currentIndex]) != expectedRevision) {
            return@synchronized CountdownMutationResult.CONFLICT
        }

        events.removeAt(currentIndex)
        saveLocked(document.copy(events = events))
        CountdownMutationResult.APPLIED
    }

    private fun loadResultLocked(): CountdownLoadResult = try {
        val payload = atomicFile.openRead().use(CountdownStorageCodec::readUtf8Payload)
        val document = CountdownStorageCodec.decodeDocument(payload)
        CountdownLoadResult.Success(document.events, document.tags)
    } catch (_: FileNotFoundException) {
        if (storageArtifactsExist()) {
            CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT)
        } else {
            CountdownLoadResult.Success(emptyList())
        }
    } catch (error: CountdownDataException) {
        CountdownLoadResult.Failure(error.problem)
    } catch (_: Exception) {
        CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT)
    }

    private fun loadDocumentLocked(): CountdownDocument = when (val result = loadResultLocked()) {
        is CountdownLoadResult.Success -> result.document
        is CountdownLoadResult.Failure -> throw CountdownDataException(result.problem)
    }

    private fun saveLocked(document: CountdownDocument) {
        val payload = CountdownStorageCodec.encode(document).toByteArray(Charsets.UTF_8)
        val stream = atomicFile.startWrite()
        try {
            stream.write(payload)
            stream.flush()
            atomicFile.finishWrite(stream)
        } catch (error: Exception) {
            atomicFile.failWrite(stream)
            throw error
        }
    }

    private fun storageArtifactsExist(): Boolean =
        baseFile.exists() ||
            File(baseFile.path + LEGACY_BACKUP_SUFFIX).exists() ||
            File(baseFile.path + NEW_FILE_SUFFIX).exists()

    private companion object {
        val FILE_LOCK = Any()
        const val FILE_NAME = "countaways.json"
        const val LEGACY_BACKUP_SUFFIX = ".bak"
        const val NEW_FILE_SUFFIX = ".new"
    }
}
