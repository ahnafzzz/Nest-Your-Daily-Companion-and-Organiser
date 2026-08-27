import time

import pytest

from services.voice_runtime import VoiceRuntimeController, VoiceRuntimeUnavailable


class FakeVoiceService:
    def __init__(self):
        self.available = False

    def is_available(self):
        return self.available


class TestController(VoiceRuntimeController):
    __test__ = False

    def __init__(self, fail_start=False):
        self.fake_service = FakeVoiceService()
        super().__init__(service=self.fake_service, idle_seconds=0.03, startup_timeout=0.03)
        self.starts = 0
        self.stops = 0
        self.fail_start = fail_start

    def _start_locked(self):
        self.starts += 1
        self._state = "starting"

    def _wait_until_ready(self):
        if self.fail_start:
            self._state = "unavailable"
            raise VoiceRuntimeUnavailable("failed")
        self.fake_service.available = True

    def _stop_locked(self):
        self.stops += 1
        self.fake_service.available = False
        self._state = "unavailable"


def test_voice_runtime_starts_becomes_ready_and_reuses_process():
    controller = TestController()
    controller.prepare_session("voice-1")
    controller.prepare_session("voice-1")
    assert controller.state == "available"
    assert controller.starts == 1
    controller.shutdown()


def test_voice_runtime_end_schedules_idle_shutdown():
    controller = TestController()
    controller.prepare_session("voice-1")
    controller.end_session("voice-1")
    time.sleep(0.08)
    assert controller.stops == 1
    assert controller.state == "unavailable"


def test_voice_runtime_does_not_stop_an_in_flight_turn():
    controller = TestController()
    controller.begin_turn("voice-1")
    controller.end_session("voice-1")
    time.sleep(0.05)
    assert controller.stops == 0
    controller.finish_turn("voice-1")
    time.sleep(0.08)
    assert controller.stops == 1


def test_voice_runtime_start_failure_is_specific():
    controller = TestController(fail_start=True)
    with pytest.raises(VoiceRuntimeUnavailable):
        controller.prepare_session("voice-1")
    assert controller.state == "unavailable"
