package com.optimization.service;

import com.optimization.entity.LRDocument;
import com.optimization.entity.OrderEntity;

import java.util.List;

public interface ElasticSyncService {

    void indexOrderAsync(OrderEntity order);

    void bulkIndex(List<LRDocument> documents);

    LRDocument toDocument(OrderEntity order);
}
