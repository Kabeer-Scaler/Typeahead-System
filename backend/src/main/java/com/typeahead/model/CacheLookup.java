package com.typeahead.model;

public record CacheLookup<T>(String nodeName, boolean hit, long ttlRemainingMs, T value) {}