package com.lyne.adas.lab

import org.junit.Assert.*
import org.junit.Test

class ReportingTest {
    @Test fun acceptsPublicProjectKeys() {
        assertTrue(validDsn("https://abc123@errors.example.org:8443/path/12"))
    }

    @Test fun rejectsMissingProjectCredentialsAndInsecureEndpoints() {
        for (value in listOf("", "http://key@example.org/1", "https://example.org/1",
            "https://key:password@example.org/1", "https://key@example.org/",
            "https://key@example.org/1?token=secret", "bad uri")) {
            assertFalse(validDsn(value))
        }
    }
}
