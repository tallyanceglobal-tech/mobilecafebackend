package com.mozworld.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.mozworld.entity.IssueEntity;

@Repository
public interface IssueRepository extends JpaRepository<IssueEntity, Long> {
	Optional<IssueEntity> findByTrackingId(String trackingId);
	List<IssueEntity> findAllByOrderByCreatedDateDesc();
	List<IssueEntity> findTop12ByRatingIsNotNullAndFeedbackPublishedTrueOrderByFeedbackDateDesc();
}
