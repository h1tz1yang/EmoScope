package com.example.emoscope;

import com.example.emoscope.controllers.VoiceResultGate;
import org.junit.Test;
import static org.junit.Assert.*;

public class InteractionRecoveryTest {
    @Test public void cancelDropsEarlyResultAndReleaseDeliversOnce() {
        VoiceResultGate gate = new VoiceResultGate();
        int[] delivered = {0};
        gate.hold();
        gate.complete(() -> delivered[0]++);
        gate.cancel();
        gate.release();
        assertEquals(0, delivered[0]);
        gate.hold();
        gate.complete(() -> delivered[0]++);
        gate.release();
        gate.release();
        assertEquals(1, delivered[0]);
    }

    @Test public void denialGuidance() {
        assertEquals(RuntimePermissionPolicy.Denial.RETRY, RuntimePermissionPolicy.afterDenial(true));
        assertEquals(RuntimePermissionPolicy.Denial.SETTINGS, RuntimePermissionPolicy.afterDenial(false));
    }

    @Test public void countdownCanBeCancelledAtLastSecond() {
        SosActionPolicy.Countdown count = new SosActionPolicy.Countdown();
        assertEquals(3, count.tick());
        assertEquals(2, count.tick());
        assertEquals(1, count.tick());
        count.cancel();
        assertEquals(-1, count.tick());
    }

    @Test public void fakeSmsRequiresConsentAndCooldown() {
        SosActionPolicy.Throttle throttle = new SosActionPolicy.Throttle();
        int[] sent = {0};
        Runnable fakeSms = () -> sent[0]++;
        for (boolean consent : new boolean[]{false, true, true}) {
            if (SosActionPolicy.shouldSendEmergencySms(consent) && throttle.available(20)) {
                fakeSms.run();
                throttle.sent(20);
            }
            assertEquals(consent ? 1 : 0, sent[0]);
        }
        assertTrue(throttle.available(20 + Constants.SOS_SMS_COOLDOWN_MS));
    }
}
