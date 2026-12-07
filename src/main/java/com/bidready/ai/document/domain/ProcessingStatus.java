package com.bidready.ai.document.domain;

public enum ProcessingStatus {
    UPLOADED,
    TEXT_EXTRACTED,
    FIELDS_EXTRACTED,
    CORRUPTED_OR_UNREADABLE,
    QUARANTINED
}
