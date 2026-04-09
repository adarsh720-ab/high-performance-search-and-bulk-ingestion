package com.optimization.service;

import com.optimization.dto.CreateOrderRequest;
import com.optimization.entity.OrderEntity;

public interface OrderService {


    OrderEntity createOrder(CreateOrderRequest request);

    /**
     * Bulk sync: reads all records from PostgreSQL and indexes them to Elasticsearch.
     * Designed for one-time migration of existing data.
     * Returns count of records synced.
     */
    int syncAllToElasticsearch();
}
