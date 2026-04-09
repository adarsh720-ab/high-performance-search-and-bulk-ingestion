package com.optimization.repository.es;

import com.optimization.entity.LRDocument;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LRRepository extends ElasticsearchRepository<LRDocument, String> {


    Optional<LRDocument> findByLrNumber(String lrNumber);
}
