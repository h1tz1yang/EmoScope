package com.example.emoscope;

import org.junit.Test;
import static org.junit.Assert.*;

public class AiDataConsentPolicyTest {
    static String synthetic() { return "sk-" + java.util.UUID.randomUUID(); }

    static class Memory implements AiSession.Store {
        String key = "";
        boolean allowed, fail;
        public boolean replace(String value) {
            if (fail) return false;
            key = value;
            allowed = false;
            return true;
        }
        public boolean consent(boolean enabled) {
            if (fail) return false;
            allowed = enabled;
            return true;
        }
        public boolean clear() { return replace(""); }
        AiSession restart() { return new AiSession(this, key, allowed); }
    }

    @Test public void bothRequired() {
        assertFalse(AiDataConsentPolicy.canSendToExternalAi(null, true));
        assertFalse(AiDataConsentPolicy.canSendToExternalAi(" ", true));
        assertFalse(AiDataConsentPolicy.canSendToExternalAi("invalid", true));
        assertFalse(AiDataConsentPolicy.canSendToExternalAi(synthetic(), false));
        assertTrue(AiDataConsentPolicy.canSendToExternalAi(synthetic(), true));
    }

    @Test public void replaceAndRestartLocal() {
        Memory store = new Memory();
        AiSession session = store.restart();
        assertFalse(session.authorize(true));
        assertTrue(session.replace(synthetic()));
        assertFalse(store.restart().allowed());
        assertTrue(session.authorize(true));
        assertTrue(store.restart().allowed());
        assertTrue(session.replace(synthetic()));
        assertFalse(store.restart().allowed());
        assertTrue(session.replace(""));
        assertFalse(store.restart().configured());
        assertFalse(store.restart().allowed());
    }

    @Test public void failedChangesNeverPermitSending() {
        Memory store = new Memory();
        AiSession session = store.restart();
        session.replace(synthetic());
        store.fail = true;
        assertFalse(session.authorize(true));
        assertFalse(session.allowed());
        store.fail = false;
        session.authorize(true);
        store.fail = true;
        assertFalse(session.authorize(false));
        assertTrue(session.configured());
        assertFalse(session.allowed());
        assertFalse(session.begin(() -> {}));
    }

    @Test public void failedKeyRemovalBlocksRequestsInMemory() {
        Memory store = new Memory();
        store.replace(synthetic());
        store.consent(true);
        store.fail = true;
        for (boolean clearAll : new boolean[]{false, true}) {
            AiSession session = store.restart();
            assertTrue(session.allowed());
            assertFalse(clearAll ? session.clear() : session.replace(""));
            assertFalse(session.allowed());
            assertFalse(session.begin(() -> {}));
        }
    }

    @Test public void clearSurvivesRestart() {
        Memory store = new Memory();
        AiSession session = store.restart();
        session.replace(synthetic());
        session.authorize(true);
        assertTrue(session.clear());
        assertFalse(store.restart().configured());
        assertFalse(store.restart().allowed());
    }
}
