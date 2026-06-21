package com.typeahead.model;

public record SuggestionResponse(String query, long count, double score) {}