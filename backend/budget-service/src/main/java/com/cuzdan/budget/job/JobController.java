package com.cuzdan.budget.job;

import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Job'ları elle tetiklemek, yalnızca {@code dev} profilinde (plan §12; MVP'de admin tetikleyemez).
 * {@code /internal/**} olduğu için X-Internal-Api-Key ister, gateway dışarı açmaz. Cron ile aynı kilitten geçer:
 * job o anda (ya da son 1 dakika içinde) çalıştıysa 409 döner.
 */
@Slf4j
@Profile("dev")
@RestController
@RequestMapping("/internal/jobs")
public class JobController {

    private final Map<String, ScheduledJob> jobs;

    public JobController(List<ScheduledJob> jobs) {
        this.jobs = jobs.stream().collect(Collectors.toMap(ScheduledJob::name, Function.identity()));
    }

    @PostMapping("/{name}/run")
    public JobResult run(@PathVariable String name) {
        ScheduledJob job = jobs.get(name);
        if (job == null) {
            throw new ResourceNotFoundException(BudgetErrorCode.JOB_NOT_FOUND, name);
        }
        log.info("Job elle tetiklendi: {}", name);
        JobResult result = job.run();
        if (result == null) {
            throw new ConflictException(BudgetErrorCode.JOB_LOCKED, name);
        }
        return result;
    }
}
