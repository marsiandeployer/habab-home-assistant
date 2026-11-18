package ru.habab.home;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceConversationStateTest {
    @Test public void initialIdleDoesNotClaimAConversationFinished() {
        VoiceConversationState s = new VoiceConversationState();
        assertEquals(VoiceConversationState.State.WAITING, s.update("wake", 0));
    }
    @Test public void finishingIsStillActiveUntilTheServiceReturnsToWake() {
        VoiceConversationState s = new VoiceConversationState();
        s.update("speech", 1);
        assertEquals(VoiceConversationState.State.ACTIVE, s.update("finishing", 1));
        assertEquals(VoiceConversationState.State.FINISHED, s.update("wake", 1));
        assertEquals(VoiceConversationState.State.ACTIVE, s.update("connecting", 2));
    }
    @Test public void connectionFailureIsInterruptedAndANewWakeClearsIt() {
        VoiceConversationState s = new VoiceConversationState();
        s.update("connecting", 1); s.failed();
        assertEquals(VoiceConversationState.State.INTERRUPTED, s.update("wake", 1));
        assertEquals(VoiceConversationState.State.ACTIVE, s.update("listening", 2));
        assertEquals(VoiceConversationState.State.FINISHED, s.update("wake", 2));
    }
    @Test public void MicrophoneOffDoesNotSayItIsWaitingForWake() {
        VoiceConversationState s = new VoiceConversationState();
        s.update("speech", 1);
        assertEquals(VoiceConversationState.State.OFF, s.update("off", 1));
    }
}
