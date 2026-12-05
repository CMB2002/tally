package com.tally.application;

import com.tally.domain.Transfer;

/**
 * @param transfer the posted (or previously posted) transfer
 * @param replayed {@code true} if this was an idempotent retry and nothing new was posted
 */
public record TransferResult(Transfer transfer, boolean replayed) {}
