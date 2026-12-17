package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises protocol boundaries without Android, a real account, or any network access. */
class OnlineDataProtocolTest {
    @Test
    fun catalogUsesEveryKeyInOrderAndLimitsLegacyOrUnkeyedPages() {
        val table = OnlineTable("مسیر", null, 201, "part", true, listOf("part", "Key", "seq"))
        val path = OnlineDataProtocol.rowsPath(table, 100, 100)
        assertTrue(path.contains("order=part,Key,seq&limit=100&offset=100"))
        assertTrue(OnlineDataProtocol.rowsPath(table.copy(sortColumns=listOf("b","a")),0,100)
            .contains("order=b,a&"))
        val legacy = OnlineDataProtocol.json.decodeFromString<OnlineTable>(
            """{"table_name":"old","row_count":101,"sort_column":"id","only_administrators":true}""")
        assertTrue(OnlineDataProtocol.rowsPath(legacy,0,100).contains("order=id"))
        for (item in listOf(legacy,table.copy(sortColumns=emptyList()))) {
            assertThrows(IllegalArgumentException::class.java) { OnlineDataProtocol.rowsPath(item,100,100) }
        }
        for (key in listOf("x,y", "id.desc", "a&select=*", "a/b")) {
            assertThrows(IllegalArgumentException::class.java) {
                OnlineDataProtocol.rowsPath(table.copy(sortColumns=listOf(key)),0,100)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            OnlineDataProtocol.rowsPath(table.copy(name="administrators"),0,100)
        }
    }

    @Test
    fun buildsBoundedQueryForValidatedIdentifiers() {
        assertEquals(
            "rest/v1/scan_signals?select=*&order=scan_id&limit=100&offset=100",
            OnlineDataProtocol.rowsPath(
                "scan_signals",
                "scan_id",
                100,
                OnlineDataProtocol.PAGE_SIZE
            )
        )
        assertEquals(100, OnlineDataProtocol.PAGE_SIZE)
    }

    @Test
    fun readsEveryPreviewColumnWithoutRequestingTheUploadPayload() {
        assertEquals(
            "rest/v1/phone_uploads_preview?select=*&order=upload_id&limit=100&offset=0",
            OnlineDataProtocol.rowsPath(
                "phone_uploads",
                "upload_id",
                0,
                OnlineDataProtocol.PAGE_SIZE
            ),
        )
        assertEquals("phone_uploads_preview", OnlineDataProtocol.rowsTable("phone_uploads"))
        assertEquals("phone_uploads_preview", OnlineDataProtocol.rowsTable("phone_uploads_preview"))
        assertEquals("scans", OnlineDataProtocol.rowsTable("scans"))
    }

    @Test
    fun countsWholeAndPartialPagesWithoutOverflow() {
        assertEquals(1L, OnlineDataProtocol.pageCount(0))
        assertEquals(1L, OnlineDataProtocol.pageCount(1))
        assertEquals(1L, OnlineDataProtocol.pageCount(100))
        assertEquals(2L, OnlineDataProtocol.pageCount(101))
        assertEquals(2L, OnlineDataProtocol.pageCount(200))
        assertEquals(92_233_720_368_547_759L, OnlineDataProtocol.pageCount(Long.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { OnlineDataProtocol.pageCount(-1) }
    }

    @Test
    fun parsesColumnNamesTypesCommentsAndOrderWithoutAnyRows() {
        val columns = OnlineDataProtocol.columns(
            """[
            {"column_name":"contents_start","data_type":"text","description":"آغاز محتوا","ordinal_position":7},
            {"column_name":"upload_id","data_type":"uuid","description":null,"ordinal_position":1}
        ]"""
        )
        assertEquals(
            listOf(
                OnlineColumn("upload_id", "uuid", null, 1),
                OnlineColumn("contents_start", "text", "آغاز محتوا", 7)
            ), columns
        )
        assertEquals(emptyList<OnlineColumn>(), OnlineDataProtocol.columns("[]"))
        assertEquals(
            """{"target_table":"phone_uploads"}""",
            OnlineDataProtocol.columnsBody("phone_uploads")
        )
        assertEquals(
            """{"target_table":"phone_uploads_preview"}""",
            OnlineDataProtocol.columnsBody("phone_uploads_preview")
        )
        assertEquals(
            OnlineColumn("Display Name", "text", null, 1), OnlineDataProtocol.columns(
                """[{"column_name":"Display Name","data_type":"text","ordinal_position":1}]""",
            ).single()
        )
    }

    @Test
    fun rejectsInvalidColumnResponsesAndRpcIdentifiers() {
        for (body in listOf(
            "not json", """[{"column_name":"id","data_type":"uuid","ordinal_position":0}]""",
            """[{"column_name":"id","data_type":"","ordinal_position":1}]"""
        )) {
            assertThrows(RuntimeException::class.java) { OnlineDataProtocol.columns(body) }
        }
        for (table in listOf("administrators", "public.scans", "scans\"}", "../scans")) {
            assertThrows(IllegalArgumentException::class.java) {
                OnlineDataProtocol.columnsBody(
                    table
                )
            }
            assertThrows(IllegalArgumentException::class.java) { OnlineDataProtocol.rowsTable(table) }
        }
    }

    @Test
    fun showsTheFullUploadSchemaPlusComputedPreviewColumnsOnce() {
        val id = OnlineColumn("upload_id", "uuid", "شناسه", 1)
        val contents = OnlineColumn("contents", "jsonb", "محتوای کامل", 6)
        val start = OnlineColumn("contents_start", "text", "آغاز محتوا", 7)
        val base = listOf(id, contents)
        assertEquals(
            base + start,
            OnlineDataProtocol.displayColumns(
                base,
                listOf(id.copy(description = "شناسهٔ نما"), start)
            )
        )
        assertEquals(base, OnlineDataProtocol.displayColumns(base, base))
        assertEquals(
            emptyList<OnlineColumn>(),
            OnlineDataProtocol.displayColumns(emptyList(), emptyList())
        )
    }

    @Test
    fun expiresSessionsOnlyAfterAnAbsenceAtLeastTenMinutes() {
        val leftAt = 1_000L
        assertFalse(OnlineDataProtocol.sessionIsStale(null, 1_000_000))
        assertFalse(OnlineDataProtocol.sessionIsStale(leftAt, leftAt))
        assertFalse(OnlineDataProtocol.sessionIsStale(leftAt, leftAt + 599_999))
        assertTrue(OnlineDataProtocol.sessionIsStale(leftAt, leftAt + 600_000))
        assertTrue(OnlineDataProtocol.sessionIsStale(leftAt, leftAt + 600_001))
        assertFalse(OnlineDataProtocol.sessionIsStale(leftAt, leftAt + 99, 100))
        assertTrue(OnlineDataProtocol.sessionIsStale(leftAt, leftAt + 100, 100))
        assertTrue(OnlineDataProtocol.sessionIsStale(leftAt, leftAt - 1))
        assertThrows(IllegalArgumentException::class.java) {
            OnlineDataProtocol.sessionIsStale(
                leftAt,
                leftAt,
                0
            )
        }
    }

    @Test
    fun rejectsHostileAndUnsupportedIdentifiers() {
        for (table in listOf(
            "scans?select=password",
            "../administrators",
            "scans%2f",
            "public.scans",
            "Scans",
            "",
            "جدول"
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                OnlineDataProtocol.rowsPath(
                    table,
                    "id",
                    0,
                    50
                )
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            OnlineDataProtocol.rowsPath(
                "scans",
                "id&limit=999",
                0,
                50
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            OnlineDataProtocol.rowsPath(
                "scans",
                "id",
                -1,
                50
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            OnlineDataProtocol.rowsPath(
                "scans",
                "id",
                0,
                0
            )
        }
    }

    @Test
    fun readsExactAndEmptyContentRanges() {
        assertEquals(16_740L, OnlineDataProtocol.total("0-49/16740"))
        assertEquals(0L, OnlineDataProtocol.total("*/0"))
        assertEquals(100L, OnlineDataProtocol.total("*/100"))
        assertEquals(51L, OnlineDataProtocol.total("50-50/51"))
    }

    @Test
    fun rejectsMalformedUnknownAndInconsistentRanges() {
        for (range in listOf(
            null,
            "",
            "broken",
            "0-49/*",
            "50-49/100",
            "0-50/50",
            "0-0/0",
            "-1-2/10",
            "*/-1",
            "*/9999999999999999999999999"
        )) {
            assertNull(OnlineDataProtocol.total(range))
        }
    }

    @Test
    fun parsesPasswordAndRotatedRefreshSessions() {
        val signIn = OnlineDataProtocol.session(
            """{"access_token":"access-a","refresh_token":"refresh-a","expires_in":3600,"user":{"email":"admin@example.com"}}""",
            "admin@example.com",
            100
        )
        assertEquals("admin@example.com", signIn.email)
        assertEquals("access-a", signIn.accessToken)
        assertEquals("refresh-a", signIn.refreshToken)
        assertEquals(3700L, signIn.expiresAtSeconds)
        val refreshed = OnlineDataProtocol.session(
            """{"access_token":"access-b","refresh_token":"refresh-b","expires_at":8000,"expires_in":3600}""",
            signIn.email,
            200
        )
        assertEquals("access-b", refreshed.accessToken)
        assertEquals("refresh-b", refreshed.refreshToken)
        assertEquals(8000L, refreshed.expiresAtSeconds)
    }

    @Test
    fun rejectsIncompleteExpiredAndInvalidAuthResponses() {
        for (body in listOf(
            "not json",
            """{"access_token":"","refresh_token":"r","expires_in":3600}""",
            """{"access_token":null,"refresh_token":"r","expires_in":3600}""",
            """{"access_token":"a","refresh_token":4,"expires_in":3600}""",
            """{"access_token":"a","refresh_token":"r","expires_at":100}""",
            """{"access_token":"a","refresh_token":"r","expires_in":"invalid"}""",
        )) {
            assertThrows(RuntimeException::class.java) {
                OnlineDataProtocol.session(
                    body,
                    "admin@example.com",
                    100
                )
            }
        }
        assertThrows(NoSuchElementException::class.java) {
            OnlineDataProtocol.session(
                "{}",
                "admin@example.com",
                100
            )
        }
    }

    @Test
    fun refreshesOnlyWhenFewerThanSixtySecondsRemain() {
        val session = AdminSession("admin@example.com", "access", "refresh", 200)
        assertFalse(OnlineDataProtocol.needsRefresh(session, 140))
        assertTrue(OnlineDataProtocol.needsRefresh(session, 141))
        assertTrue(OnlineDataProtocol.needsRefresh(session, 201))
    }

    @Test
    fun classifiesKnownFailuresWithoutExposingResponseText() {
        assertNull(OnlineDataProtocol.failure(200, "[]"))
        assertEquals(OnlineResult.NoNetwork, OnlineDataProtocol.failure(null, ""))
        assertEquals(
            OnlineResult.WrongCredentials,
            OnlineDataProtocol.failure(400, """{"error_code":"invalid_credentials"}""", true)
        )
        assertEquals(
            OnlineResult.WrongCredentials,
            OnlineDataProtocol.failure(400, """{"error":"invalid_grant"}""", true)
        )
        assertEquals(OnlineResult.WrongCredentials, OnlineDataProtocol.failure(401, ""))
        assertEquals(OnlineResult.NotAdministrator, OnlineDataProtocol.failure(403, ""))
        assertEquals(
            OnlineResult.NotAdministrator,
            OnlineDataProtocol.failure(400, """{"code":"P0001","message":"not an administrator"}""")
        )
        assertEquals(
            OnlineResult.Server(400),
            OnlineDataProtocol.failure(400, """{"code":"P0001","message":"unrelated failure"}""")
        )
        assertEquals(
            OnlineResult.Server(400),
            OnlineDataProtocol.failure(400, """{"error_code":"invalid_credentials"}""")
        )
        assertEquals(OnlineResult.Server(500), OnlineDataProtocol.failure(500, "not JSON"))
        assertEquals(
            OnlineResult.Server(502),
            OnlineDataProtocol.failure(502, """{"message":{}}""")
        )
    }

    @Test
    fun the_upload_delete_path_accepts_only_a_recording_file_name() {
        assertEquals(
            "rest/v1/phone_uploads?file_name=eq.metromax-417102ab-20261117-183248.json",
            OnlineDataProtocol.uploadPath("metromax-417102ab-20261117-183248.json"),
        )
        for (bad in listOf(
            "",
            "a.json&other=1",
            "../x.json",
            "x.txt",
            "x.json?select=*",
            "a b.json",
            "x".repeat(130) + ".json"
        )) {
            val refused = runCatching { OnlineDataProtocol.uploadPath(bad) }.isFailure
            assertTrue("accepted: $bad", refused)
        }
    }
}
