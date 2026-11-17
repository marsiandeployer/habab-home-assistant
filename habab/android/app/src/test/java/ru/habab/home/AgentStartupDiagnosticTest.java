package ru.habab.home;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class AgentStartupDiagnosticTest {
    @Test public void diagnosticRemovesConfiguredSecretsAndCommonCredentialFormats() {
        String secret = "fixture-owner-secret-12345";
        String text = "ERROR SQLiteError Bearer fixture.access.token " + secret + " sk-fixture-not-a-real-key-12345";
        String safe = AgentStartupDiagnostic.redact(text, List.of(secret));
        assertTrue(safe.contains("SQLiteError"));
        assertFalse(safe.contains(secret));
        assertFalse(safe.contains("fixture.access.token"));
        assertFalse(safe.contains("sk-fixture"));
    }
}
