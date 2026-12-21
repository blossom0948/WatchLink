package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureInventoryTest {
    @Test
    fun parsesTheFullV5InventoryWithoutLosingStatuses() {
        val rows = FeatureInventory.parse(
            """[
                {"id":"LINK01","title":"BLE 연결","status":"IMPLEMENTED_UNVERIFIED","scope":"BLE","requirements":"권한","limitation":"실기기 미검증","evidence":"unit"},
                {"id":"S02","title":"워치페이스","status":"NOT_IMPLEMENTED","scope":"watchOS","requirements":"face","limitation":"공개 API 없음","evidence":"unit"}
            ]""",
        )

        assertEquals(2, rows.size)
        assertEquals("LINK01", rows.first().id)
        assertEquals("IMPLEMENTED_UNVERIFIED", rows.first().status)
        assertTrue(rows.last().limitation.contains("공개 API"))
    }
}
