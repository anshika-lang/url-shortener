package com.urlshortener.repository;

import com.urlshortener.entity.ClickEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link ClickEvent} entities.
 */
@Repository
public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

    List<ClickEvent> findTop500ByShortCodeOrderByClickedAtDesc(String shortCode);

    void deleteByShortCode(String shortCode);
}
