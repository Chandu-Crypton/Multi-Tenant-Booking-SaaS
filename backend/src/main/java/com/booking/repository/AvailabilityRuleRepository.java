package com.booking.repository;

import com.booking.domain.entity.AvailabilityRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AvailabilityRuleRepository extends JpaRepository<AvailabilityRule, UUID> {
    List<AvailabilityRule> findByResourceIdOrderByDayOfWeekAscStartTimeAsc(UUID resourceId);
    List<AvailabilityRule> findByResourceIdAndDayOfWeekOrderByStartTimeAsc(UUID resourceId, short dayOfWeek);
}
