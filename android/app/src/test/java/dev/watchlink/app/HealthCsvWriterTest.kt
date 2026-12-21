package dev.watchlink.app

import org.junit.Assert.assertTrue
import org.junit.Test

class HealthCsvWriterTest {
    @Test
    fun writesQuotedCsvAndNeutralizesSpreadsheetFormulas() {
        val csv = HealthCsvWriter.write(
            listOf(HealthCsvRow("steps", "2026-12-01T00:00:00Z", "2026-12-01T01:00:00Z", "123", "count", "=external.app")),
        )

        assertTrue(csv.startsWith("\"record_type\",\"start_time\""))
        assertTrue(csv.contains("\"'=external.app\""))
        assertTrue(csv.contains("\"123\",\"count\""))
    }
}
