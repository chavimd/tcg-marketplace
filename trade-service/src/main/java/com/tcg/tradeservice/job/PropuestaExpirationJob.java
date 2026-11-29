package com.tcg.tradeservice.job;

import com.tcg.tradeservice.service.TradeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cierra las propuestas que nadie respondió. Corre cada hora por defecto; el plazo y la
 * expresión cron se configuran con `TRADES_EXPIRACION_DIAS` y `TRADES_EXPIRACION_CRON`
 * (con `-` como cron se desactiva).
 */
@Component
public class PropuestaExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(PropuestaExpirationJob.class);

    private final TradeService tradeService;
    private final int dias;

    public PropuestaExpirationJob(
            TradeService tradeService,
            @Value("${app.trades.expiracion-dias:14}") int dias) {
        this.tradeService = tradeService;
        this.dias = dias;
    }

    @Scheduled(cron = "${app.trades.expiracion-cron:0 0 * * * *}", zone = "UTC")
    public void ejecutar() {
        int expiradas = tradeService.expirarPendientes(dias);
        if (expiradas > 0) {
            log.info("Propuestas expiradas: {} (pendientes con más de {} días)", expiradas, dias);
        }
    }
}
