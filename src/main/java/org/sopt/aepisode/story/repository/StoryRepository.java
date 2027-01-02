package org.sopt.aepisode.story.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.sopt.aepisode.story.domain.Story;
import org.sopt.aepisode.story.domain.StoryStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoryRepository extends JpaRepository<Story, Long> {

    boolean existsByOwnerIdAndStatusIn(Long ownerId, Collection<StoryStatus> statuses);

    Optional<Story> findByScriptId(Long scriptId);

    @Query("select s.ownerId from Story s join Production p on p.storyId = s.id where p.id = :productionId")
    Optional<Long> findOwnerIdByProductionId(@Param("productionId") Long productionId);

    // 게시 시각이 같은 동화의 순서가 조회할 때마다 바뀌지 않도록 id까지 정렬한다.
    // 게시 시각이 비어 있는 동화는 publishedAt 비교에서 함께 제외된다.
    @Query("""
			select s from Story s
			where s.kind = StoryKind.RECOMMENDED
				and s.status = StoryStatus.COMPLETED
				and s.hiddenAt is null
				and s.publishedAt <= :now
			order by s.publishedAt desc, s.id desc
			""")
    List<Story> findPublishedRecommendedStories(@Param("now") Instant now, Limit limit);

	// 실패한 뒤 다시 만든 동화는 제작 기록이 여러 개라 마지막 제작이 끝난 시각을 완성 시각으로 쓴다.
	@Query("""
            select new org.sopt.aepisode.story.repository.CompletedStory(
                s.id, s.title, s.topic, s.coverKey, max(p.finishedAt))
            from Story s join Production p on p.storyId = s.id
            where s.ownerId = :ownerId
                and s.kind = StoryKind.PERSONAL
                and s.status = StoryStatus.COMPLETED
                and s.hiddenAt is null
                and p.finishedAt is not null
            group by s.id, s.title, s.topic, s.coverKey
            order by max(p.finishedAt) desc, s.id desc
            """)
	List<CompletedStory> findCompletedStories(@Param("ownerId") Long ownerId, Limit limit);

	// 완성 시각이 같은 동화가 페이지 경계에 걸려도 빠지거나 겹치지 않도록 id까지 비교한다.
	@Query("""
            select new org.sopt.aepisode.story.repository.CompletedStory(
                s.id, s.title, s.topic, s.coverKey, max(p.finishedAt))
            from Story s join Production p on p.storyId = s.id
            where s.ownerId = :ownerId
                and s.kind = StoryKind.PERSONAL
                and s.status = StoryStatus.COMPLETED
                and s.hiddenAt is null
                and p.finishedAt is not null
            group by s.id, s.title, s.topic, s.coverKey
            having max(p.finishedAt) < :completedAt
                or (max(p.finishedAt) = :completedAt and s.id < :storyId)
            order by max(p.finishedAt) desc, s.id desc
            """)
	List<CompletedStory> findCompletedStoriesAfter(
			@Param("ownerId") Long ownerId,
			@Param("completedAt") Instant completedAt,
			@Param("storyId") Long storyId,
			Limit limit
	);
}
