package app.jections.data.backup

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.ZoneId

enum class BackupProblem { EMPTY, TOO_LARGE, NOT_JSON, WRONG_FORMAT, NEWER_VERSION, INVALID_CONTENT }

class BackupException(val problem: BackupProblem, message: String? = null) : Exception(message ?: problem.name)

/** Pure encode/decode/validation of backup files; no Android or database access. */
object BackupCodec {
    const val FORMAT = "jections-backup"

    /** Written by builds made before the rename; still restored. */
    private const val PREVIOUS_FORMAT = "tidemark-backup"
    const val SCHEMA_VERSION = 1
    const val MAX_BYTES = 25L * 1024 * 1024

    val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    /** Decodes and validates. Throws [BackupException] describing the first problem found. */
    fun decode(bytes: ByteArray): BackupFile {
        if (bytes.isEmpty() || bytes.all { it.toInt().toChar().isWhitespace() }) throw BackupException(BackupProblem.EMPTY)
        if (bytes.size > MAX_BYTES) throw BackupException(BackupProblem.TOO_LARGE)
        val text = bytes.decodeToString()
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: SerializationException) {
            throw BackupException(BackupProblem.NOT_JSON, e.message)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupProblem.NOT_JSON, e.message)
        }
        val format = runCatching { root["format"]?.jsonPrimitive?.content }.getOrNull()
        if (format != FORMAT && format != PREVIOUS_FORMAT) throw BackupException(BackupProblem.WRONG_FORMAT)
        val version = runCatching { root["schemaVersion"]?.jsonPrimitive?.intOrNull }.getOrNull()
            ?: throw BackupException(BackupProblem.WRONG_FORMAT)
        if (version < 1) throw BackupException(BackupProblem.WRONG_FORMAT)
        if (version > SCHEMA_VERSION) throw BackupException(BackupProblem.NEWER_VERSION)
        val file = try {
            json.decodeFromJsonElement(BackupFile.serializer(), root)
        } catch (e: SerializationException) {
            throw BackupException(BackupProblem.INVALID_CONTENT, e.message)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupProblem.INVALID_CONTENT, e.message)
        }
        return file
    }

    /** Row-level checks; invalid rows are skipped by the importer and counted as failed. */
    fun isValid(s: BShot): Boolean =
        s.dosageStrengthMg.isFinite() && s.dosageStrengthMg > 0 && s.dosageStrengthMg <= 1000 &&
            s.notes.length <= 300 && (s.painLevel == null || s.painLevel in 0..10) &&
            s.medicationName.isNotBlank() && runCatching { ZoneId.of(s.zoneId) }.isSuccess

    fun isValid(d: BDay): Boolean = runCatching { LocalDate.parse(d.date) }.isSuccess &&
        (d.weightKg == null || (d.weightKg.isFinite() && d.weightKg > 0.0)) &&
        listOfNotNull(d.caloriesKcal, d.proteinG, d.carbsG, d.fatG, d.fiberG, d.waterMl)
            .all { it.isFinite() && it >= 0 } &&
        d.sideEffects.all { it.severity in 1..10 && it.name.isNotBlank() }

}
