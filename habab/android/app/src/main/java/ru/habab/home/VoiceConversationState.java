package ru.habab.home;

/** Conversation completion follows observed capture phases, never model wording. */
final class VoiceConversationState {
    enum State { WAITING, ACTIVE, FINISHED, INTERRUPTED, OFF }
    private boolean began, failed;
    private long wake = -1;
    private State state = State.WAITING;
    State update(String phase, long count) {
        if (count > 0 && count != wake) { began = true; failed = false; }
        wake = count;
        if ("connecting".equals(phase) || "listening".equals(phase) || "speech".equals(phase)
                || "thinking".equals(phase) || "speaking".equals(phase) || "finishing".equals(phase)) {
            began = true; state = State.ACTIVE;
        } else if ("error".equals(phase)) {
            failed = true; state = State.INTERRUPTED;
        } else if ("off".equals(phase)) state = State.OFF;
        else if ("wake".equals(phase)) state = began
                ? (failed ? State.INTERRUPTED : State.FINISHED) : State.WAITING;
        return state;
    }
    void failed() { failed = true; state = State.INTERRUPTED; }
    State state() { return state; }
}
