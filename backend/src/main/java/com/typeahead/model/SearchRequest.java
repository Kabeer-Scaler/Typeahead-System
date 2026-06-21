package com.typeahead.model;

import jakarta.validation.constraints.NotBlank;

public record SearchRequest(@NotBlank String query) {}