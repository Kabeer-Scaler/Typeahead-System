package com.typeahead.service;

import com.typeahead.model.SearchResponse;
import org.springframework.stereotype.Service;

@Service
public class SearchService {
    private final BatchWriteService batchWriteService;

    public SearchService(BatchWriteService batchWriteService) {
        this.batchWriteService = batchWriteService;
    }

    public SearchResponse search(String query) {
        batchWriteService.enqueue(query);
        return new SearchResponse("Searched");
    }
}