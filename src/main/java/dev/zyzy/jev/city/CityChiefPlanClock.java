package dev.zyzy.jev.city;

/** Process-local timing only; never refunds budget or grants order authority. */
public final class CityChiefPlanClock {
    public static final long REMOTE_INTERVAL=20;
    private static final long IDLE_INTERVAL=1200;
    private long nextRemoteTick;

    public boolean remoteDue(long tick) { return tick>=nextRemoteTick; }
    public void requestStarted(long tick) { nextRemoteTick=add(tick,REMOTE_INTERVAL); }
    public long nextRemoteTick() { return nextRemoteTick; }

    public long afterDispatch(long tick,boolean remoteAvailable) {
        long normal=add(tick,IDLE_INTERVAL);
        return remoteAvailable&&nextRemoteTick>tick?Math.min(normal,nextRemoteTick):normal;
    }

    public static long completed(long tick,long currentlyScheduled,boolean successful) {
        return Math.min(currentlyScheduled,add(tick,successful?20:200));
    }

    private static long add(long tick,long delay) {
        return tick>Long.MAX_VALUE-delay?Long.MAX_VALUE:tick+delay;
    }
}
