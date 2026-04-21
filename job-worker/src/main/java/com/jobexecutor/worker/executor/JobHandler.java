package com.jobexecutor.worker.executor;

public interface JobHandler {

    String jobType();

    JobResult execute(JobContext context) throws Exception;
}
