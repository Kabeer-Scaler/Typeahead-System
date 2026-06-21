package com.typeahead.model;

public record PendingBatchItem(String queryNorm, String displayQuery, long count) {}