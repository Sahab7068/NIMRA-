package com.nimra.ai.ai;

/** Categorized error types used by SmartAiRouter for retry vs immediate fallback decisions. */
public enum AiErrorType {
    NONE,
    OFFLINE,
    NO_INTERNET,
    TIMEOUT,
    INVALID_KEY,
    QUOTA_EXHAUSTED,
    MODEL_NOT_FOUND,
    UNSUPPORTED,
    SERVER_ERROR,
    CONSENT_REQUIRED,
    NOT_CONFIGURED,
    HTTPS_REQUIRED,
    CANCELLED,
    UNKNOWN;

    /** Only transient network/timeout/5xx errors should be retried on the same provider. */
    public boolean isRetryable() {
        return this == TIMEOUT || this == SERVER_ERROR;
    }
}
