package app.jections.data.legacy

import app.jections.data.backup.BackupException
import app.jections.data.backup.BackupProblem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.math.round

/**
 * Reader for day-keyed JSON exports produced by other GLP-1 tracker apps (files with a
 * `.shotsyjson` extension, and anything else sharing that shape).
 *
 * The format is read, never written: Jections's own backup format is the one it exports. Nothing in
 * this file is derived from another app's code or assets — the schema below was established by
 * inspecting a user's own exported data, and every name is mapped onto Jections's existing catalog
 * rather than copied into it.
 *
 * Shape:
 * ```
 * { "exportDate": 1798079665,
 *   "_shotsyExportTimeZone": "America/Chicago",
 *   "schedules": [],
 *   "days": [ { "<unix seconds at local midnight>": { …day… } }, … ] }
 * ```
 *
 * Each day carries measurements twice: a capitalised key holding SI units with an explicit unit
 * string (`"Weight": {"value": 138.86, "unit": "kg"}`), and sometimes a lowercase twin holding the
 * same figure in whatever units the user had on display. Only the SI form is trusted, because the
 * display form states no unit and cannot be interpreted safely — a bare `306.1` could be pounds or
 * kilograms. In the exports seen so far the SI form is present whenever the display form is, so
 * nothing is lost by it.
 */
@Serializable
data class LegacyExport(
    val exportDate: Long? = null,
    @SerialName("_shotsyExportTimeZone") val timeZone: String? = null,
    val schedules: List<JsonElement> = emptyList(),
    /** Each element is a single-entry map of unix-seconds-at-local-midnight to that day. */
    val days: List<Map<String, LegacyDay>> = emptyList(),
)

@Serializable
data class LegacyDay(
    @SerialName("_shotsyLocalDate") val localDate: String? = null,
    val shots: List<LegacyShot> = emptyList(),
    @SerialName("Weight") val weight: LegacyMeasure? = null,
    @SerialName("Calories") val calories: LegacyMeasure? = null,
    @SerialName("Protein") val protein: LegacyMeasure? = null,
    @SerialName("Water") val water: LegacyMeasure? = null,
    /** Name to severity, on the same 1..10 scale Jections uses. Clamped defensively. */
    val sideEffects: Map<String, Double> = emptyMap(),
    val notes: String? = null,
    // Carbs and fibre state no unit; they are read as grams. See docs/LEGACY_IMPORT.md.
    @SerialName("Carbs") val carbs: Double? = null,
    @SerialName("Fiber") val fiber: Double? = null,
    // No unit stated and no field in Jections; counted and reported as not imported.
    @SerialName("Exercise") val exercise: Double? = null,
)

@Serializable
data class LegacyMeasure(
    val date: String? = null,
    val value: Double? = null,
    val unit: String? = null,
)

@Serializable
data class LegacyShot(
    val medicationName: String? = null,
    val dosageStrength: Double? = null,
    val dosageColor: String? = null,
    val injectionSite: String? = null,
    val painLevel: Int? = null,
    val taken: Boolean = true,
    /** Unix seconds. A true instant, not a local time. */
    val timestamp: Long? = null,
    val deliveryMethod: String? = null,
    val notes: String? = null,
)

/** Pure parsing and unit handling for legacy exports; no Android or database access. */
object LegacyCodec {
    const val MAX_BYTES = 25L * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    /**
     * Parses [bytes], raising [BackupException] with the same problem taxonomy the native importer
     * uses so the UI can report both with one set of messages.
     */
    fun decode(bytes: ByteArray): LegacyExport {
        if (bytes.size > MAX_BYTES) throw BackupException(BackupProblem.TOO_LARGE)
        val text = bytes.decodeToString().trim()
        if (text.isEmpty()) throw BackupException(BackupProblem.EMPTY)
        val parsed = try {
            json.decodeFromString(LegacyExport.serializer(), text)
        } catch (e: Exception) {
            // A file that is not JSON at all, versus JSON whose shape does not fit.
            throw if (!text.startsWith("{") && !text.startsWith("[")) {
                BackupException(BackupProblem.NOT_JSON, e.message)
            } else {
                BackupException(BackupProblem.INVALID_CONTENT, e.message)
            }
        }
        // A Jections backup, or any other object, would parse into an empty export: reject it so the
        // user is told to use the right importer rather than seeing "imported 0 of 0".
        if (parsed.days.isEmpty()) throw BackupException(BackupProblem.WRONG_FORMAT)
        return parsed
    }

