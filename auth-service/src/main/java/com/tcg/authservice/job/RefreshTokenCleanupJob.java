package com.tcg.authservice.job;

import com.tcg.authservice.repository.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Borra los refresh tokens vencidos una vez al día. No hace falta conservarlos: un
 * token vencido ya no se puede canjear y solo ocupa lugar.
 */
@Component
public class RefreshTokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokenRepository;

    public RefreshTokenCleanupJob(RefreshTokenRepository refreshTokenRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Transactional
    @Scheduled(cron = "${app.jwt.limpieza-cron:0 0 4 * * *}", zone = "UTC")
    public void ejecutar() {
        int borrados = refreshTokenRepository.eliminarExpirados(Instant.now());
        if (borrados > 0) {
            log.info("Refresh tokens vencidos eliminados: {}", borrados);
        }
    }
}
