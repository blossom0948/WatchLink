package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthWriteOutcomeTest {
    @Test fun routePreservationDeferralCannotAcknowledgeHealthKitSource() {
        val outcome = HealthWriteOutcome.Deferred("경로 없는 운동 갱신을 보류")

        assertEquals(HealthWriteOutcome.DEFERRED, outcome.wireStatus)
        assertFalse(outcome.acknowledgesSource)
    }

    @Test fun onlyCompletedInsertAndDeleteOutcomesAcknowledgeSource() {
        assertTrue(HealthWriteOutcome.Applied("저장 완료").acknowledgesSource)
        assertTrue(HealthWriteOutcome.Deleted("삭제 완료").acknowledgesSource)
        assertFalse(HealthWriteOutcome.Skipped("미지원").acknowledgesSource)
        assertFalse(HealthWriteOutcome.PermissionDenied("권한 없음").acknowledgesSource)
        assertFalse(HealthWriteOutcome.Malformed("잘못된 값").acknowledgesSource)
        assertFalse(HealthWriteOutcome.Failed("서비스 오류").acknowledgesSource)
    }
}
