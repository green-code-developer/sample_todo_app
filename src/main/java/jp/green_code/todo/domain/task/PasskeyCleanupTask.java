package jp.green_code.todo.domain.task;

import jp.green_code.shared.component.LogFormatter;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import jp.green_code.todo.domain.service.PasskeyChallengeService;
import org.slf4j.Logger;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static jp.green_code.shared.util.ThreadLocalUtil.methodName;
import static org.slf4j.LoggerFactory.getLogger;

/**
 * 使われなくなったアカウントとチャレンジの自動削除
 */
@Component
@EnableScheduling
public class PasskeyCleanupTask {

    private final PasskeyAccountService passkeyAccountService;
    private final PasskeyChallengeService passkeyChallengeService;
    private final LogFormatter logFormatter;
    private final Logger log = getLogger(this.getClass());

    public PasskeyCleanupTask(PasskeyAccountService passkeyAccountService, PasskeyChallengeService passkeyChallengeService, LogFormatter logFormatter) {
        this.passkeyAccountService = passkeyAccountService;
        this.passkeyChallengeService = passkeyChallengeService;
        this.logFormatter = logFormatter;
    }

    /** 毎日午前 4 時に実行する */
    @Scheduled(cron = "0 0 4 * * *", zone = "${app-shared.zone-id}")
    public void cleanup() {
        var accounts = passkeyAccountService.deleteExpiredAccounts();
        var challenges = passkeyChallengeService.deleteExpired();
        log.info(logFormatter.end(methodName(), "accounts=%d,challenges=%d".formatted(accounts, challenges)));
    }
}
