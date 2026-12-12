package com.teachingagent.common.exception;

import com.teachingagent.common.error.ErrorCode;
import org.springframework.web.client.ResourceAccessException;

/**
 * An outside service (AI gateway, slide converter) could not be reached, timed out or failed on its
 * side. The teacher's setup is not the cause, so the job is reported as "try again later".
 */
public class ServiceUnreachableException extends AppException {

    public ServiceUnreachableException(String message) {
        super(ErrorCode.SERVICE_UNAVAILABLE, message);
    }

    /** AI provider error codes that mean the service, not the request, is the problem. */
    public static boolean isServiceErrorCode(String errorCode) {
        return errorCode != null
                && (errorCode.endsWith("_UNREACHABLE") || errorCode.endsWith("_TIMEOUT")
                || errorCode.endsWith("_UPSTREAM_ERROR"));
    }

    public static boolean isCause(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof ServiceUnreachableException || current instanceof ResourceAccessException) {
                return true;
            }
        }
        return false;
    }
}
