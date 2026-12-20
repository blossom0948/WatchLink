import json
import unittest
from pathlib import Path

from simulator.transport_lab import (
    DeliveryCoordinator, InvalidFrame, LabMessage, Reassembler, fragment,
    load_v1_fixtures, validate_v1_message,
)

ROOT = Path(__file__).resolve().parents[2]


class FakeClock:
    def __init__(self, value=1_710_000_000_000):
        self.value = value

    def __call__(self):
        return self.value

    def advance(self, millis):
        self.value += millis


class TransportLabTests(unittest.TestCase):
    def test_all_checked_in_protocol_fixtures_validate(self):
        fixtures = load_v1_fixtures(ROOT)
        self.assertGreaterEqual(len(fixtures), 18)
        self.assertEqual(len({message["id"] for _, message in fixtures}), len(fixtures))

    def test_unknown_v1_message_type_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_v1_message({"version": 1, "id": "unknown", "type": "unknown_v1_message",
                                 "timestamp": 1_700_000_000_000, "payload": {}})

    def test_out_of_order_reassembly_and_identical_duplicate(self):
        original = bytes(index % 251 for index in range(4096))
        packets = fragment(original, 20, frame_id=77)
        receiver = Reassembler(FakeClock())
        self.assertIsNone(receiver.accept(packets[-1]))
        self.assertIsNone(receiver.accept(packets[-1]))
        rebuilt = None
        for packet in reversed(packets[:-1]):
            result = receiver.accept(packet)
            if result is not None:
                rebuilt = result
        self.assertEqual(rebuilt, original)

    def test_conflicting_chunk_and_capacity_are_rejected(self):
        receiver = Reassembler(FakeClock())
        first = fragment(b"abcd", 10, frame_id=1)[0]
        receiver.accept(first)
        with self.assertRaises(InvalidFrame):
            receiver.accept(first[:-1] + bytes([first[-1] ^ 0xFF]))
        for frame_id in range(2, 9):
            receiver.accept(frame_id.to_bytes(4, "big") + b"\x00\x00\x00\x02x")
        with self.assertRaises(InvalidFrame):
            receiver.accept((9).to_bytes(4, "big") + b"\x00\x00\x00\x02x")

    def test_fragment_expiration_uses_injected_clock(self):
        clock = FakeClock()
        receiver = Reassembler(clock, timeout_ms=100)
        receiver.accept(b"\x00\x00\x00\x01\x00\x00\x00\x02x")
        clock.advance(101)
        receiver.accept(b"\x00\x00\x00\x02\x00\x00\x00\x02y")
        self.assertEqual(set(receiver.pending), {2})

    def test_ble_failure_then_relay_and_ack_are_idempotent(self):
        clock = FakeClock()
        delivery = DeliveryCoordinator(clock)
        message = LabMessage("msg-1", b"opaque-ciphertext", clock() + 10_000)
        self.assertTrue(delivery.enqueue(message))
        self.assertFalse(delivery.enqueue(message))
        self.assertFalse(delivery.send("msg-1", "BLE", lambda _: False))
        self.assertTrue(delivery.send("msg-1", "relay", lambda data: data == b"opaque-ciphertext"))
        self.assertEqual(delivery.attempts["msg-1"], ["BLE", "relay"])
        self.assertTrue(delivery.receive_once(message))
        self.assertFalse(delivery.receive_once(message))
        self.assertTrue(delivery.acknowledge("msg-1"))
        self.assertFalse(delivery.acknowledge("msg-1"))

    def test_stale_command_is_discarded(self):
        clock = FakeClock()
        delivery = DeliveryCoordinator(clock)
        message = LabMessage("call-control", b"opaque", clock() + 500)
        self.assertTrue(delivery.enqueue(message))
        clock.advance(501)
        self.assertFalse(delivery.send("call-control", "relay", lambda _: True))
        self.assertNotIn("call-control", delivery.pending)

    def test_schema_validator_rejects_bad_types_and_oversize(self):
        base = {"version": 1, "id": "x", "type": "ping", "timestamp": 1, "payload": {}}
        validate_v1_message(base)
        bad = dict(base, version=True)
        with self.assertRaises(ValueError):
            validate_v1_message(bad)
        bad = dict(base, payload={"text": "x" * 9000})
        with self.assertRaises(ValueError):
            validate_v1_message(bad)


if __name__ == "__main__":
    unittest.main()
