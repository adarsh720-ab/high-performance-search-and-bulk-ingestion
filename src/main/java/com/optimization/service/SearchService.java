package com.optimization.service;

import com.optimization.entity.LRDocument;

public interface SearchService {

    LRDocument searchByLR(String lrNumber);
}
