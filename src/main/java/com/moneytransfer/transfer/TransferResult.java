package com.moneytransfer.transfer;

/** @param replayed the request was already processed; no money moved again, this is the first result */
public record TransferResult(TransferResponse transfer, boolean replayed) {
}
