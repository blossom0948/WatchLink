package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyTemplatePolicyTest {
    @Test
    fun trimsDeduplicatesLimitsCountAndLength() {
        val longReply = "123456789012345678901234567890"
        assertEquals(
            listOf("확인", "123456789012345678901234", "고마워요"),
            ReplyTemplatePolicy.normalize(listOf(" 확인 ", "확인", longReply, "고마워요", "네")),
        )
    }

    @Test
    fun fallsBackWhenNoUsableTemplateRemains() {
        assertEquals(ReplyTemplatePolicy.defaults, ReplyTemplatePolicy.normalize(listOf(" ", "\n")))
        assertEquals(ReplyTemplatePolicy.defaults, ReplyTemplatePolicy.decode("not-json"))
    }

    @Test
    fun encodesTemplatesForSettingsSync() {
        val encoded = ReplyTemplatePolicy.encode(listOf(" 좋아요 ", "도착했어요"))
        assertEquals(listOf("좋아요", "도착했어요"), ReplyTemplatePolicy.decode(encoded))
    }
}
