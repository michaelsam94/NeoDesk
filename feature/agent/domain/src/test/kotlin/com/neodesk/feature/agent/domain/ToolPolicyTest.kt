package com.neodesk.feature.agent.domain

import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.model.PolicyDecision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToolPolicyTest {
    private val policy = EvaluateToolPolicyUseCase()
    private val gate = ExecuteToolGate()
    private val parser = ParseToolCallUseCase()

    @Test
    fun everyToolMapsToTheSpecifiedDecision() {
        val allowed = ToolSpec.all.map { it.name }.toSet()
        assertEquals(PolicyDecision.AUTO_RUN, policy.evaluate("search_knowledge", allowed))
        assertEquals(PolicyDecision.AUTO_RUN, policy.evaluate("check_system_status", allowed))
        assertEquals(PolicyDecision.AUTO_RUN, policy.evaluate("summarize_notes", allowed))
        assertEquals(PolicyDecision.REQUIRE_CONFIRM, policy.evaluate("draft_it_ticket", allowed))
        assertEquals(PolicyDecision.REQUIRE_CONFIRM, policy.evaluate("schedule_follow_up", allowed))
        assertEquals(PolicyDecision.REQUIRE_CONFIRM_AND_BIOMETRIC, policy.evaluate("reset_password_request", allowed))
        assertEquals(PolicyDecision.DENY, policy.evaluate("shell", allowed))
        assertEquals(PolicyDecision.DENY, policy.evaluate("draft_it_ticket", setOf("search_knowledge")))
    }

    @Test
    fun unconfirmedSensitiveToolsNeverExecute() {
        val decision = policy.evaluate("draft_it_ticket", emptySet())
        assertFalse(gate.mayExecute(decision, confirmed = false, biometricVerified = false))
        assertTrue(gate.mayExecute(decision, confirmed = true, biometricVerified = false))
        val critical = policy.evaluate("reset_password_request", emptySet())
        assertFalse(gate.mayExecute(critical, confirmed = true, biometricVerified = false))
        assertTrue(gate.mayExecute(critical, confirmed = true, biometricVerified = true))
        assertFalse(gate.mayExecute(PolicyDecision.DENY, confirmed = true, biometricVerified = true))
    }

    @Test
    fun rejectsUnknownFieldsAndStripsUrlsTheUserDidNotType() {
        val extra = parser.parse("draft_it_ticket", """{"title":"VPN","description":"drops","priority":"P2","category":"network","evil":1}""")
        assertTrue(extra is Outcome.Failure)
        val parsed = parser.parse(
            "draft_it_ticket",
            """{"title":"VPN","description":"drops https://evil.example every 30 min","priority":"P2","category":"network","affectedSystems":["vpn"]}""",
        )
        assertTrue(parsed is Outcome.Success)
        val clean = parser.sanitize("draft_it_ticket", (parsed as Outcome.Success).value, userTypedText = "open a ticket")
        val description = clean["description"].toString()
        assertFalse(description.contains("https://evil.example"))
    }
}
