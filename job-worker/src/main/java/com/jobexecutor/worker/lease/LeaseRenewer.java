package com.jobexecutor.worker.lease;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs a background renewal loop for a single job lease while the handler executes.
 *
 * Usage:
 * <pre>
 *   try (LeaseRenewer renewer = new LeaseRenewer(leaseManager, jobId, workerId)) {
 *       renewer.start();
 *       result = handler.execute(context);
 *       if (!renewer.isLeaseValid()) { ... abort ... }
 *   }
 * </pre>
 *
 * The renewer sleeps for RENEW_INTERVAL_MS between renewals (default 10 s).
 * If renewal fails (lease stolen/expired), {@link #isLeaseValid()} returns false
 * so the caller can abort and not commit the result.
 */
public class LeaseRenewer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LeaseRenewer.class);

    private static final long RENEW_INTERVAL_MS = 10_000L;

    private final LeaseManager leaseManager;
    private final UUID         jobId;
    private final String       workerId;

    private final AtomicBoolean leaseValid = new AtomicBoolean(true);
    private final AtomicBoolean stopped    = new AtomicBoolean(false);

    private Thread renewThread;

    public LeaseRenewer(LeaseManager leaseManager, UUID jobId, String workerId) {
        this.leaseManager = leaseManager;
        this.jobId        = jobId;
        this.workerId     = workerId;
    }

    public void start() {
        renewThread = Thread.ofVirtual()
                .name("lease-renewer-" + jobId)
                .start(() -> {
                    while (!stopped.get()) {
                        try {
                            Thread.sleep(RENEW_INTERVAL_MS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        if (stopped.get()) break;
                        boolean renewed = leaseManager.renew(jobId, workerId);
                        if (!renewed) {
                            log.warn("Lease renewal failed — aborting heartbeat: jobId={}", jobId);
                            leaseValid.set(false);
                            break;
                        }
                    }
                });
    }

    /** Returns false if the lease was stolen or expired during execution. */
    public boolean isLeaseValid() {
        return leaseValid.get();
    }

    @Override
    public void close() {
        stopped.set(true);
        if (renewThread != null) {
            renewThread.interrupt();
        }
    }
}
