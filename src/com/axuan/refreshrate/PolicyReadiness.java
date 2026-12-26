package com.axuan.refreshrate;

/** Bounded boot-time readiness; malformed policies still abort immediately. */
final class PolicyReadiness {
    static class Pending extends IllegalStateException {
        Pending(String message) { super(message); }
    }
    interface Reader { String snapshot() throws Exception; }
    interface Clock {
        long now();
        void sleep(long millis) throws InterruptedException;
    }
    static void await(Reader reader, Clock clock, long deadline) throws Exception {
        String previous = null; int equal = 0;
        while (clock.now() < deadline) {
            try {
                String current = reader.snapshot();
                equal = current.equals(previous) ? equal + 1 : 0;
                previous = current;
                if (equal >= 2 && clock.now() < deadline) return;
            } catch (Pending pending) {
                previous = null; equal = 0;
            }
            clock.sleep(5000);
        }
        throw new IllegalStateException("等待 RMS 策略稳定超时，解锁后可手动应用");
    }
}
