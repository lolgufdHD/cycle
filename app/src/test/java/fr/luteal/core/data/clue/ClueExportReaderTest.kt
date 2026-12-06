package fr.luteal.core.data.clue

import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

class ClueExportReaderTest {

    private val measurements = """
        [{"type":"period","id":"a","date":"2026-11-11","value":{"option":"light"}},
         {"type":"pain","id":"b","date":"2026-11-11","value":[{"option":"period_cramps"}]},
         {"type":"period","id":"c","date":"not-a-date","value":{"option":"heavy"}}]
    """.trimIndent()
    private val birthControl = """{"birthControls":[{"type":"combined_pill","schedule":"21d_7d","scheduleStartDate":"2025-12-17","updatedAt":"2026-01-06T21:02:05Z"}]}"""
    private val notifications = """{"Notifications":[{"Type":"reminder_birth_control","Enabled":true,"Reminder":{"TimeOfDay":"21:30"}}]}"""
    private val user = """{"email":"someone@example.org"}"""

    private fun zip(password: String? = null, method: EncryptionMethod = EncryptionMethod.AES): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, password?.toCharArray()).use { zip ->
            listOf(
                "export/measurements.json" to measurements,
                "export/birth-control.json" to birthControl,
                "export/notifications.json" to notifications,
                "export/user.json" to user
            ).forEach { (name, text) ->
                val params = ZipParameters().apply {
                    fileNameInZip = name
                    if (password != null) {
                        isEncryptFiles = true
                        encryptionMethod = method
                        if (method == EncryptionMethod.AES) aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                zip.putNextEntry(params)
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray, password: String? = null) =
        ClueExportReader.read(ByteArrayInputStream(bytes), password?.toCharArray())

    private fun assertFull(export: ClueExport) {
        assertEquals(2, export.measurements.size)
        assertEquals(listOf("period_cramps"), export.measurements[1].options)
        assertEquals("21d_7d", export.birthControl?.schedule)
        assertEquals(LocalDate.of(2025, 12, 17), export.birthControl?.startDate)
        assertEquals("21:30", export.pillReminderTime)
    }

    @Test
    fun `reads a plain zip`() = assertFull(read(zip()))

    @Test
    fun `reads an AES encrypted zip with its password`() = assertFull(read(zip("secret"), "secret"))

    @Test
    fun `reads a ZipCrypto encrypted zip with its password`() =
        assertFull(read(zip("secret", EncryptionMethod.ZIP_STANDARD), "secret"))

    @Test
    fun `asks for a password when the zip is encrypted`() {
        expect(ClueImportError.PasswordRequired) { read(zip("secret")) }
        expect(ClueImportError.PasswordRequired) { read(zip("secret", EncryptionMethod.ZIP_STANDARD)) }
    }

    @Test
    fun `reports a wrong password`() {
        expect(ClueImportError.WrongPassword) { read(zip("secret"), "nope") }
        expect(ClueImportError.WrongPassword) { read(zip("secret", EncryptionMethod.ZIP_STANDARD), "nope") }
    }

    @Test
    fun `reads measurements json on its own`() {
        val export = read(measurements.toByteArray())
        assertEquals(2, export.measurements.size)
        assertEquals(null, export.birthControl)
    }

    @Test
    fun `rejects files that are not a Clue export`() {
        expect(ClueImportError.NotAClueExport) { read("""{"schema_version":1}""".toByteArray()) }
        expect(ClueImportError.NotAClueExport) { read("hello".toByteArray()) }
    }

    private fun expect(error: ClueImportError, block: () -> Unit) {
        try {
            block()
            fail("expected $error")
        } catch (e: ClueImportError) {
            assertEquals(error, e)
        }
    }
}
