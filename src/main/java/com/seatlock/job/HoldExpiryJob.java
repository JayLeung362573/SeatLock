package com.seatlock.job;

import com.seatlock.service.HoldService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class HoldExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryJob.class);
    private static final int BATCH_SIZE = 100;

    private final HoldService holdService;

    public HoldExpiryJob(HoldService holdService) {
        this.holdService = holdService;
    }

    @Scheduled(initialDelayString = "${seatlock.expiry-interval}",
               fixedDelayString = "${seatlock.expiry-interval}")
    public void expireDueHolds() {
        int expired = 0;
        for (Long holdId : holdService.findDueHoldIds(BATCH_SIZE)) {
            try {
                if (holdService.expireHold(holdId)) {
                    expired++;
                }
            } catch (ObjectOptimisticLockingFailureException e) {
                log.info("Hold {} was changed by another request, skipping", holdId);
            } catch (RuntimeException e) {
                log.error("Could not expire hold {}", holdId, e);
            }
        }
        if (expired > 0) {
            log.info("Expired {} holds", expired);
        }
    }
}