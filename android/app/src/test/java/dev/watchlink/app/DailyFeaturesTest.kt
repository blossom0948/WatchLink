package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyFeaturesTest {
    @Test fun calendarPayloadIsBoundedAndContainsOnlyTitleAndTimes() {
        val events = (0..12).map { index ->
            CalendarEventSummary("이벤트 $index", 1_000L + index, 2_000L + index)
        }
        val payload = CalendarFeature.toPayload(events)
        val rows = payload.getJSONArray("events")
        assertEquals(8, rows.length())
        assertEquals("이벤트 0", rows.getJSONObject(0).getString("title"))
        assertTrue(rows.getJSONObject(0).has("startMs"))
        assertTrue(rows.getJSONObject(0).has("endMs"))
        assertTrue(!rows.getJSONObject(0).has("description"))
    }

    @Test fun contactsPayloadIsBoundedToExplicitlySelectedEntries() {
        val contacts = (0..22).map { index ->
            SharedPhoneContact("id-$index", "사람 $index", "0100000$index")
        }
        val rows = ContactsFeature.toPayload(contacts).getJSONArray("contacts")
        assertEquals(20, rows.length())
        assertEquals("사람 0", rows.getJSONObject(0).getString("name"))
        assertEquals("01000000", rows.getJSONObject(0).getString("number"))
    }

    @Test fun weatherSnapshotBoundsAndMapsConditionCodes() {
        val snapshot = CurrentWeather("서울", -4.2, -8.0, 120, -2.0, 71, 4.1, false, "2025-12-21T01:00", "Asia/Seoul")
        val payload = snapshot.toPayload()
        assertEquals(100, payload.getInt("humidityPercent"))
        assertEquals(0.0, payload.getDouble("precipitationMm"), 0.0)
        assertEquals("눈", payload.getString("condition"))
        assertEquals("Open-Meteo", payload.getString("source"))
        assertEquals("맑은 밤", weatherCodeLabel(0, false))
    }

    @Test fun cameraShutterCommandUsesKnownSecureProtocolType() {
        val message = Protocol.message("camera_command", org.json.JSONObject().put("action", "shutter"))
        assertTrue(Protocol.valid(message, message.getLong("timestamp")))
        assertEquals("shutter", message.getJSONObject("payload").getString("action"))
    }
}
