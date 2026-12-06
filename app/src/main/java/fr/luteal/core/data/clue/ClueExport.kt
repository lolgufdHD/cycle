package fr.luteal.core.data.clue

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.inputstream.ZipInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate

/** One day's value from Clue's measurements.json, e.g. type "period", options ["heavy"]. */
data class ClueMeasurement(
    val type: String,
    val date: LocalDate,
    val options: List<String>
)

/** The current entry of Clue's birth-control.json. [schedule] is e.g. "21d_7d". */
data class ClueBirthControl(
    val type: String,
    val schedule: String?,
    val startDate: LocalDate?
)

/** What Luteal reads from a Clue export. Everything else in it is never opened. */
data class ClueExport(
    val measurements: List<ClueMeasurement>,
    val birthControl: ClueBirthControl?,
    /** "HH:mm" of an enabled birth-control reminder, if any. */
    val pillReminderTime: String?
)

sealed class ClueImportError(message: String) : Exception(message) {
    /** The ZIP is encrypted and no password was given. */
    data object PasswordRequired : ClueImportError("password required")
    /** The password did not decrypt the ZIP. */
    data object WrongPassword : ClueImportError("wrong password")
    /** Neither a Clue export ZIP nor its measurements.json. */
    data object NotAClueExport : ClueImportError("not a Clue export")
    /** A file inside is larger than any real export. */
    data object TooLarge : ClueImportError("file too large")
}

/**
 * Reads a Clue data export: the (usually password-protected) ZIP Clue sends,
 * or its measurements.json on its own.
 *
 * Only [WANTED_FILES] are read. The export also holds the account e-mail, IP
 * addresses, advertising and push identifiers; those files are skipped
 * without being decrypted into memory.
 */
object ClueExportReader {

    private const val MEASUREMENTS = "measurements.json"
    private const val BIRTH_CONTROL = "birth-control.json"
    private const val NOTIFICATIONS = "notifications.json"
    private val WANTED_FILES = setOf(MEASUREMENTS, BIRTH_CONTROL, NOTIFICATIONS)

    /** Far above a real export (years of daily data is well under 1 MB). */
    private const val MAX_FILE_BYTES = 32L * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun read(input: InputStream, password: CharArray?): ClueExport {
        val stream = BufferedInputStream(input)
        stream.mark(2)
        val first = stream.read()
        val second = stream.read()
        stream.reset()
        val files = if (first == 'P'.code && second == 'K'.code) {
            readZip(stream, password)
        } else {
            // A bare measurements.json; a JSON object here would be some other file.
            val text = readLimited(stream)
            if (!text.trimStart().startsWith("[")) throw ClueImportError.NotAClueExport
            mapOf(MEASUREMENTS to text)
        }
        return parse(files)
    }

    private fun readZip(stream: InputStream, password: CharArray?): Map<String, String> {
        val effectivePassword = password?.takeIf { it.isNotEmpty() }
        val files = mutableMapOf<String, String>()
        try {
            ZipInputStream(stream, effectivePassword).use { zip ->
                while (true) {
                    val header = zip.nextEntry ?: break
                    if (header.isDirectory) continue
                    val name = header.fileName.substringAfterLast('/')
                    if (name !in WANTED_FILES) continue
                    files[name] = readLimited(zip)
                }
            }
        } catch (e: ClueImportError) {
            throw e
        } catch (e: ZipException) {
            throw if (effectivePassword == null && looksEncrypted(e)) {
                ClueImportError.PasswordRequired
            } else if (effectivePassword != null) {
                // ZipCrypto only notices a wrong password as a checksum or
                // inflate failure, AES as a verifier mismatch.
                ClueImportError.WrongPassword
            } else {
                ClueImportError.NotAClueExport
            }
        } catch (e: IOException) {
            throw if (effectivePassword != null) ClueImportError.WrongPassword else ClueImportError.NotAClueExport
        }
        if (MEASUREMENTS !in files) throw ClueImportError.NotAClueExport
        return files
    }

    private fun looksEncrypted(e: ZipException): Boolean =
        e.type == ZipException.Type.WRONG_PASSWORD ||
            e.message.orEmpty().contains("password", ignoreCase = true) ||
            e.message.orEmpty().contains("encrypt", ignoreCase = true)

    private fun readLimited(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_FILE_BYTES) throw ClueImportError.TooLarge
            out.write(buffer, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    internal fun parse(files: Map<String, String>): ClueExport {
        val measurementsRoot = files[MEASUREMENTS]
            ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() } as? JsonArray
            ?: throw ClueImportError.NotAClueExport

        val measurements = measurementsRoot.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj.string("type") ?: return@mapNotNull null
            val date = obj.string("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: return@mapNotNull null
            ClueMeasurement(type, date, options(obj["value"]))
        }

        val birthControl = files[BIRTH_CONTROL]
            ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() as? JsonObject }
            ?.get("birthControls")
            ?.let { it as? JsonArray }
            ?.mapNotNull { it as? JsonObject }
            // The most recently changed method is the current one.
            ?.maxByOrNull { it.string("updatedAt") ?: it.string("createdAt").orEmpty() }
            ?.let { obj ->
                ClueBirthControl(
                    type = obj.string("type").orEmpty(),
                    schedule = obj.string("schedule"),
                    startDate = obj.string("scheduleStartDate")
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                )
            }

        val pillReminderTime = files[NOTIFICATIONS]
            ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() as? JsonObject }
            ?.get("Notifications")
            ?.let { it as? JsonArray }
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull {
                it.string("Type") == "reminder_birth_control" &&
                    (it["Enabled"] as? JsonPrimitive)?.booleanOrNull == true
            }
            ?.let { (it["Reminder"] as? JsonObject)?.string("TimeOfDay") }
            ?.takeIf { Regex("""\d{2}:\d{2}""").matches(it) }

        return ClueExport(measurements, birthControl, pillReminderTime)
    }

    /** Clue writes a value either as {"option": x} or as [{"option": x}, ...]. */
    private fun options(value: JsonElement?): List<String> = when (value) {
        is JsonObject -> listOfNotNull(value.string("option"))
        is JsonArray -> value.mapNotNull { (it as? JsonObject)?.string("option") }
        else -> emptyList()
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
