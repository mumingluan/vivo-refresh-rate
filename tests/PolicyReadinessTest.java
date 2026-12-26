package com.axuan.refreshrate;

public final class PolicyReadinessTest {
    static final class Clock implements PolicyReadiness.Clock {
        long time;
        public long now() { return time; }
        public void sleep(long millis) { time += millis * 1_000_000L; }
    }
    public static void main(String[] args) throws Exception {
        Clock clock = new Clock();
        final int[] reads = {0};
        PolicyReadiness.await(() -> {
            if (++reads[0] <= 2) throw new PolicyReadiness.Pending("default section not published");
            return "settled";
        }, clock, 60_000_000_000L);
        if (reads[0] != 5) throw new AssertionError("partial boot policy must recover");
        clock = new Clock(); reads[0] = 0;
        PolicyReadiness.await(() -> {
            int n = ++reads[0];
            if (n == 3) throw new PolicyReadiness.Pending("policy reload");
            return n < 3 ? "old" : "new";
        }, clock, 60_000_000_000L);
        if (reads[0] != 6) throw new AssertionError("a reload must reset stabilization");
        clock = new Clock();
        try {
            PolicyReadiness.await(() -> { throw new PolicyReadiness.Pending("not ready"); }, clock, 10_000_000_000L);
            throw new AssertionError("missing policy must time out");
        } catch (PolicyReadiness.Pending wrong) { throw new AssertionError("unbounded pending", wrong); }
          catch (IllegalStateException expected) { }
        clock = new Clock();
        try {
            PolicyReadiness.await(() -> { throw new IllegalArgumentException("unknown schema"); }, clock, 60_000_000_000L);
            throw new AssertionError("unknown schema accepted");
        } catch (IllegalArgumentException expected) { }
        if (clock.time != 0) throw new AssertionError("unknown schema must not retry");
        System.out.println("PASS partial boot, reload, deadline and unknown-schema checks");
    }
}
