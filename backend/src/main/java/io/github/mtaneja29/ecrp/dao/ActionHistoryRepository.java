package io.github.mtaneja29.ecrp.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import io.github.mtaneja29.ecrp.entity.ActionHistory;

public interface ActionHistoryRepository extends JpaRepository<ActionHistory, Long> {

    // newest first; sorted by id because two changes can happen in the same second
    List<ActionHistory> findByCustomerIdOrderByIdDesc(Long customerId);
}
