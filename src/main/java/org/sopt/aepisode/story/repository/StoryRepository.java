package org.sopt.aepisode.story.repository;

import java.time.Instant;
import java.util.List;
import org.sopt.aepisode.story.domain.Story;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoryRepository extends JpaRepository<Story, Long> {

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
}
