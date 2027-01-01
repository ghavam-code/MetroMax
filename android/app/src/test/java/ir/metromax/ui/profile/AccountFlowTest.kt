package ir.metromax.ui.profile

import ir.metromax.online.LoginAction
import ir.metromax.online.LoginReply
import ir.metromax.online.StepStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class AccountFlowTest {
    @Test fun delayedVerificationClearsStaleErrorAndRejectsDuplicateTap() = runBlocking {
        val flow = AccountFlow(this, bootId = { 1L }) { 100L }
        flow.choose(Entry.RECOVER)
        flow.mobile = "09120000000"
        flow.result = LoginReply.WRONG
        val answer = CompletableDeferred<LoginReply>()
        var calls = 0
        val submit: Submit = { calls++; answer.await() }
        repeat(2) { flow.request(LoginAction.VERIFY, "12345", submit) }
        yield()
        assertTrue(flow.busy)
        assertNull(flow.result)
        assertEquals(1, calls)
        answer.complete(LoginReply.OFFLINE)
        yield()
        assertFalse(flow.busy)
        assertEquals(LoginReply.OFFLINE, flow.result)
    }

    @Test fun onlyExplicitResendAfterTheDeadlineCanSendAgain() = runBlocking {
        var now = 100L
        val flow = AccountFlow(this) { now }
        flow.choose(Entry.RECOVER)
        flow.mobile = "۰۹۱۲۱۱۱۱۱۱۱"
        val calls = mutableListOf<Boolean>()
        val send: Submit = {
            calls.add(it.resending)
            it.ttl = 300
            it.resend = 60
            it.anchor = now + 100
            LoginReply.OK
        }
        flow.request(LoginAction.SEND, "", send)
        flow.request(LoginAction.SEND, "", send)
        yield()
        assertEquals("09121111111", flow.mobile)
        assertEquals(300200L, flow.expires)
        now = 60199
        flow.request(LoginAction.SEND, "", send)
        yield()
        assertEquals(listOf(false), calls)
        now++
        flow.request(LoginAction.SEND, "", send)
        yield()
        assertEquals(listOf(false, true), calls)
        flow.request(LoginAction.VERIFY, "123456") { it.permit = "grant"; LoginReply.OK }
        yield()
        assertTrue(flow.setting)
        assertEquals(0L, flow.expires)
        flow.request(LoginAction.SET, "new-password") {
            assertEquals("grant", it.grant)
            assertEquals("recover", it.purpose)
            LoginReply.OK
        }
        yield()
        assertTrue(flow.saved)
        assertTrue(flow.grant.isEmpty())
        assertNull(flow.entry)
    }

    @Test fun changingNumberOnlySendsAfterMatchingTheNewNumber() = runBlocking {
        val flow = AccountFlow(this) { 10L }
        flow.choose(Entry.CHANGE)
        flow.mobile = "09121111111"
        val calls = mutableListOf<String>()
        flow.request(LoginAction.SEND, "password") {
            calls.add(it.purpose)
            LoginReply.MONTH
        }
        yield()
        assertEquals(listOf("match"), calls)
        flow.request(LoginAction.SEND, "password") {
            calls.add(it.purpose)
            if (it.purpose == "match") it.permit = "matched"
            else {
                assertEquals("matched", it.grant)
                assertTrue(it.secret.isEmpty())
                it.ttl = 300
                it.resend = 60
            }
            LoginReply.OK
        }
        yield()
        assertEquals(listOf("match", "match", "change"), calls)
        assertFalse(flow.setting)
        assertFalse(flow.busy)
        flow.choose(Entry.RECOVER)
        assertTrue(flow.grant.isEmpty())
    }

    @Test fun reopeningRestoresTheConfirmedNumberWithoutSending() = runBlocking {
        var now = 1_000L
        val memory = object : AccountDraft {
            var text: String? = null
            override fun read() = text
            override fun write(text: String?) { this.text = text }
        }
        val calls = mutableListOf<String>()
        val flow = AccountFlow(this, memory) { now }
        flow.choose(Entry.CHANGE)
        flow.mobile = "09120000000"
        flow.request(LoginAction.SEND, "password") {
            calls.add(it.purpose)
            if (it.purpose == "match") {
                it.permit = "matched"
                LoginReply.OK
            } else {
                it.ttl = 300
                it.resend = 60
                it.anchor = now
                LoginReply.OK
            }
        }
        yield()
        assertEquals(listOf("match", "change"), calls)
        val again = AccountFlow(this, memory) { now }
        assertEquals(Entry.CHANGE, again.entry)
        assertEquals("09120000000", again.mobile)
        assertTrue(again.expires > now)
        assertEquals(listOf("match", "change"), calls)
    }

    @Test fun anotherBootDropsTheOldClockAndDoesNotSend() = runBlocking {
        var now = 5_000L
        var boot = 1L
        val memory = object : AccountDraft {
            var text: String? = null
            override fun read() = text
            override fun write(text: String?) { this.text = text }
        }
        val calls = mutableListOf<String>()
        val flow = AccountFlow(this, memory, { boot }) { now }
        flow.bind("guest")
        flow.choose(Entry.REGISTER)
        flow.mobile = "09120000000"
        flow.who = "0013542419"
        flow.request(LoginAction.SEND, "") {
            calls.add("send")
            it.ttl = 300
            it.resend = 60
            it.anchor = now
            LoginReply.OK
        }
        yield()
        assertEquals(listOf("send"), calls)
        boot = 2L
        now = 50L
        val receipts = mutableListOf<String>()
        val again = AccountFlow(this, memory, { boot }) { now }
        again.reconcile {
            receipts.add(it)
            StepStatus(LoginReply.OK, ttl = 120, resend = 0)
        }
        yield()
        assertEquals(listOf("send"), calls)
        assertEquals(1, receipts.size)
        assertEquals("09120000000", again.mobile)
        assertEquals(50L + 120_000L, again.expires)
        again.bind("42")
        assertNull(again.entry)
        assertNull(memory.text)
    }

    @Test fun statusKeepsPollingUntilTheAnswerIsFinal() = runBlocking {
        var now = 100L
        val flow = AccountFlow(this, pollMs = 5L) { now }
        flow.choose(Entry.REGISTER)
        flow.mobile = "09121111111"
        flow.stage = "code"
        flow.sendOp = "op-1"
        val seen = mutableListOf<String>()
        flow.reconcile {
            val step = listOf("pending", "offline", "timeout", "done")[seen.size]
            seen.add(step)
            when (step) {
                "pending" -> StepStatus(LoginReply.OK, pending = true)
                "offline" -> StepStatus(LoginReply.OFFLINE)
                "timeout" -> StepStatus(LoginReply.UNAVAILABLE)
                else -> StepStatus(LoginReply.OK, ttl = 15)
            }
        }
        repeat(8) { yield(); delay(5) }
        assertEquals(listOf("pending", "offline", "timeout", "done"), seen)
        assertEquals(100L + 15_000L, flow.expires)
    }

    @Test fun leavingDuringPendingDoesNotSendAndTheNextOpenCanReadStatus() = runBlocking {
        var now = 1_000L
        var boot = 1L
        val memory = object : AccountDraft {
            var text: String? = null
            override fun read() = text
            override fun write(text: String?) { this.text = text }
        }
        val sends = mutableListOf<String>()
        val parentJob = SupervisorJob(coroutineContext[Job])
        val parent = CoroutineScope(coroutineContext + parentJob)
        val flow = AccountFlow(parent, memory, { boot }, 5L) { now }
        flow.bind("guest")
        flow.choose(Entry.RECOVER)
        flow.who = "0013542419"
        flow.mobile = "09120000000"
        flow.request(LoginAction.SEND, "") {
            sends.add(it.action.name)
            it.ttl = 300
            it.resend = 60
            it.anchor = now
            LoginReply.OK
        }
        yield()
        flow.reconcile { StepStatus(LoginReply.OK, pending = true) }
        yield()
        parentJob.cancel()
        boot = 9L
        now = 20L
        val again = AccountFlow(this, memory, { boot }, 5L) { now }
        assertEquals("0013542419", again.who)
        assertEquals("09120000000", again.mobile)
        assertEquals(0L, again.expires)
        again.reconcile { StepStatus(LoginReply.OK, ttl = 80, resend = 20) }
        yield()
        assertEquals(listOf("SEND"), sends)
        assertEquals(20L + 80_000L, again.expires)
        again.request(LoginAction.VERIFY, "123456") {
            sends.add(it.action.name)
            it.permit = "server-grant"
            LoginReply.OK
        }
        yield()
        again.request(LoginAction.SET, "fresh-secret") {
            sends.add(it.action.name)
            assertEquals("server-grant", it.grant)
            LoginReply.OK
        }
        yield()
        assertEquals(listOf("SEND", "VERIFY", "SET"), sends)
        assertTrue(again.saved)
        assertNull(memory.text)
    }

    @Test fun expiredRequestReturnsToEditableIdentityWithoutSending() = runBlocking {
        val flow = AccountFlow(this, pollMs = 5L) { 1L }
        flow.choose(Entry.RECOVER)
        flow.who = "0013542419"
        flow.mobile = "09120000000"
        flow.stage = "code"
        flow.sendOp = "missing-request"
        flow.reconcile { StepStatus(LoginReply.EXPIRED) }
        yield()
        assertEquals(Entry.RECOVER, flow.entry)
        assertEquals("", flow.stage)
        assertEquals("0013542419", flow.who)
        assertEquals("09120000000", flow.mobile)
        assertNull(flow.sendOp)
        assertEquals(LoginReply.EXPIRED, flow.result)
    }

    @Test fun aSessionChangeCancelsTheOpenStatusRead() = runBlocking {
        val flow = AccountFlow(this, pollMs = 30_000L) { 1L }
        flow.bind("first")
        flow.choose(Entry.RECOVER)
        flow.mobile = "09120000000"
        flow.stage = "code"
        flow.sendOp = "op"
        val started = CompletableDeferred<Unit>()
        flow.reconcile {
            started.complete(Unit)
            delay(60_000)
            StepStatus(LoginReply.OK, ttl = 10)
        }
        while (!started.isCompleted) yield()
        flow.bind("second")
        yield()
        assertNull(flow.entry)
        assertEquals("", flow.mobile)
        assertEquals(0L, flow.expires)
    }
}