    /** True if [bytes] look like this format rather than a Jections backup. */
    fun looksLikeLegacy(bytes: ByteArray): Boolean {
        val head = bytes.take(4096).toByteArray().decodeToString()
        return !head.contains("\"format\"") && head.contains("\"days\"")
    }
}

/** Unit conversion for the SI measures. Unknown units are rejected rather than assumed. */
object LegacyUnits {
    private const val J_PER_KCAL = 4184.0
    private const val KG_PER_LB = 0.45359237
    private const val ML_PER_FL_OZ = 29.5735295625

    fun kilograms(m: LegacyMeasure?): Double? {
        val v = m?.value ?: return null
        return when (m.unit?.lowercase()) {
            "kg", "kilogram", "kilograms" -> v
            "g", "gram", "grams" -> v / 1000.0
            "lb", "lbs", "pound", "pounds" -> v * KG_PER_LB
            else -> null
        }
    }

    fun grams(m: LegacyMeasure?): Double? {
        val v = m?.value ?: return null
        return when (m.unit?.lowercase()) {
            "kg", "kilogram", "kilograms" -> v * 1000.0
            "g", "gram", "grams" -> v
            "oz", "ounce", "ounces" -> v * 28.349523125
            else -> null
        }
    }

    fun kilocalories(m: LegacyMeasure?): Double? {
        val v = m?.value ?: return null
        return when (m.unit?.lowercase()) {
            "j", "joule", "joules" -> v / J_PER_KCAL
            "kj", "kilojoule", "kilojoules" -> v * 1000.0 / J_PER_KCAL
            "kcal", "cal", "calorie", "calories" -> v
            else -> null
        }
    }

    fun millilitres(m: LegacyMeasure?): Double? {
        val v = m?.value ?: return null
        return when (m.unit?.lowercase()) {
            "ml", "millilitre", "milliliter" -> v
            "l", "litre", "liter" -> v * 1000.0
            "fl_oz", "floz", "fl oz" -> v * ML_PER_FL_OZ
            else -> null
        }
    }
}

/**
 * Matches names from another app onto Jections's own catalog.
 *
 * Comparison is on a set of normalised tokens, so word order and punctuation do not matter:
 * "Stomach - Upper Left", "upper left stomach" and "Stomach upper left" all match the same site.
 * A small alias table folds the obvious synonyms, which is what makes "Stomach - Upper Mid" reach
 * Jections's "Stomach upper middle".
 */
object LegacyNames {
    private val aliases = mapOf(
        "mid" to "middle",
        "centre" to "middle",
        "center" to "middle",
        "abdomen" to "stomach",
        "abdominal" to "stomach",
        "belly" to "stomach",
        "tummy" to "stomach",
        "leg" to "thigh",
        "quad" to "thigh",
        "l" to "left",
        "lt" to "left",
        "r" to "right",
        "rt" to "right",
        "glute" to "hip",
        "buttock" to "hip",
        "diarrhoea" to "diarrhea",
    )

    /** Lowercase alphanumeric tokens with synonyms folded; empty for a blank name. */
    fun tokens(name: String?): Set<String> =
        name.orEmpty().lowercase()
            .map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .split(' ')
            .filter { it.isNotBlank() }
            .map { aliases[it] ?: it }
            .toSet()

    /** The first candidate whose tokens match [name] exactly, else null. */
    fun <T> match(name: String?, candidates: Iterable<T>, nameOf: (T) -> String): T? {
        val wanted = tokens(name)
        if (wanted.isEmpty()) return null
        return candidates.firstOrNull { tokens(nameOf(it)) == wanted }
    }
}

/** Rounds a dose to 3 decimals, which removes 32-bit float noise such as 1.7000000476837158. */
fun normaliseDose(mg: Double): Double = round(mg * 1000.0) / 1000.0
